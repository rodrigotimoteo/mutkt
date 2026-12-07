package com.github.rodrigotimoteo.mutkt.asm.filters

import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.LocalVariableNode
import org.objectweb.asm.tree.MethodNode

internal fun realBefore(insn: AbstractInsnNode): AbstractInsnNode? =
    generateSequence(insn.previous) { it.previous }.firstOrNull { it.opcode >= 0 }

internal fun realAfter(insn: AbstractInsnNode): AbstractInsnNode? =
    generateSequence(insn.next) { it.next }.firstOrNull { it.opcode >= 0 }

internal const val FUNCTION_MARKER = "\$i\$f\$"
internal const val LAMBDA_MARKER = "\$i\$a\$"

// A lambda marker reads `$i$a$-<callee>-<enclosing class>$<function>$<n>`.
internal fun lambdaCallee(lambda: LocalVariableNode) =
    lambda.name
        .removePrefix(LAMBDA_MARKER)
        .removePrefix("-")
        .substringBefore('-')

/**
 * The lambda markers of calls to a function without a `$i$f$` marker of its own in the method: kotlinc leaves
 * none for an @InlineOnly function of the standard library, and always one for any other inline function.
 */
internal fun inlineOnlyLambdas(method: MethodNode): List<LocalVariableNode> {
    val vars = method.localVariables.orEmpty()
    val marked =
        vars
            .filter {
                it.name.startsWith(
                    FUNCTION_MARKER,
                )
            }.map { it.name.removePrefix(FUNCTION_MARKER) }
            .toSet()
    return vars.filter { it.name.startsWith(LAMBDA_MARKER) && lambdaCallee(it) !in marked }
}

/**
 * True for the method of a user-defined inline function itself. Its own marker `$i$f$<name>` runs to the end of
 * the body, while the marker of an inlined copy (even of an overload with the same name) ends before the
 * caller's return. Mangled names (value classes, internal) appear in the marker unchanged.
 */
internal fun isInlineFunctionOriginal(method: MethodNode): Boolean =
    method.localVariables.orEmpty().any { marker ->
        marker.name == FUNCTION_MARKER + method.name &&
            generateSequence<AbstractInsnNode>(marker.end) { it.next }.none { it.opcode >= 0 }
    }

/**
 * kotlinc brackets every inlined function body with a local variable `$i$f$name` and every inlined lambda body
 * with `$i$a$...`. Maps each instruction to the name of the innermost marker around it; instructions outside
 * any marker are absent. Needs debug info: without local variables the map is empty.
 */
internal fun innermostMarkers(method: MethodNode): Map<AbstractInsnNode, String> {
    val regions =
        method.localVariables
            .orEmpty()
            .filter { it.name.startsWith(FUNCTION_MARKER) || it.name.startsWith(LAMBDA_MARKER) }
            .map { marker ->
                val inside =
                    generateSequence<AbstractInsnNode>(
                        marker.start,
                    ) { it.next }.takeWhile { it !== marker.end }
                marker.name to inside.toList()
            }
    val innermost = HashMap<AbstractInsnNode, String>()
    // Outer regions first, so an inner one overwrites the instructions it shares.
    regions.sortedByDescending { it.second.size }.forEach { (name, insns) -> insns.forEach { innermost[it] = name } }
    return innermost
}
