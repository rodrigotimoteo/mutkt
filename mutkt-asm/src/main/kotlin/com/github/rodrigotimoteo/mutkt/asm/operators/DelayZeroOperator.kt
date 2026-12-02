package com.github.rodrigotimoteo.mutkt.asm.operators

import com.github.rodrigotimoteo.mutkt.asm.ClassInfo
import com.github.rodrigotimoteo.mutkt.asm.Operator
import com.github.rodrigotimoteo.mutkt.asm.Site
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import org.objectweb.asm.Opcodes.DUP2_X1
import org.objectweb.asm.Opcodes.DUP_X2
import org.objectweb.asm.Opcodes.INVOKESTATIC
import org.objectweb.asm.Opcodes.LCONST_0
import org.objectweb.asm.Opcodes.POP
import org.objectweb.asm.Opcodes.POP2
import org.objectweb.asm.tree.InsnList
import org.objectweb.asm.tree.InsnNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode

private const val OWNER = "kotlinx/coroutines/DelayKt"

// `delay(Long)` and, under a name mangled for the value class, `delay(Duration)` (the raw nanoseconds in a long).
private const val DESC = "(JLkotlin/coroutines/Continuation;)Ljava/lang/Object;"

/**
 * Replaces the time a suspending kotlinx.coroutines `delay` waits by zero. The call itself stays, so the coroutine
 * still reaches it and resumes after it; only the wait is gone. Stack effect: the long under the continuation is
 * dropped and a zero takes its place.
 */
internal object DelayZeroOperator : Operator {
    override val id = OperatorId("delay-zero")

    override fun sites(
        method: MethodNode,
        cls: ClassInfo,
    ): List<Site> =
        method.instructions
            .filterIsInstance<MethodInsnNode>()
            .filter { it.isDelay() }
            .map { Site(it, "delay time -> 0") }

    // Stack: time (two slots), continuation. The continuation moves out, the time is dropped, a zero goes under it.
    override fun apply(
        method: MethodNode,
        site: Site,
    ) = method.instructions.insertBefore(
        site.instruction,
        InsnList().apply {
            listOf(DUP_X2, POP, POP2, LCONST_0, DUP2_X1, POP2).forEach { add(InsnNode(it)) }
        },
    )
}

private fun MethodInsnNode.isDelay() =
    opcode == INVOKESTATIC && owner == OWNER && (name == "delay" || name.startsWith("delay-")) && desc == DESC
