package com.github.rodrigotimoteo.mutkt.asm.operators

import org.objectweb.asm.Opcodes.ALOAD
import org.objectweb.asm.Opcodes.ANEWARRAY
import org.objectweb.asm.Opcodes.ARETURN
import org.objectweb.asm.Opcodes.ARRAYLENGTH
import org.objectweb.asm.Opcodes.ASTORE
import org.objectweb.asm.Opcodes.ATHROW
import org.objectweb.asm.Opcodes.BIPUSH
import org.objectweb.asm.Opcodes.CHECKCAST
import org.objectweb.asm.Opcodes.DCMPG
import org.objectweb.asm.Opcodes.DNEG
import org.objectweb.asm.Opcodes.DREM
import org.objectweb.asm.Opcodes.GETFIELD
import org.objectweb.asm.Opcodes.GETSTATIC
import org.objectweb.asm.Opcodes.GOTO
import org.objectweb.asm.Opcodes.I2L
import org.objectweb.asm.Opcodes.I2S
import org.objectweb.asm.Opcodes.IADD
import org.objectweb.asm.Opcodes.IALOAD
import org.objectweb.asm.Opcodes.IASTORE
import org.objectweb.asm.Opcodes.ICONST_0
import org.objectweb.asm.Opcodes.ICONST_5
import org.objectweb.asm.Opcodes.ICONST_M1
import org.objectweb.asm.Opcodes.IFEQ
import org.objectweb.asm.Opcodes.IFLE
import org.objectweb.asm.Opcodes.IFNONNULL
import org.objectweb.asm.Opcodes.IFNULL
import org.objectweb.asm.Opcodes.IF_ACMPNE
import org.objectweb.asm.Opcodes.IF_ICMPEQ
import org.objectweb.asm.Opcodes.IINC
import org.objectweb.asm.Opcodes.ILOAD
import org.objectweb.asm.Opcodes.INEG
import org.objectweb.asm.Opcodes.INSTANCEOF
import org.objectweb.asm.Opcodes.INVOKESTATIC
import org.objectweb.asm.Opcodes.IRETURN
import org.objectweb.asm.Opcodes.ISHL
import org.objectweb.asm.Opcodes.ISTORE
import org.objectweb.asm.Opcodes.LCMP
import org.objectweb.asm.Opcodes.LCONST_0
import org.objectweb.asm.Opcodes.LCONST_1
import org.objectweb.asm.Opcodes.LDC
import org.objectweb.asm.Opcodes.LOOKUPSWITCH
import org.objectweb.asm.Opcodes.LXOR
import org.objectweb.asm.Opcodes.NEW
import org.objectweb.asm.Opcodes.NEWARRAY
import org.objectweb.asm.Opcodes.NOP
import org.objectweb.asm.Opcodes.POP
import org.objectweb.asm.Opcodes.PUTFIELD
import org.objectweb.asm.Opcodes.PUTSTATIC
import org.objectweb.asm.Opcodes.RETURN
import org.objectweb.asm.Opcodes.SALOAD
import org.objectweb.asm.Opcodes.SASTORE
import org.objectweb.asm.Opcodes.SIPUSH
import org.objectweb.asm.Opcodes.TABLESWITCH
import org.objectweb.asm.Type
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.InsnNode
import org.objectweb.asm.tree.IntInsnNode
import org.objectweb.asm.tree.InvokeDynamicInsnNode
import org.objectweb.asm.tree.JumpInsnNode
import org.objectweb.asm.tree.LdcInsnNode
import org.objectweb.asm.tree.MethodInsnNode

// How far the walk from a constant looks for the instruction that pops it.
private const val MAX_STEPS = 64
private const val ARRAY_STORE_POPS = 3

private val ENDS = setOf(ATHROW, RETURN, TABLESWITCH, LOOKUPSWITCH) + (IRETURN..ARETURN)

// Values popped and pushed per opcode (a long counts as one value); calls are computed from their descriptor.
private val EFFECTS: Map<Int, Pair<Int, Int>> =
    effect(0, 1, ICONST_M1..LDC, ILOAD..ALOAD, listOf(GETSTATIC, NEW)) +
        effect(0, 0, listOf(NOP, IINC, RETURN)) +
        effect(1, 1, INEG..DNEG, I2L..I2S, listOf(ARRAYLENGTH, CHECKCAST, INSTANCEOF, NEWARRAY, ANEWARRAY, GETFIELD)) +
        effect(1, 0, ISTORE..ASTORE, IFEQ..IFLE, IRETURN..ARETURN, listOf(POP, IFNULL, IFNONNULL, PUTSTATIC)) +
        effect(1, 0, listOf(ATHROW, TABLESWITCH, LOOKUPSWITCH)) +
        effect(2, 1, IALOAD..SALOAD, IADD..DREM, ISHL..LXOR, LCMP..DCMPG) +
        effect(2, 0, IF_ICMPEQ..IF_ACMPNE, listOf(PUTFIELD)) +
        effect(ARRAY_STORE_POPS, 0, IASTORE..SASTORE)

private fun effect(
    pops: Int,
    pushes: Int,
    vararg opcodes: Iterable<Int>,
): Map<Int, Pair<Int, Int>> = opcodes.flatMap { it }.associateWith { pops to pushes }

/** The instruction that pops a constant and the position (0 is the deepest) of the constant among its operands. */
internal class Popper(
    val insn: AbstractInsnNode,
    val operand: Int,
)

/**
 * The instruction that pops the value [pushed] leaves on the stack, found along the code after it and through
 * `GOTO` (the arms of an `if` expression join before their consumer). Null where the walk gives up: a `DUP`, a
 * stack shuffle or other code it does not model, a path that discards the value or runs on too long.
 */
internal fun popperOf(pushed: AbstractInsnNode): Popper? {
    var above = 0
    var open = true
    return pathAfter(pushed).take(MAX_STEPS).takeWhile { open }.firstNotNullOfOrNull { insn ->
        val (pops, pushes) = stackEffect(insn) ?: (Int.MAX_VALUE to 0)
        when {
            pops == Int.MAX_VALUE || (pops <= above && insn.opcode in ENDS) -> null.also { open = false }
            pops > above -> Popper(insn, pops - 1 - above)
            else -> null.also { above += pushes - pops }
        }
    }
}

private fun pathAfter(insn: AbstractInsnNode): Sequence<AbstractInsnNode> =
    generateSequence(insn.next) { if (it.opcode == GOTO) (it as JumpInsnNode).label else it.next }
        .filter { it.opcode >= 0 && it.opcode != GOTO }

private fun stackEffect(insn: AbstractInsnNode): Pair<Int, Int>? =
    when (insn) {
        is MethodInsnNode -> callEffect(insn.desc, if (insn.opcode == INVOKESTATIC) 0 else 1)
        is InvokeDynamicInsnNode -> callEffect(insn.desc, 0)
        else -> EFFECTS[insn.opcode]
    }

private fun callEffect(
    desc: String,
    receiver: Int,
) = Type.getArgumentTypes(desc).size + receiver to if (Type.getReturnType(desc) == Type.VOID_TYPE) 0 else 1

internal fun numberOf(insn: AbstractInsnNode): Number? =
    when (insn.opcode) {
        in ICONST_M1..ICONST_5 -> insn.opcode - ICONST_0
        BIPUSH, SIPUSH -> (insn as IntInsnNode).operand
        LCONST_0, LCONST_1 -> (insn.opcode - LCONST_0).toLong()
        LDC -> (insn as LdcInsnNode).cst as? Int ?: insn.cst as? Long
        else -> null
    }

internal fun numberInsn(value: Number): AbstractInsnNode =
    when {
        value is Long && value in 0L..1L -> InsnNode(LCONST_0 + value.toInt())
        value is Long -> LdcInsnNode(value)
        value.toInt() in ICONST_M1 - ICONST_0..ICONST_5 - ICONST_0 -> InsnNode(ICONST_0 + value.toInt())
        value.toInt() in Byte.MIN_VALUE..Byte.MAX_VALUE -> IntInsnNode(BIPUSH, value.toInt())
        value.toInt() in Short.MIN_VALUE..Short.MAX_VALUE -> IntInsnNode(SIPUSH, value.toInt())
        else -> LdcInsnNode(value.toInt())
    }
