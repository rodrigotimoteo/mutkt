package com.github.rodrigotimoteo.mutkt.asm.filters

import com.github.rodrigotimoteo.mutkt.asm.LogFunctions
import org.objectweb.asm.Handle
import org.objectweb.asm.Opcodes.ACC_PRIVATE
import org.objectweb.asm.Opcodes.GOTO
import org.objectweb.asm.Opcodes.POP
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.InvokeDynamicInsnNode
import org.objectweb.asm.tree.JumpInsnNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode

/**
 * Code that only serves logging, which tests rarely check, so mutants of it survive. Three shapes, all around a call
 * of a listed logger ([LogFunctions]), and each only when the code is pure in the sense of [LogPurity] (it builds the
 * message and makes listed calls, with no store to a field or captured state, no other call, no cast):
 *
 * - a private lambda, usually the message of `log.info { ... }`, whose every reference is the last argument of a
 *   listed call: all its instructions;
 * - the lambda passed to an inline function the user listed (known by its name alone, as its marker `$i$a$-name-`
 *   says; the default loggers are not matched this way): all its instructions, nested inline lambdas included;
 * - a forward jump whose guarded block is pure, ends in a listed call and falls through
 *   (`if (x == null) log.warn("...")`): the jump and the block. With `&&` every jump to the end qualifies. Not in a
 *   logging facade method, where the guard is the behaviour (see [LogFacade]).
 *
 * Lambdas compiled to classes (`-Xlambdas=class`) are not seen. [skipped] counts the sites discovery dropped.
 */
internal class LogOnlyFilter(
    private val functions: LogFunctions,
) {
    private val purity = LogPurity(functions)
    private val facade = LogFacade(functions)

    var skipped: Int = 0
        private set

    fun skip(sites: Int) {
        skipped += sites
    }

    fun noise(node: ClassNode): Set<AbstractInsnNode> {
        val lambdas = logLambdas(node)
        return node.methods.flatMapTo(HashSet()) { method ->
            val body = if (method.name + method.desc in lambdas) method.instructions.toList() else emptyList()
            body + guards(method) + inlineArguments(method)
        }
    }

    // A reference that is not a log argument (a call, a variable the lambda is stored in) frees none of its sites.
    private fun logLambdas(node: ClassNode): Set<String> {
        val onlyLogged = HashMap<String, Boolean>()
        node.methods.flatMap { it.instructions }.forEach { insn ->
            when {
                insn is InvokeDynamicInsnNode && insn.bsm.owner == LAMBDA_FACTORY -> {
                    val target = insn.bsmArgs.getOrNull(1) as? Handle
                    if (target?.owner == node.name) {
                        onlyLogged.merge(target.name + target.desc, isLogArgument(insn), Boolean::and)
                    }
                }
                insn is MethodInsnNode && insn.owner == node.name -> onlyLogged[insn.name + insn.desc] = false
            }
        }
        return node.methods
            .filter { it.access and ACC_PRIVATE != 0 && onlyLogged[it.name + it.desc] == true && isMessage(it) }
            .mapTo(HashSet()) { it.name + it.desc }
    }

    // The locals of a lambda are its own; a handler could swallow what the lambda throws.
    private fun isMessage(lambda: MethodNode) =
        lambda.tryCatchBlocks.isNullOrEmpty() &&
            purity.isPure(lambda, lambda.instructions.toList(), null, ownLocals = true)

    private fun isLogArgument(lambda: AbstractInsnNode) =
        (realAfter(lambda) as? MethodInsnNode)?.let { functions.isLog(it.owner, it.name) } == true

    // The locals of an inlined lambda are the caller's, so it may store to none.
    private fun inlineArguments(method: MethodNode): List<AbstractInsnNode> =
        method.localVariables
            .orEmpty()
            .filter { it.name.startsWith(LAMBDA_MARKER) && inlineName(it.name) in functions.names }
            .map { marker ->
                generateSequence<AbstractInsnNode>(marker.start) { it.next }.takeWhile { it !== marker.end }.toList()
            }.filter { purity.isPure(method, it, null, ownLocals = false) }
            .flatten()

    // `$i$a$-warn-Caller$method$1` is the lambda of an inlined `warn`.
    private fun inlineName(marker: String) = marker.removePrefix(LAMBDA_MARKER).removePrefix("-").substringBefore('-')

    private fun guards(method: MethodNode): List<AbstractInsnNode> {
        val guards =
            method.instructions.filterIsInstance<JumpInsnNode>().filter { it.opcode != GOTO }.flatMap { jump ->
                guardedBlock(method, jump)?.let { listOf(jump) + it }.orEmpty()
            }
        return if (facade.isFacade(method, guards.toSet())) emptyList() else guards
    }

    private fun guardedBlock(
        method: MethodNode,
        jump: JumpInsnNode,
    ): List<AbstractInsnNode>? {
        val insns = method.instructions
        val start = insns.indexOf(jump)
        val end = insns.indexOf(jump.label)
        if (end <= start) return null
        val block = (start + 1 until end).map(insns::get)
        val inside = block.toSet()
        val last = block.filter { it.opcode >= 0 }.dropLastWhile { it.opcode == POP }.lastOrNull() as? MethodInsnNode
        // A jump from outside into the block would run it on a path that skips the guard.
        val entered = insns.any { it is JumpInsnNode && it.label in inside && it !in inside }
        val logs = last != null && functions.isLog(last.owner, last.name)
        return block.takeIf { logs && !entered && purity.isPure(method, block, jump.label, ownLocals = false) }
    }
}
