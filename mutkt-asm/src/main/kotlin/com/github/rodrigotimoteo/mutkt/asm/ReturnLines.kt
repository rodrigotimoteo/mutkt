package com.github.rodrigotimoteo.mutkt.asm

import org.objectweb.asm.Opcodes.ALOAD
import org.objectweb.asm.Opcodes.ARETURN
import org.objectweb.asm.Opcodes.ILOAD
import org.objectweb.asm.Opcodes.IRETURN
import org.objectweb.asm.Opcodes.ISTORE
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.LineNumberNode
import org.objectweb.asm.tree.VarInsnNode

/**
 * Where a site is reported: its own position, except that a returned value out of an inlined block is reported where
 * it is written, when that line is one of the same file.
 */
internal fun SourceMap.reported(site: AbstractInsnNode): SourcePosition {
    val at = checkNotNull(position(lineOf(site)))
    val value = position(valueLine(site))
    return value?.takeIf { it.file == at.file && it.line != null } ?: at
}

// A `return` out of an inlined lambda (`synchronized`, `withLock`, `use`) stores the value, runs the exit code of the
// block and returns it. kotlinc repeats the line of the block's call before that store, so the return would be on it;
// the value's own line is the one before the repeat. Nested blocks store again.
private fun valueLine(site: AbstractInsnNode): Int? {
    var line = lineOf(site)
    var consumer = site.takeIf { it.opcode in IRETURN..ARETURN }
    while (consumer != null) {
        val repeat = repeatedLine(consumer)
        line = repeat?.let { lineOf(it.previous) } ?: line
        consumer = repeat?.let { before(it).firstOrNull { node -> node.opcode >= 0 } }?.next
    }
    return line
}

// The line number right before the store of the local that [consumer] takes, when no line number comes between the
// store and the load: a `return` the compiler wrote on a line of its own keeps that one.
private fun repeatedLine(consumer: AbstractInsnNode): LineNumberNode? {
    val load = (codeOrLineBefore(consumer) as? VarInsnNode)?.takeIf { it.opcode in ILOAD..ALOAD } ?: return null
    val store =
        before(load)
            .takeWhile { it !is LineNumberNode }
            .firstOrNull { it is VarInsnNode && it.`var` == load.`var` && it.opcode == load.opcode - ILOAD + ISTORE }
    return store?.let { codeOrLineBefore(it) as? LineNumberNode }
}

private fun codeOrLineBefore(node: AbstractInsnNode) =
    before(node).firstOrNull { it.opcode >= 0 || it is LineNumberNode }

private fun before(node: AbstractInsnNode) = generateSequence(node.previous) { it.previous }
