package com.github.rodrigotimoteo.mutkt.asm.filters

import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.JumpInsnNode
import org.objectweb.asm.tree.LocalVariableNode
import org.objectweb.asm.tree.MethodNode

internal const val SEARCH_WINDOW = 40

/**
 * What an @InlineOnly function that takes a lambda leaves around the lambda's `$i$a$` marker: the jump after it
 * that re-tests the lambda's boolean (`takeIf`, `takeUnless`), the emptiness test before it and the jump over it
 * (`ifEmpty`, `ifBlank`), and the bounds check of `List.getOrElse`. The lambda's own code is the project's.
 */
internal fun lambdaTails(method: MethodNode): List<AbstractInsnNode> =
    inlineOnlyLambdas(method).flatMap { marker ->
        when (lambdaCallee(marker)) {
            "takeIf" -> following(marker.end, Opcodes.IFEQ, Opcodes.ALOAD, Opcodes.GOTO, Opcodes.ACONST_NULL)
            "takeUnless" -> following(marker.end, Opcodes.IFNE, Opcodes.ALOAD, Opcodes.GOTO, Opcodes.ACONST_NULL)
            "ifEmpty", "ifBlank" -> emptinessHead(marker, method) + following(marker.end, Opcodes.GOTO).orEmpty()
            "getOrElse" -> boundsCheck(marker)
            else -> null
        }.orEmpty()
    }

private fun before(marker: LocalVariableNode) =
    generateSequence<AbstractInsnNode>(marker.start) {
        it.previous
    }.take(SEARCH_WINDOW)

// From the spilled test to the lambda: the test, its jump and the constants of a boolean value. The jump over the
// lambda must leave past its end, or the test is an earlier one of the user's.
private fun emptinessHead(
    marker: LocalVariableNode,
    method: MethodNode,
): List<AbstractInsnNode> {
    val test = before(marker).firstOrNull { isEmptinessTest(it) && isSpilled(it, method) }
    val head =
        test
            ?.let { generateSequence(it) { insn -> insn.next }.takeWhile { insn -> insn !== marker.start } }
            ?.filter { it.opcode >= 0 }
            ?.toList()
            .orEmpty()
    val over = head.filterIsInstance<JumpInsnNode>().lastOrNull()
    return if (over != null &&
        method.instructions.indexOf(over.label) > method.instructions.indexOf(marker.end)
    ) {
        head
    } else {
        emptyList()
    }
}

// `0 <= i && i < size` as a value, then `if` on it: `get(i)` runs only when it holds.
private fun boundsCheck(marker: LocalVariableNode): List<AbstractInsnNode> {
    val shape =
        listOf(
            Opcodes.ILOAD,
            Opcodes.IF_ICMPGT,
            Opcodes.ILOAD,
            Opcodes.ALOAD,
            Opcodes.INVOKEINTERFACE,
            Opcodes.IF_ICMPGE,
            Opcodes.ICONST_1,
            Opcodes.GOTO,
            Opcodes.ICONST_0,
            Opcodes.GOTO,
            Opcodes.ICONST_0,
            Opcodes.IFEQ,
            Opcodes.ALOAD,
            Opcodes.ILOAD,
            Opcodes.INVOKEINTERFACE,
            Opcodes.GOTO,
        )
    return before(marker)
        .filter { it.opcode == Opcodes.ICONST_0 }
        .firstNotNullOfOrNull { start ->
            following(start, shape)
                ?.takeIf {
                    it[SIZE_CALL].isCall("java/util/List", "size") && it[GET_CALL].isCall("java/util/List", "get")
                }?.let { listOf(start) + it }
        }.orEmpty()
}

private const val SIZE_CALL = 4
private const val GET_CALL = 14
