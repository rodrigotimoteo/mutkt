package com.github.rodrigotimoteo.mutkt.asm.operators

import org.objectweb.asm.Opcodes.ACONST_NULL
import org.objectweb.asm.Opcodes.ALOAD
import org.objectweb.asm.Opcodes.ARRAYLENGTH
import org.objectweb.asm.Opcodes.CHECKCAST
import org.objectweb.asm.Opcodes.DCMPG
import org.objectweb.asm.Opcodes.DNEG
import org.objectweb.asm.Opcodes.DREM
import org.objectweb.asm.Opcodes.DUP
import org.objectweb.asm.Opcodes.GETFIELD
import org.objectweb.asm.Opcodes.GETSTATIC
import org.objectweb.asm.Opcodes.I2L
import org.objectweb.asm.Opcodes.I2S
import org.objectweb.asm.Opcodes.IADD
import org.objectweb.asm.Opcodes.IALOAD
import org.objectweb.asm.Opcodes.ILOAD
import org.objectweb.asm.Opcodes.INEG
import org.objectweb.asm.Opcodes.INSTANCEOF
import org.objectweb.asm.Opcodes.INVOKEDYNAMIC
import org.objectweb.asm.Opcodes.INVOKEINTERFACE
import org.objectweb.asm.Opcodes.INVOKESPECIAL
import org.objectweb.asm.Opcodes.INVOKEVIRTUAL
import org.objectweb.asm.Opcodes.ISHL
import org.objectweb.asm.Opcodes.LCMP
import org.objectweb.asm.Opcodes.LDC
import org.objectweb.asm.Opcodes.LXOR
import org.objectweb.asm.Opcodes.NEW
import org.objectweb.asm.Opcodes.SALOAD
import org.objectweb.asm.Type
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.InvokeDynamicInsnNode
import org.objectweb.asm.tree.MethodInsnNode

/**
 * The values the straight-line [code] leaves on the stack, counting a long or double as one. Null unless every
 * instruction is a plain expression step (loads, constants, field reads, arithmetic, comparisons, conversions, calls,
 * a construction) that pops only values the code itself pushed. Stores, branches and stack shuffles are not.
 */
internal fun valuesPushed(code: List<AbstractInsnNode>): Int? =
    code.fold<AbstractInsnNode, Int?>(0) { depth, insn -> depth?.let { step(it, insn) } }

private fun step(
    depth: Int,
    insn: AbstractInsnNode,
): Int? = effect(insn)?.let { (pops, pushes) -> if (pops > depth) null else depth + pushes - pops }

// Values popped and pushed; labels, line numbers and frames have no opcode.
private fun effect(insn: AbstractInsnNode): Pair<Int, Int>? =
    when (insn.opcode) {
        -1 -> 0 to 0
        in ACONST_NULL..LDC, in ILOAD..ALOAD, GETSTATIC, NEW -> 0 to 1
        DUP -> 1 to 2
        in IALOAD..SALOAD, in IADD..DREM, in ISHL..LXOR, in LCMP..DCMPG -> 2 to 1
        in INEG..DNEG, in I2L..I2S, GETFIELD, ARRAYLENGTH, CHECKCAST, INSTANCEOF -> 1 to 1
        in INVOKEVIRTUAL..INVOKEDYNAMIC -> callEffect(insn)
        else -> null
    }

private fun callEffect(insn: AbstractInsnNode): Pair<Int, Int> {
    val desc = (insn as? MethodInsnNode)?.desc ?: (insn as InvokeDynamicInsnNode).desc
    val receiver =
        if (insn.opcode == INVOKEVIRTUAL ||
            insn.opcode == INVOKESPECIAL ||
            insn.opcode == INVOKEINTERFACE
        ) {
            1
        } else {
            0
        }
    return Type.getArgumentTypes(desc).size + receiver to if (Type.getReturnType(desc) == Type.VOID_TYPE) 0 else 1
}
