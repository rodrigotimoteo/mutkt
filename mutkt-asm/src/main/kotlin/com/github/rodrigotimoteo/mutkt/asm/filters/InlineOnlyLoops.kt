package com.github.rodrigotimoteo.mutkt.asm.filters

import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.FrameNode
import org.objectweb.asm.tree.JumpInsnNode
import org.objectweb.asm.tree.LabelNode
import org.objectweb.asm.tree.LocalVariableNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode

// Standard library functions that are @InlineOnly, take a lambda and loop over their receiver or a range.
private val LOOPING_INLINE_ONLY = Regex("find|findLast|repeat|firstNotNullOf(OrNull)?|sumOf.*|(max|min)Of.*")

/**
 * kotlinc copies an @InlineOnly function body into the caller without its own `$i$f$` marker and drops the
 * markers of the inline functions nested in it, so `find { }` (a `firstOrNull`) leaves a bare iterator loop
 * around the lambda's `$i$a$` marker. For the lambdas of the functions in [LOOPING_INLINE_ONLY] without a
 * marker of their own, the body is the innermost loop around the lambda (its last copy, for a function that
 * repeats the call before the loop) minus the lambda, plus the `iterator()` call that starts it.
 */
internal fun inlineOnlyLoopBodies(method: MethodNode): Set<AbstractInsnNode> {
    val vars = method.localVariables.orEmpty()
    val marked = vars.filter { it.name.startsWith(FUNCTION_MARKER) }.map { it.name.removePrefix(FUNCTION_MARKER) }
    return vars
        .filter { it.name.startsWith(LAMBDA_MARKER) }
        .groupBy { it.name }
        .values
        .filter { callee(it.first()).let { name -> LOOPING_INLINE_ONLY.matches(name) && name !in marked } }
        .flatMapTo(HashSet()) { loopBody(method, it) }
}

// A lambda marker reads `$i$a$-<callee>-<enclosing class>$<function>$<n>`.
private fun callee(lambda: LocalVariableNode) =
    lambda.name
        .removePrefix(LAMBDA_MARKER)
        .removePrefix("-")
        .substringBefore('-')

private fun loopBody(
    method: MethodNode,
    copies: List<LocalVariableNode>,
): List<AbstractInsnNode> {
    val insns = method.instructions
    val spans = copies.map { insns.indexOf(it.start) until insns.indexOf(it.end) }
    val inLambda = spans.maxBy { it.first }
    val (top, back) =
        insns
            .filterIsInstance<JumpInsnNode>()
            .map { insns.indexOf(it.label) to insns.indexOf(it) }
            .filter { (top, back) -> top <= inLambda.first && back >= inLambda.last }
            .minByOrNull { (top, back) -> back - top }
            ?: return emptyList()
    val loop = (top..back).filter { index -> spans.none { index in it } }.map(insns::get)
    return loop + preamble(insns.get(top))
}

// The iterator of a copied for loop: `ALOAD x; [CHECKCAST Iterable;] iterator(); ASTORE y` right before the loop, with
// no line number of its own (the cast is there when the function is called on a List). Anything else before the loop is
// the caller's.
private fun preamble(top: AbstractInsnNode): List<AbstractInsnNode> {
    val before = generateSequence(top.previous) { it.previous }.filter { it !is LabelNode && it !is FrameNode }
    val (store, call, first) =
        before.take(PREAMBLE_SIZE).toList().takeIf { it.size == PREAMBLE_SIZE }
            ?: return emptyList()
    val cast = first.takeIf { it.opcode == Opcodes.CHECKCAST }
    val load = if (cast == null) first else before.elementAtOrNull(PREAMBLE_SIZE)
    val isShape = load?.opcode == Opcodes.ALOAD && isIteratorCall(call) && store.opcode == Opcodes.ASTORE
    return if (isShape) listOfNotNull(load, cast, call, store) else emptyList()
}

private const val PREAMBLE_SIZE = 3

private fun isIteratorCall(insn: AbstractInsnNode) =
    insn is MethodInsnNode && insn.name == "iterator" && insn.desc == "()Ljava/util/Iterator;"
