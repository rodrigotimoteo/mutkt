package com.github.rodrigotimoteo.mutkt.asm.operators

import com.github.rodrigotimoteo.mutkt.asm.ClassInfo
import com.github.rodrigotimoteo.mutkt.asm.Operator
import com.github.rodrigotimoteo.mutkt.asm.Site
import com.github.rodrigotimoteo.mutkt.asm.filters.realBefore
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import org.objectweb.asm.Opcodes.ALOAD
import org.objectweb.asm.Opcodes.ASTORE
import org.objectweb.asm.Opcodes.ATHROW
import org.objectweb.asm.Opcodes.DUP
import org.objectweb.asm.Opcodes.GOTO
import org.objectweb.asm.Opcodes.IFNONNULL
import org.objectweb.asm.Opcodes.INVOKESPECIAL
import org.objectweb.asm.Opcodes.INVOKEVIRTUAL
import org.objectweb.asm.Opcodes.JSR
import org.objectweb.asm.Opcodes.LDC
import org.objectweb.asm.Opcodes.NEW
import org.objectweb.asm.Opcodes.POP
import org.objectweb.asm.Opcodes.RETURN
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.InsnList
import org.objectweb.asm.tree.InsnNode
import org.objectweb.asm.tree.JumpInsnNode
import org.objectweb.asm.tree.LabelNode
import org.objectweb.asm.tree.LdcInsnNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode
import org.objectweb.asm.tree.TypeInsnNode
import org.objectweb.asm.tree.VarInsnNode

private const val ILLEGAL_ARGUMENT = "java/lang/IllegalArgumentException"
private const val ILLEGAL_STATE = "java/lang/IllegalStateException"

// What kotlin.require, check, requireNotNull and checkNotNull throw when no lambda gives the message.
private val DEFAULT_MESSAGES = setOf("Failed requirement.", "Check failed.", "Required value was null.")

// The inlined body of require(value) { m } is `if (!value) { val message = m(); throw IAE(message.toString()) }`:
// `IFNE ok; ...; ASTORE n; NEW IAE; DUP; ALOAD n; Object.toString(); IAE.<init>(String); ATHROW; ok:`. Without a
// lambda the stdlib may throw a literal message instead (`LDC "Check failed."`).
private class PreconditionGuard(
    val jump: JumpInsnNode,
    val throws: String,
) {
    val name get() =
        (if (throws == ILLEGAL_ARGUMENT) "require" else "check") + if (jump.opcode == IFNONNULL) "NotNull" else ""
}

private fun guardOf(
    athrow: AbstractInsnNode,
    targets: Set<LabelNode>,
): PreconditionGuard? {
    val new = (realBefore(athrow) as? MethodInsnNode)?.takeIf(::isMessageConstructor)?.let(::newOf)
    return new?.let { guardJump(it, athrow.next, targets) }
}

private fun isMessageConstructor(init: MethodInsnNode) =
    init.opcode == INVOKESPECIAL &&
        init.name == "<init>" &&
        init.desc == "(Ljava/lang/String;)V" &&
        (init.owner == ILLEGAL_ARGUMENT || init.owner == ILLEGAL_STATE)

// Newest first, the code before the constructor call is either the `toString()` of a local stored just before the
// construction, or a default literal.
private val VIA_LOCAL = listOf(INVOKEVIRTUAL, ALOAD, DUP, NEW, ASTORE)
private val LITERAL = listOf(LDC, DUP, NEW)

private fun newOf(init: MethodInsnNode): TypeInsnNode? {
    val before = generateSequence(realBefore(init)) { realBefore(it) }.take(VIA_LOCAL.size).toList()
    val opcodes = before.map { it.opcode }
    val new =
        when {
            opcodes.take(LITERAL.size) == LITERAL && (before[0] as LdcInsnNode).cst in DEFAULT_MESSAGES ->
                before[LITERAL.indexOf(NEW)]
            opcodes == VIA_LOCAL && isToStringOfStoredLocal(before) -> before[VIA_LOCAL.indexOf(NEW)]
            else -> null
        }
    return (new as? TypeInsnNode)?.takeIf { it.desc == init.owner }
}

private fun isToStringOfStoredLocal(before: List<AbstractInsnNode>): Boolean {
    val call = before[0]
    val load = before[1]
    val store = before.last()
    return call is MethodInsnNode &&
        call.owner == "java/lang/Object" &&
        call.name == "toString" &&
        load is VarInsnNode &&
        store is VarInsnNode &&
        load.`var` == store.`var`
}

// The jump over the throw: the nearest one before the construction, to the label after the `ATHROW` ([end]), with no
// way into the code between (a jump into it would still throw once the guard is gone).
private fun guardJump(
    new: TypeInsnNode,
    end: AbstractInsnNode?,
    targets: Set<LabelNode>,
): PreconditionGuard? {
    val stop =
        generateSequence(new.previous) { it.previous }
            .firstOrNull { it is JumpInsnNode || it in targets || it.opcode in JSR..RETURN || it.opcode == ATHROW }
    val jump = (stop as? JumpInsnNode)?.takeIf { it.label === end && it.isConditional() }
    return jump?.let { PreconditionGuard(it, new.desc) }
}

/**
 * Removes the check of an inlined `require`, `check`, `requireNotNull` or `checkNotNull`: the jump over the throw
 * becomes pops and a `GOTO` to the code after it, so the condition always passes and the value of the `NotNull`
 * forms (still on the stack) flows on, null included. A hand-written guard that builds the same exception from a
 * message local, or with a stdlib default message, has the same bytecode and is a site too.
 */
internal object PreconditionRemovalOperator : Operator {
    override val id = OperatorId("precondition-removal")

    // The site is the `ATHROW` that no other operator reads, so the guarding jump stays free for them.
    override fun sites(
        method: MethodNode,
        cls: ClassInfo,
    ): List<Site> {
        val targets by lazy { jumpTargets(method) }
        return method.instructions
            .filter { it.opcode == ATHROW }
            .mapNotNull { athrow -> guardOf(athrow, targets)?.let { Site(athrow, "remove precondition: ${it.name}") } }
    }

    override fun apply(
        method: MethodNode,
        site: Site,
    ) {
        val jump =
            checkNotNull(
                guardOf(site.instruction, jumpTargets(method)),
            ) { "No guard at ${site.description}" }.jump
        val skip = InsnList()
        repeat(jump.operands()) { skip.add(InsnNode(POP)) }
        skip.add(JumpInsnNode(GOTO, jump.label))
        method.instructions.insertBefore(jump, skip)
        method.instructions.remove(jump)
    }
}
