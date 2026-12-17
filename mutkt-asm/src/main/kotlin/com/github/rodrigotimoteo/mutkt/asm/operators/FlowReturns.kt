package com.github.rodrigotimoteo.mutkt.asm.operators

import org.objectweb.asm.Opcodes.ACONST_NULL
import org.objectweb.asm.Opcodes.INVOKESTATIC
import org.objectweb.asm.Opcodes.POP
import org.objectweb.asm.Type
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.InsnNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode

private const val FACADE = "kotlinx/coroutines/flow/FlowKt"
private const val FLOW_RETURN = "()Lkotlinx/coroutines/flow/Flow;"

// Exactly Flow: StateFlow, SharedFlow and their writable forms are subtypes an empty Flow does not satisfy. A suspend
// function returns Object, so its Flow never matches; the lambda classes' `invoke(Object)Object` bridge neither.
private const val DECLARED = "Lkotlinx/coroutines/flow/Flow;"

internal fun MethodNode.returnsFlow() = Type.getReturnType(desc).descriptor == DECLARED

// A returned `emptyFlow()` already is the mutant; a returned null (a `Flow?` method) is noise as for null-returns.
internal fun isEquivalentFlow(
    ret: AbstractInsnNode,
    values: ReturnedValues,
) = values.pusher(ret).let { it?.opcode == ACONST_NULL || it is MethodInsnNode && it.isEmptyFlowCall() }

private fun MethodInsnNode.isEmptyFlowCall() =
    opcode == INVOKESTATIC && owner == FACADE && name == "emptyFlow" && desc == FLOW_RETURN

internal fun MethodNode.replaceReturnedFlow(ret: AbstractInsnNode) {
    instructions.insertBefore(ret, InsnNode(POP))
    instructions.insertBefore(ret, MethodInsnNode(INVOKESTATIC, FACADE, "emptyFlow", FLOW_RETURN, false))
}
