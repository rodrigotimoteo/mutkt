package com.github.rodrigotimoteo.mutkt.asm.filters

import com.github.rodrigotimoteo.mutkt.asm.SiteFilter
import org.objectweb.asm.Opcodes.ACONST_NULL
import org.objectweb.asm.Opcodes.ALOAD
import org.objectweb.asm.Opcodes.BIPUSH
import org.objectweb.asm.Opcodes.DCONST_0
import org.objectweb.asm.Opcodes.DCONST_1
import org.objectweb.asm.Opcodes.DLOAD
import org.objectweb.asm.Opcodes.GETSTATIC
import org.objectweb.asm.Opcodes.GOTO
import org.objectweb.asm.Opcodes.ICONST_0
import org.objectweb.asm.Opcodes.ICONST_1
import org.objectweb.asm.Opcodes.IFEQ
import org.objectweb.asm.Opcodes.ILOAD
import org.objectweb.asm.Opcodes.LCONST_0
import org.objectweb.asm.Opcodes.LCONST_1
import org.objectweb.asm.Opcodes.LDC
import org.objectweb.asm.Opcodes.LLOAD
import org.objectweb.asm.Opcodes.PUTFIELD
import org.objectweb.asm.Opcodes.PUTSTATIC
import org.objectweb.asm.Opcodes.SIPUSH
import org.objectweb.asm.Type
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.FieldInsnNode
import org.objectweb.asm.tree.JumpInsnNode
import org.objectweb.asm.tree.LabelNode
import org.objectweb.asm.tree.LdcInsnNode
import org.objectweb.asm.tree.LocalVariableNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode
import org.objectweb.asm.tree.VarInsnNode

// The continuation's fields for spilled locals: Z$0 for a Boolean, I$0 for an int, which kotlinc also uses for a
// Boolean it got from a comparison.
private val SPILL_FIELD = Regex("""[ZI]\$\d+""")

/**
 * In a suspend function or `invokeSuspend`: the `IFEQ` of `ILOAD x; IFEQ a; ICONST_1; GOTO b; a: ICONST_0; b:` with
 * which kotlinc reads a Boolean it spilled to the continuation, when the value goes on as a Boolean (an argument, a
 * boxed result or a field value). The local is a Boolean the debug info names and the state machine spills, or a slot
 * no variable covers (a stack value kotlinc parked in a temporary around a suspension).
 * `if (b) 1 else 0` hands the value on as an Int and `n != 0` tests an Int, so both stay, and so does a Boolean that
 * is never spilled. The one user code with the shape, `if (b) true else false` on a spilled `b`, compiles to the
 * plain read. Needs debug info (the local's type).
 */
internal object BooleanSpillFilter : SiteFilter {
    override val rule = "coroutine plumbing"

    override fun noise(
        className: String,
        method: MethodNode,
    ): Set<AbstractInsnNode> {
        if (!isSuspendShape(method) || method.localVariables.isNullOrEmpty()) return emptySet()
        val spilled = method.instructions.mapNotNull { spilledBoolean(it, method) }.toSet()
        return method.instructions
            .mapNotNull { load ->
                (realAfter(load) as? JumpInsnNode)?.takeIf { isNormalisedRead(load, it, method, spilled) }
            }.toSet()
    }

    private fun isNormalisedRead(
        load: AbstractInsnNode,
        jump: JumpInsnNode,
        method: MethodNode,
        spilled: Set<Pair<String, Int>>,
    ): Boolean {
        val one = realAfter(jump)
        val back = one?.let(::realAfter) as? JumpInsnNode
        val zero = back?.let(::realAfter)
        val consumer = zero?.let(::realAfter)
        return load is VarInsnNode &&
            load.opcode == ILOAD &&
            jump.opcode == IFEQ &&
            one?.opcode == ICONST_1 &&
            back?.opcode == GOTO &&
            zero?.opcode == ICONST_0 &&
            realAfter(jump.label) === zero &&
            realAfter(back.label) === consumer &&
            isDiamond(load, jump, back, method) &&
            isSpilled(load, method, spilled) &&
            takesBoolean(consumer)
    }

    // Only the whole expression is the coercion: nothing else jumps to its two values, and no test of an `&&` or `||`
    // before it falls into it (`sink(a && b)` shares the `ICONST_0` of `b` with `a`).
    private fun isDiamond(
        load: AbstractInsnNode,
        jump: JumpInsnNode,
        back: JumpInsnNode,
        method: MethodNode,
    ): Boolean {
        fun sources(label: LabelNode) = method.instructions.count { label in it.jumpTargets() }
        val between = generateSequence(jump.next) { it.next }.takeWhile { it.opcode < 0 }.filterIsInstance<LabelNode>()
        val before = realBefore(load) as? JumpInsnNode
        return sources(jump.label) == 1 &&
            sources(back.label) == 1 &&
            between.all { sources(it) == 0 } &&
            (before == null || before.opcode == GOTO)
    }

    private fun isSpilled(
        load: VarInsnNode,
        method: MethodNode,
        spilled: Set<Pair<String, Int>>,
    ): Boolean {
        val local = localAt(load, method)
        return local == null || local.desc == "Z" && local.name to local.index in spilled
    }

    // `ILOAD x; PUTFIELD Z$n` saves a Boolean the debug info names.
    private fun spilledBoolean(
        put: AbstractInsnNode,
        method: MethodNode,
    ): Pair<String, Int>? {
        val load = realBefore(put) as? VarInsnNode
        val saves = put is FieldInsnNode && put.opcode == PUTFIELD && put.name.matches(SPILL_FIELD)
        return load
            ?.takeIf { saves && it.opcode == ILOAD }
            ?.let { localAt(it, method) }
            ?.takeIf { it.desc == "Z" }
            ?.let { it.name to it.index }
    }

    // The variable the debug info says lives in the slot of [load] there, of any type.
    private fun localAt(
        load: VarInsnNode,
        method: MethodNode,
    ): LocalVariableNode? {
        val at = method.instructions.indexOf(load)
        return method.localVariables.firstOrNull {
            it.index == load.`var` &&
                method.instructions.indexOf(it.start) <= at &&
                at < method.instructions.indexOf(it.end)
        }
    }

    // The pushes of the arguments after the value and the state machine's own spills (`ALOAD c; ILOAD x; PUTFIELD`,
    // which leave the stack as they found it), then the call or store that takes the value as a Boolean.
    private fun takesBoolean(first: AbstractInsnNode?): Boolean {
        var slots = 0
        var insn = first
        while (insn != null) {
            slots += stackEffect(insn, slots) ?: break
            insn = realAfter(insn)
        }
        return when (insn) {
            is MethodInsnNode -> {
                val args = Type.getArgumentTypes(insn.desc)
                args.indices.any { args[it] == Type.BOOLEAN_TYPE && args.drop(it + 1).sumOf(Type::getSize) == slots }
            }
            is FieldInsnNode -> (insn.opcode == PUTFIELD || insn.opcode == PUTSTATIC) && insn.desc == "Z" && slots == 0
            else -> false
        }
    }

    // The change a pushed argument or a spill makes to the stack above the value, null for anything else. A store
    // that reaches below the pushes would take the value itself, so it is no spill. Newer kotlinc wraps a spilled
    // object in `nullOutSpilledVariable`, which takes an Object and returns it.
    private fun stackEffect(
        insn: AbstractInsnNode,
        above: Int,
    ): Int? =
        when {
            insn.isCall("kotlin/coroutines/jvm/internal/SpillingKt", "nullOutSpilledVariable") -> 0
            insn is FieldInsnNode && insn.opcode == PUTFIELD ->
                (-1 - Type.getType(insn.desc).size).takeIf { -it <= above }
            else -> pushSize(insn)
        }

    private fun pushSize(insn: AbstractInsnNode): Int? =
        when (insn.opcode) {
            LCONST_0, LCONST_1, DCONST_0, DCONST_1, LLOAD, DLOAD -> 2
            in ACONST_NULL..DCONST_1, BIPUSH, SIPUSH, in ILOAD..ALOAD -> 1
            LDC -> if ((insn as LdcInsnNode).cst is Long || insn.cst is Double) 2 else 1
            GETSTATIC -> Type.getType((insn as FieldInsnNode).desc).size
            else -> null
        }
}
