package com.github.rodrigotimoteo.mutkt.asm.filters

import com.github.rodrigotimoteo.mutkt.asm.SiteFilter
import org.objectweb.asm.Opcodes.ACC_STATIC
import org.objectweb.asm.Opcodes.ALOAD
import org.objectweb.asm.Opcodes.BIPUSH
import org.objectweb.asm.Opcodes.DUP
import org.objectweb.asm.Opcodes.GETSTATIC
import org.objectweb.asm.Opcodes.GOTO
import org.objectweb.asm.Opcodes.IAND
import org.objectweb.asm.Opcodes.ICONST_5
import org.objectweb.asm.Opcodes.ICONST_M1
import org.objectweb.asm.Opcodes.IFEQ
import org.objectweb.asm.Opcodes.IFLE
import org.objectweb.asm.Opcodes.IFNE
import org.objectweb.asm.Opcodes.IF_ICMPEQ
import org.objectweb.asm.Opcodes.IF_ICMPLE
import org.objectweb.asm.Opcodes.ILOAD
import org.objectweb.asm.Opcodes.INVOKEDYNAMIC
import org.objectweb.asm.Opcodes.IOR
import org.objectweb.asm.Opcodes.ISHL
import org.objectweb.asm.Opcodes.ISHR
import org.objectweb.asm.Opcodes.ISTORE
import org.objectweb.asm.Opcodes.IUSHR
import org.objectweb.asm.Opcodes.IXOR
import org.objectweb.asm.Opcodes.LDC
import org.objectweb.asm.Opcodes.NEW
import org.objectweb.asm.Opcodes.SIPUSH
import org.objectweb.asm.Type
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.FieldInsnNode
import org.objectweb.asm.tree.JumpInsnNode
import org.objectweb.asm.tree.LabelNode
import org.objectweb.asm.tree.LdcInsnNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode
import org.objectweb.asm.tree.VarInsnNode

private const val RUNTIME = "androidx/compose/runtime/"
private const val COMPOSER = "L${RUNTIME}Composer;"
private val BIT_OPS = setOf(IAND, IOR, IXOR, ISHL, ISHR, IUSHR)

// Plugin calls whose int arguments are all generated: group and lambda keys, trace numbers.
private val PLUGIN_ARGUMENT_CALLS = listOf("start", "trace", "composableLambda", "rememberComposableLambda")

// Runtime classes only plugin output calls; a user's `remember` or `LocalX.current` reaches them through inlining.
private val PLUGIN_OWNERS =
    listOf(
        "Composer",
        "Composer\$Companion",
        "ComposerKt",
        "ScopeUpdateScope",
        "RecomposeScopeImplKt",
        "internal/ComposableLambdaKt",
    ).map { RUNTIME + it }.toSet()

/**
 * In a method that takes a `Composer` (a `@Composable` function or lambda), the code the Compose compiler plugin
 * inserts: calls on the runtime API it targets (groups, `changed`, `getSkipping`, tracing, `updateScope`) and the
 * trace and source information strings and the group keys passed to them, the jumps
 * that test their results, the jumps that test `$changed`/`$default`/`$dirty` bits with the constants they
 * compare, the `$changed`/`$default` constants a call passes to a composable, and the `remember` cache
 * around the user's calculation. The restart lambda generated for each restartable function is noise as a whole.
 * Bit operations are no operator's sites. No debug info needed.
 */
internal object ComposeFilter : SiteFilter {
    override val rule = "Compose plumbing"

    override fun noise(
        className: String,
        method: MethodNode,
    ): Set<AbstractInsnNode> =
        when {
            composerIndex(method) < 0 -> emptySet()
            isRestartLambda(method) -> method.instructions.toSet()
            else -> pluginCode(method)
        }

    private fun pluginCode(method: MethodNode): Set<AbstractInsnNode> {
        val slots = bitSlots(method)
        val jumps =
            method.instructions
                .filterIsInstance<JumpInsnNode>()
                .filter {
                    it.opcode != GOTO &&
                        (testsPluginCall(it) || bitTerms(it, slots).isNotEmpty() || testsInvalid(it))
                }
        // Trace and source information strings are the last argument of the plugin call they feed.
        val strings =
            method.instructions.filter {
                it is LdcInsnNode &&
                    it.cst is String &&
                    isPluginCall(
                        realAfter(it),
                    )
            }
        val constants = method.instructions.filterIsInstance<MethodInsnNode>().flatMap(::passedConstants)
        val compared = jumps.flatMap { bitTerms(it, slots) }.filter(::isIntConstant)
        return (method.instructions.filter(::isPluginCall) + jumps + strings + constants + compared).toSet()
    }

    // `Greeting$lambda$1(name, count, $changed, $composer, $force)` re-invokes Greeting with updateChangedFlags.
    private fun isRestartLambda(method: MethodNode) =
        method.access and ACC_STATIC != 0 &&
            method.desc.endsWith("${COMPOSER}I)Lkotlin/Unit;") &&
            method.instructions.any { isPluginCall(it) && (it as MethodInsnNode).name == "updateChangedFlags" }

    private fun isPluginCall(insn: AbstractInsnNode?) = insn is MethodInsnNode && insn.owner in PLUGIN_OWNERS

    // `changed(x)`, `getSkipping()`, `isTraceInProgress()`, `=== Composer.Empty`, DUP; IFNULL of `endRestartGroup()`.
    private fun testsPluginCall(jump: JumpInsnNode): Boolean {
        val top = realBefore(jump)
        return isPluginCall(if (top?.opcode == DUP) realBefore(top) else top)
    }

    // The int parameters after the Composer (`$changed`, `$default`, `$changed1`...), their copies (`$dirty`) and the
    // locals masked from them: an inlined lambda's `$changed = 14 & $dirty`.
    private fun bitSlots(method: MethodNode): Set<Int> {
        val types = Type.getArgumentTypes(method.desc)
        val first = if (method.access and ACC_STATIC != 0) 0 else 1
        val slots = types.runningFold(first) { slot, type -> slot + type.size }
        val params = slots.subList(composerIndex(method) + 1, types.size).toSet()
        return method.instructions
            .filterIsInstance<VarInsnNode>()
            .filter { it.opcode == ISTORE }
            .fold(params) { known, store ->
                if (operands(realBefore(store), 1, known).any { it is VarInsnNode }) known + store.`var` else known
            }
    }

    // `ILOAD $dirty; BIPUSH 19; IAND; BIPUSH 18; IF_ICMPNE`: operands made of bit slots, int constants and bit ops.
    private fun bitTerms(
        jump: JumpInsnNode,
        slots: Set<Int>,
    ) = when (jump.opcode) {
        in IFEQ..IFLE -> operands(realBefore(jump), 1, slots)
        in IF_ICMPEQ..IF_ICMPLE -> operands(realBefore(jump), 2, slots)
        else -> emptyList()
    }

    // The instructions that push exactly `need` values ending at `last`, if all are bit terms and one loads a slot.
    private fun operands(
        last: AbstractInsnNode?,
        need: Int,
        slots: Set<Int>,
    ): List<AbstractInsnNode> {
        var open = need
        val found =
            generateSequence(last, ::realBefore)
                .takeWhile { open > 0 && isBitTerm(it, slots) }
                .onEach { open += if (it.opcode in BIT_OPS) 1 else -1 }
                .toList()
        return if (open == 0 && found.any { it is VarInsnNode }) found else emptyList()
    }

    // The ints of the plugin's argument calls (the pushes right before them), and the `$changed` and
    // `$default` ints after the Composer in a call to a composable (one instruction each).
    private fun passedConstants(call: MethodInsnNode): List<AbstractInsnNode> {
        val types = Type.getArgumentTypes(call.desc)
        val composer = types.indexOfFirst { it.descriptor == COMPOSER }
        val before = generateSequence(realBefore(call), ::realBefore)
        return when {
            isPluginCall(call) && PLUGIN_ARGUMENT_CALLS.any(call.name::startsWith) ->
                generateSequence(call.previous) { it.previous }
                    .takeWhile(::isArgumentPush)
                    .filter(::isIntConstant)
                    .toList()
            composer >= 0 -> before.take(types.size - 1 - composer).filter(::isIntConstant).toList()
            else -> emptyList()
        }
    }

    /**
     * `remember(keys) { calc }` becomes `if (invalid || (value = rememberedValue()) === Composer.Empty)`, where
     * `invalid` ORs the `changed` results of the keys into a local (constant false without keys). This is the jump on
     * `invalid`: it falls through to the `Composer.Empty` comparison, which [testsPluginCall] already covers.
     * With debug info the inlined-body filter drops part of this cache too; the shape match also works without.
     */
    private fun testsInvalid(jump: JumpInsnNode): Boolean {
        val load = realAfter(jump)
        val empty = load?.let(::realAfter)
        return (jump.opcode == IFEQ || jump.opcode == IFNE) &&
            load?.opcode == ALOAD &&
            empty is FieldInsnNode &&
            empty.opcode == GETSTATIC &&
            empty.owner == RUNTIME + "Composer" &&
            empty.name == "Companion"
    }
}

private fun composerIndex(method: MethodNode) =
    Type.getArgumentTypes(method.desc).indexOfFirst {
        it.descriptor ==
            COMPOSER
    }

// Instructions that push a call's arguments: constants, loads, a lambda's invokedynamic. Anything else ends them.
private fun isArgumentPush(insn: AbstractInsnNode) =
    insn.opcode in ICONST_M1..LDC ||
        insn.opcode in ILOAD..ALOAD ||
        insn.opcode in setOf(INVOKEDYNAMIC, GETSTATIC, DUP, NEW) ||
        (insn.opcode < 0 && insn !is LabelNode)

private fun VarInsnNode.isLoadOf(slots: Set<Int>) = opcode == ILOAD && `var` in slots

private fun isBitTerm(
    insn: AbstractInsnNode,
    slots: Set<Int>,
) = (insn is VarInsnNode && insn.isLoadOf(slots)) || isIntConstant(insn) || insn.opcode in BIT_OPS

private fun isIntConstant(insn: AbstractInsnNode) =
    insn.opcode in ICONST_M1..ICONST_5 ||
        insn.opcode == BIPUSH ||
        insn.opcode == SIPUSH ||
        (insn is LdcInsnNode && insn.cst is Int)
