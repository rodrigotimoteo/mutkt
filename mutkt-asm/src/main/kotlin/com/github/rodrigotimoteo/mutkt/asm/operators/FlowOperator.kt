package com.github.rodrigotimoteo.mutkt.asm.operators

import com.github.rodrigotimoteo.mutkt.asm.ClassInfo
import com.github.rodrigotimoteo.mutkt.asm.Operator
import com.github.rodrigotimoteo.mutkt.asm.Site
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import org.objectweb.asm.Opcodes.ARETURN
import org.objectweb.asm.Opcodes.INVOKESTATIC
import org.objectweb.asm.Opcodes.POP
import org.objectweb.asm.Opcodes.POP2
import org.objectweb.asm.Opcodes.SWAP
import org.objectweb.asm.Type
import org.objectweb.asm.tree.InsnList
import org.objectweb.asm.tree.InsnNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode

// Callers name the facade of the multifile class, which holds every flow operator.
private const val OWNER = "kotlinx/coroutines/flow/FlowKt"
private const val FLOW = "Lkotlinx/coroutines/flow/Flow;"
private const val TRANSFORM = "Lkotlin/jvm/functions/Function2;"

// flatMapConcat and flatMapLatest share one descriptor; flatMapMerge takes the concurrency between the flow and the
// lambda. `flatMapMerge { }` with the default concurrency calls the static `flatMapMerge$default` bridge, whose
// descriptor differs again, so it is not a site.
private const val PLAIN = "($FLOW$TRANSFORM)$FLOW"
private const val MERGE = "(${FLOW}I$TRANSFORM)$FLOW"

// flatMapLatest is an inline function: kotlinc copies its body, so the caller has a transformLatest call with a
// generated Function3 and no flatMapLatest call to rewrite. FlowKt also declares flatMapLatest as a plain static
// with the descriptor of flatMapConcat, so it is a valid target for it; flatMapMerge goes to flatMapConcat by
// dropping the concurrency. Going into flatMapMerge would need a concurrency to push, so it is never a target.
private val PARTNERS = mapOf("flatMapConcat" to "flatMapLatest", "flatMapMerge" to "flatMapConcat")
private val SOURCES = mapOf("flatMapConcat" to PLAIN, "flatMapMerge" to MERGE)

// Intermediate operators that return a Flow of the receiver's element type and whose removal changes what is emitted.
// conflate and buffer only change buffering, so removing them is mostly equivalent: they are not sites. Duration
// overloads are mangled (`debounce-HG0u8IE`, `sample-HG0u8IE`) and `debounceDuration` has its own name, so the
// mangled name is matched up to its `-`. Every overload takes the flow first and returns a Flow.
private val REMOVABLE =
    setOf("take", "drop", "distinctUntilChanged", "onEach", "debounce", "debounceDuration", "sample")

/**
 * Swaps the flattening of a kotlinx.coroutines flow call (concat to latest, merge to concat) and removes the
 * intermediate calls `take`, `drop`, `distinctUntilChanged`, `onEach`, `debounce` and `sample`; replaces the value a
 * method declared to return exactly `Flow` returns with `emptyFlow()`.
 */
internal object FlowOperator : Operator {
    override val id = OperatorId("flow")

    override fun sites(
        method: MethodNode,
        cls: ClassInfo,
    ): List<Site> {
        val values by lazy { ReturnedValues(method) }
        return method.instructions.mapNotNull {
            when {
                it is MethodInsnNode && it.isFlattening() ->
                    Site(it, "FlowKt.${it.name} -> ${PARTNERS.getValue(it.name)}")
                it is MethodInsnNode && it.isRemovable() -> Site(it, "FlowKt.${it.name.substringBefore('-')} removed")
                it.opcode == ARETURN && method.returnsFlow() && !isEquivalentFlow(it, values) ->
                    Site(it, "areturn -> emptyFlow()")
                else -> null
            }
        }
    }

    override fun apply(
        method: MethodNode,
        site: Site,
    ) = when (val insn = site.instruction) {
        is MethodInsnNode -> if (insn.isRemovable()) method.drop(insn) else method.swap(insn)
        else -> method.replaceReturnedFlow(insn)
    }

    // The flow stays on the stack as the result; the arguments above it are popped, last one first.
    private fun MethodNode.drop(call: MethodInsnNode) {
        Type.getArgumentTypes(call.desc).drop(1).reversed().forEach {
            instructions.insertBefore(call, InsnNode(if (it.size == 2) POP2 else POP))
        }
        instructions.remove(call)
    }

    // Stack for flatMapMerge: flow, concurrency, lambda; the swap and the pop drop the concurrency under the lambda.
    private fun MethodNode.swap(call: MethodInsnNode) {
        if (call.desc == MERGE) {
            instructions.insertBefore(call, InsnList().apply { listOf(SWAP, POP).forEach { add(InsnNode(it)) } })
        }
        call.name = PARTNERS.getValue(call.name)
        call.desc = PLAIN
    }
}

private fun MethodInsnNode.isFlattening() = opcode == INVOKESTATIC && owner == OWNER && SOURCES[name] == desc

private fun MethodInsnNode.isRemovable() =
    opcode == INVOKESTATIC &&
        owner == OWNER &&
        name.substringBefore('-') in REMOVABLE &&
        desc.startsWith("($FLOW") &&
        desc.endsWith(")$FLOW")
