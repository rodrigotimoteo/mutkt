package com.github.rodrigotimoteo.mutkt.asm.operators

import com.github.rodrigotimoteo.mutkt.asm.ClassInfo
import com.github.rodrigotimoteo.mutkt.asm.Operator
import com.github.rodrigotimoteo.mutkt.asm.Site
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import org.objectweb.asm.Opcodes.INVOKESTATIC
import org.objectweb.asm.Opcodes.POP
import org.objectweb.asm.Opcodes.SWAP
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

/** Swaps the flattening of a kotlinx.coroutines flow call: concat to latest, merge to concat. */
internal object FlowOperator : Operator {
    override val id = OperatorId("flow")

    override fun sites(
        method: MethodNode,
        cls: ClassInfo,
    ): List<Site> =
        method.instructions
            .filterIsInstance<MethodInsnNode>()
            .filter { it.isFlattening() }
            .map { Site(it, "FlowKt.${it.name} -> ${PARTNERS.getValue(it.name)}") }

    // Stack for flatMapMerge: flow, concurrency, lambda; the swap and the pop drop the concurrency under the lambda.
    override fun apply(
        method: MethodNode,
        site: Site,
    ) = (site.instruction as MethodInsnNode).let { call ->
        if (call.desc == MERGE) {
            method.instructions.insertBefore(call, InsnList().apply { listOf(SWAP, POP).forEach { add(InsnNode(it)) } })
        }
        call.name = PARTNERS.getValue(call.name)
        call.desc = PLAIN
    }
}

private fun MethodInsnNode.isFlattening() = opcode == INVOKESTATIC && owner == OWNER && SOURCES[name] == desc
