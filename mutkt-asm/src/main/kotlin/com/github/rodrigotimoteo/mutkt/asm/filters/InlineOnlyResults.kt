package com.github.rodrigotimoteo.mutkt.asm.filters

import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.JumpInsnNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode
import org.objectweb.asm.tree.VarInsnNode

private val HIDDEN_CALLS =
    setOf(
        "kotlin/Result.constructor-impl",
        "kotlin/ResultKt.createFailure",
        "kotlin/ResultKt.throwOnFailure",
    )

/** The branch of `Result.getOrNull` and `getOrElse` on a receiver they spill: `isFailure` or `exceptionOrNull`. */
internal fun resultTests(method: MethodNode): List<AbstractInsnNode> =
    method.instructions.filterIsInstance<MethodInsnNode>().filter { it.owner == "kotlin/Result" }.flatMap { call ->
        val rest =
            when {
                call.name == "isFailure-impl" && (isSpilled(call, method) || holdsDefault(call, method)) ->
                    failureBranch(call)
                call.name == "exceptionOrNull-impl" && isSpilled(call, method) ->
                    following(call, Opcodes.DUP, Opcodes.IFNONNULL, Opcodes.POP, Opcodes.ALOAD, Opcodes.GOTO)
                else -> null
            }
        rest?.let { listOf(call) + it }.orEmpty()
    }

// `if (failure) null-or-default else receiver`: the else arm reads the receiver's unnamed local again, which no
// `if (runCatching { }.isFailure)` of the user's can do.
private fun failureBranch(call: AbstractInsnNode): List<AbstractInsnNode>? {
    val receiver = (realBefore(call) as? VarInsnNode)?.`var`
    val branch =
        following(call, Opcodes.IFEQ, Opcodes.ACONST_NULL, Opcodes.GOTO)
            ?: following(call, Opcodes.IFEQ, Opcodes.ALOAD, Opcodes.GOTO)
    return branch?.takeIf { (realAfter(it.last()) as? VarInsnNode)?.`var` == receiver } ?: emptyBranch(call)
}

// A discarded `getOrNull()` leaves a jump over nothing, which no negation can change.
private fun emptyBranch(call: AbstractInsnNode): List<AbstractInsnNode>? =
    following(call, Opcodes.IFEQ)?.takeIf { (jump) -> realAfter((jump as JumpInsnNode).label) === realAfter(jump) }

// `getOrDefault` stores its default first: `ASTORE d; ALOAD r; isFailure-impl; IFEQ; ALOAD d; GOTO`.
private fun holdsDefault(
    call: AbstractInsnNode,
    method: MethodNode,
): Boolean {
    val load = realBefore(call) as? VarInsnNode
    val store = load?.let { realBefore(it) } as? VarInsnNode
    val arm = following(call, Opcodes.IFEQ, Opcodes.ALOAD, Opcodes.GOTO)?.get(1) as? VarInsnNode
    return store?.opcode == Opcodes.ASTORE &&
        arm != null &&
        arm.`var` == store.`var` &&
        isInlineTemp(store, load, method)
}

/** The calls only an inlined `Result` function makes, which no source names. */
internal fun hiddenCalls(method: MethodNode): List<AbstractInsnNode> =
    method.instructions.filterIsInstance<MethodInsnNode>().filter { "${it.owner}.${it.name}" in HIDDEN_CALLS }
