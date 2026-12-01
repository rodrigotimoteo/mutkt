package com.github.rodrigotimoteo.mutkt.asm.operators

import com.github.rodrigotimoteo.mutkt.asm.ClassInfo
import com.github.rodrigotimoteo.mutkt.asm.Operator
import com.github.rodrigotimoteo.mutkt.asm.Site
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import org.objectweb.asm.Opcodes.DCONST_0
import org.objectweb.asm.Opcodes.DRETURN
import org.objectweb.asm.Opcodes.FCONST_0
import org.objectweb.asm.Opcodes.FRETURN
import org.objectweb.asm.Opcodes.ICONST_0
import org.objectweb.asm.Opcodes.IRETURN
import org.objectweb.asm.Opcodes.LCONST_0
import org.objectweb.asm.Opcodes.LRETURN
import org.objectweb.asm.Opcodes.POP
import org.objectweb.asm.Opcodes.POP2
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.InsnNode
import org.objectweb.asm.tree.IntInsnNode
import org.objectweb.asm.tree.LdcInsnNode
import org.objectweb.asm.tree.MethodNode

private data class Zeroing(
    val pop: Int,
    val zero: Int,
    val name: String,
)

private val ZEROING =
    mapOf(
        IRETURN to Zeroing(POP, ICONST_0, "ireturn"),
        LRETURN to Zeroing(POP2, LCONST_0, "lreturn"),
        FRETURN to Zeroing(POP, FCONST_0, "freturn"),
        DRETURN to Zeroing(POP2, DCONST_0, "dreturn"),
    )

// Positive zeros only: -0.0 is another value (1 / x tells them apart), so returning 0.0 instead is a real mutant.
private val ZERO_LITERALS = listOf<Any>(0, 0L, 0f, 0.0)

// A value already zero gives a mutant identical in behavior to the original.
private fun isZero(pusher: AbstractInsnNode?) =
    when (pusher) {
        is IntInsnNode -> pusher.operand == 0
        is LdcInsnNode -> pusher.cst in ZERO_LITERALS
        else -> pusher?.opcode in ZEROING.values.map { it.zero }
    }

/** Replaces the value returned by an int, long, float or double method with zero. */
internal object ReturnValsOperator : Operator {
    override val id = OperatorId("return-vals")

    override fun sites(
        method: MethodNode,
        cls: ClassInfo,
    ): List<Site> {
        // IRETURN also returns booleans, which are left to the boolean-return operators.
        if (method.desc.endsWith(")Z")) return emptyList()
        val values = ReturnedValues(method)
        return method.instructions
            .filter { it.opcode in ZEROING && !isZero(values.pusher(it)) }
            .map { Site(it, "${ZEROING.getValue(it.opcode).name} -> 0") }
    }

    override fun apply(
        method: MethodNode,
        site: Site,
    ) {
        val zeroing = ZEROING.getValue(site.instruction.opcode)
        method.instructions.insertBefore(site.instruction, InsnNode(zeroing.pop))
        method.instructions.insertBefore(site.instruction, InsnNode(zeroing.zero))
    }
}
