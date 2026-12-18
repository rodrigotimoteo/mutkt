package com.github.rodrigotimoteo.mutkt.asm.filters

import com.github.rodrigotimoteo.mutkt.asm.lineOf
import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.JumpInsnNode
import org.objectweb.asm.tree.LabelNode
import org.objectweb.asm.tree.LocalVariableNode
import org.objectweb.asm.tree.LookupSwitchInsnNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode
import org.objectweb.asm.tree.TableSwitchInsnNode
import org.objectweb.asm.tree.VarInsnNode

/** True when this is a call of [owner].[name]. */
internal fun AbstractInsnNode.isCall(
    owner: String,
    name: String,
) = this is MethodInsnNode && this.owner == owner && this.name == name

/** The labels this instruction can jump to: a jump's target or a switch's cases and default. */
internal fun AbstractInsnNode.jumpTargets(): List<LabelNode> =
    when (this) {
        is JumpInsnNode -> listOf(label)
        is TableSwitchInsnNode -> labels + dflt
        is LookupSwitchInsnNode -> labels + dflt
        else -> emptyList()
    }

/** The next [count] real instructions after [from], or null when the method ends sooner. */
internal fun reals(
    from: AbstractInsnNode,
    count: Int,
): List<AbstractInsnNode>? =
    generateSequence(realAfter(from)) { realAfter(it) }.take(count).toList().takeIf { it.size == count }

/** The real instructions after [insn] when their opcodes are exactly [opcodes], else null. */
internal fun following(
    insn: AbstractInsnNode,
    opcodes: List<Int>,
): List<AbstractInsnNode>? = reals(insn, opcodes.size)?.takeIf { next -> next.map { it.opcode } == opcodes }

/** [following] with the opcodes spelled out. */
internal fun following(
    insn: AbstractInsnNode,
    vararg opcodes: Int,
): List<AbstractInsnNode>? = following(insn, opcodes.toList())

/**
 * True when [call] reads the receiver kotlinc spilled for an inlined body (`ASTORE n; ALOAD n; call`) in a local
 * the source never named.
 */
internal fun isSpilled(
    call: AbstractInsnNode,
    method: MethodNode,
): Boolean {
    val load = realBefore(call) as? VarInsnNode
    val store = load?.let { realBefore(it) } as? VarInsnNode
    return load != null &&
        store != null &&
        load.opcode == Opcodes.ALOAD &&
        store.opcode == Opcodes.ASTORE &&
        store.`var` == load.`var` &&
        isInlineTemp(store, load, method)
}

/**
 * True when [store] writes a local kotlinc made for an inlined call: it is read on the line it was stored on, and
 * no source variable of that slot is live at [load]. A `val r = ...` read on a later line, or named, is the user's.
 */
internal fun isInlineTemp(
    store: VarInsnNode,
    load: VarInsnNode,
    method: MethodNode,
): Boolean {
    val at = method.instructions.indexOf(load)
    val isNamed = { v: LocalVariableNode ->
        v.index == store.`var` &&
            '$' !in v.name &&
            method.instructions.indexOf(v.start) <= at &&
            at < method.instructions.indexOf(v.end)
    }
    return lineOf(store) == lineOf(load) && method.localVariables.orEmpty().none(isNamed)
}
