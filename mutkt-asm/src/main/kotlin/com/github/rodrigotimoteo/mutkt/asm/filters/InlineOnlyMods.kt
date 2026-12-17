package com.github.rodrigotimoteo.mutkt.asm.filters

import com.github.rodrigotimoteo.mutkt.asm.lineOf
import org.objectweb.asm.Opcodes.BIPUSH
import org.objectweb.asm.Opcodes.DADD
import org.objectweb.asm.Opcodes.DCMPG
import org.objectweb.asm.Opcodes.DCONST_0
import org.objectweb.asm.Opcodes.DLOAD
import org.objectweb.asm.Opcodes.DREM
import org.objectweb.asm.Opcodes.DSTORE
import org.objectweb.asm.Opcodes.FADD
import org.objectweb.asm.Opcodes.FCMPG
import org.objectweb.asm.Opcodes.FCONST_0
import org.objectweb.asm.Opcodes.FLOAD
import org.objectweb.asm.Opcodes.FREM
import org.objectweb.asm.Opcodes.FSTORE
import org.objectweb.asm.Opcodes.GOTO
import org.objectweb.asm.Opcodes.IADD
import org.objectweb.asm.Opcodes.IAND
import org.objectweb.asm.Opcodes.ICONST_0
import org.objectweb.asm.Opcodes.ICONST_1
import org.objectweb.asm.Opcodes.IFNE
import org.objectweb.asm.Opcodes.ILOAD
import org.objectweb.asm.Opcodes.INEG
import org.objectweb.asm.Opcodes.INVOKESTATIC
import org.objectweb.asm.Opcodes.IOR
import org.objectweb.asm.Opcodes.IREM
import org.objectweb.asm.Opcodes.ISHR
import org.objectweb.asm.Opcodes.ISTORE
import org.objectweb.asm.Opcodes.IXOR
import org.objectweb.asm.Opcodes.LADD
import org.objectweb.asm.Opcodes.LAND
import org.objectweb.asm.Opcodes.LLOAD
import org.objectweb.asm.Opcodes.LNEG
import org.objectweb.asm.Opcodes.LOR
import org.objectweb.asm.Opcodes.LREM
import org.objectweb.asm.Opcodes.LSHR
import org.objectweb.asm.Opcodes.LSTORE
import org.objectweb.asm.Opcodes.LXOR
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode
import org.objectweb.asm.tree.VarInsnNode

private class Bits(
    val xor: Int,
    val neg: Int,
    val or: Int,
    val and: Int,
    val shr: Int,
    val add: Int,
)

// `val r = this % other; r + (other and (((r xor other) and (r or -r)) shr 31))`, from the `%` on.
private fun integerMod(
    store: Int,
    load: Int,
    b: Bits,
): List<Int> = listOf(store, load, load, load, load, b.xor, load, load, b.neg, b.or, b.and, BIPUSH, b.shr, b.and, b.add)

// `val r = this % other; if (r != 0.0 && r.sign != other.sign) r + other else r`, from the `%` on.
private fun floatingMod(
    store: Int,
    load: Int,
    zero: Int,
    cmp: Int,
    add: Int,
): List<Int> {
    val signs = listOf(load, INVOKESTATIC, load, INVOKESTATIC, cmp, IFNE, ICONST_1, GOTO, ICONST_0, IFNE)
    return listOf(store, load, zero, cmp, IFNE, ICONST_1, GOTO, ICONST_0, IFNE) + signs +
        listOf(load, load, add, GOTO, load)
}

private val MODS =
    mapOf(
        IREM to integerMod(ISTORE, ILOAD, Bits(IXOR, INEG, IOR, IAND, ISHR, IADD)),
        LREM to integerMod(LSTORE, LLOAD, Bits(LXOR, LNEG, LOR, LAND, LSHR, LADD)),
        DREM to floatingMod(DSTORE, DLOAD, DCONST_0, DCMPG, DADD),
        FREM to floatingMod(FSTORE, FLOAD, FCONST_0, FCMPG, FADD),
    )

/**
 * The remainder, the spilled result and the correction of `mod` on a number: all of it is the function's body. A
 * remainder the user wrote, or a `val r` of their own, has a named local and fails [isInlineTemp].
 */
internal fun modBodies(method: MethodNode): List<AbstractInsnNode> =
    method.instructions.flatMap { rem -> modBody(rem, method) }

private fun modBody(
    rem: AbstractInsnNode,
    method: MethodNode,
): List<AbstractInsnNode> {
    val body = MODS[rem.opcode]?.let { following(rem, it) }
    val store = body?.first() as? VarInsnNode
    val load = body?.get(1) as? VarInsnNode
    val isCopy =
        store != null &&
            load != null &&
            load.`var` == store.`var` &&
            lineOf(store) != null &&
            body.filterIsInstance<MethodInsnNode>().all {
                it.isCall("java/lang/Math", "signum") &&
                    it.desc == signum(rem)
            } &&
            isInlineTemp(store, load, method)
    return if (isCopy) listOf(rem) + body.orEmpty() else emptyList()
}

private fun signum(rem: AbstractInsnNode) = if (rem.opcode == DREM) "(D)D" else "(F)F"
