package com.github.rodrigotimoteo.mutkt.asm.operators

import com.github.rodrigotimoteo.mutkt.asm.ClassInfo
import com.github.rodrigotimoteo.mutkt.asm.Operator
import com.github.rodrigotimoteo.mutkt.asm.Site
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import org.objectweb.asm.Opcodes.ASTORE
import org.objectweb.asm.Opcodes.ATHROW
import org.objectweb.asm.Opcodes.IFNONNULL
import org.objectweb.asm.Opcodes.IFNULL
import org.objectweb.asm.Opcodes.IINC
import org.objectweb.asm.Opcodes.ISTORE
import org.objectweb.asm.Opcodes.JSR
import org.objectweb.asm.Opcodes.MONITORENTER
import org.objectweb.asm.Opcodes.MONITOREXIT
import org.objectweb.asm.Opcodes.RETURN
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.JumpInsnNode
import org.objectweb.asm.tree.LabelNode
import org.objectweb.asm.tree.MethodNode

// `a && b` compiles to `a; IFEQ F; b; IFEQ F; T:` (both jumps leave for F) and `a || b` to `a; IFNE T; b; IFEQ F; T:`
// (the first jump goes to the label that follows the second). Either way the first jump moves: negated, to the
// other exit. The chain is the first conditional jump after `first` with only the code of the second operand between.
private class ConnectiveChain(
    val second: JumpInsnNode,
    val isAnd: Boolean,
) {
    val description get() = if (isAnd) "replace && with ||" else "replace || with &&"
}

// Code the operand may not hold: a store (the new edge would skip it), and returns, switches, throws and monitors,
// which leave straight-line code.
private fun AbstractInsnNode.blocksChain() =
    opcode in ISTORE..ASTORE ||
        opcode == IINC ||
        opcode in JSR..RETURN ||
        opcode == ATHROW ||
        opcode in MONITORENTER..MONITOREXIT

private fun negation(opcode: Int) =
    when (opcode) {
        IFNULL -> IFNONNULL
        IFNONNULL -> IFNULL
        // The other conditional opcodes come in consecutive pairs, equal then not equal and so on.
        else -> ((opcode + 1) xor 1) - 1
    }

private fun chainOf(
    first: JumpInsnNode,
    targets: Set<LabelNode>,
): ConnectiveChain? {
    val operand =
        generateSequence(first.next) { it.next }
            .takeWhile { it !in targets && !it.blocksChain() && it !is JumpInsnNode }
            .toList()
    val second = (operand.lastOrNull() ?: first).next as? JumpInsnNode
    return when {
        !first.isConditional() || second == null || !second.isConditional() -> null
        // Both edges must reach their exit with the same stack: the operand pushes exactly what its jump pops.
        valuesPushed(operand) != second.operands() -> null
        first.label === second.next -> ConnectiveChain(second, isAnd = false).takeIf { second.label !== first.label }
        first.label === second.label -> ConnectiveChain(second, isAnd = true)
        else -> null
    }
}

/**
 * Swaps the connective of two adjacent conditions in a compiled jump chain: `a && b` becomes `a || b` and `a || b`
 * becomes `a && b`. The chain is named as compiled, so a condition that kotlinc tests through its negation (the
 * `a && b` of `a && b || c`) reads as its De Morgan form.
 */
internal object LogicalConnectivesOperator : Operator {
    override val id = OperatorId("logical-connectives")

    override fun sites(
        method: MethodNode,
        cls: ClassInfo,
    ): List<Site> {
        val targets = jumpTargets(method)
        return method.instructions.filterIsInstance<JumpInsnNode>().mapNotNull { first ->
            chainOf(first, targets)?.let { Site(first, it.description) }
        }
    }

    override fun apply(
        method: MethodNode,
        site: Site,
    ) {
        val first = site.instruction as JumpInsnNode
        val chain = checkNotNull(chainOf(first, jumpTargets(method))) { "No jump chain at ${site.description}" }
        first.opcode = negation(first.opcode)
        first.label =
            if (chain.isAnd) {
                LabelNode().also { method.instructions.insert(chain.second, it) }
            } else {
                chain.second.label
            }
    }
}
