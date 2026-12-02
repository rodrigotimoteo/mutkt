package com.github.rodrigotimoteo.mutkt.asm.filters

import com.github.rodrigotimoteo.mutkt.asm.LogFunctions
import org.objectweb.asm.Opcodes.ANEWARRAY
import org.objectweb.asm.Opcodes.ASTORE
import org.objectweb.asm.Opcodes.ATHROW
import org.objectweb.asm.Opcodes.IASTORE
import org.objectweb.asm.Opcodes.ISTORE
import org.objectweb.asm.Opcodes.MULTIANEWARRAY
import org.objectweb.asm.Opcodes.NEWARRAY
import org.objectweb.asm.Opcodes.POP
import org.objectweb.asm.Opcodes.POP2
import org.objectweb.asm.Opcodes.PUTFIELD
import org.objectweb.asm.Opcodes.PUTSTATIC
import org.objectweb.asm.Opcodes.SASTORE
import org.objectweb.asm.Type
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.InvokeDynamicInsnNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode

private const val INTRINSICS = "kotlin/jvm/internal/Intrinsics"

/**
 * Whether a method is a logging facade (`fun d(msg: String) { if (level == DEBUG) Log.d(TAG, msg) }`): the guarded log
 * call is the whole point of the method, so the gate is its behaviour. That is a void method with nothing outside its
 * guards but log calls and the code that computes the conditions: no store to a field or an array, no throw, no other
 * void call, no call whose result is dropped or stored.
 */
internal class LogFacade(
    private val functions: LogFunctions,
) {
    fun isFacade(
        method: MethodNode,
        guards: Set<AbstractInsnNode>,
    ): Boolean {
        var freshArray = false
        return guards.isNotEmpty() &&
            Type.getReturnType(method.desc) == Type.VOID_TYPE &&
            method.tryCatchBlocks.isNullOrEmpty() &&
            method.instructions.filter { it.opcode >= 0 && it !in guards }.all { insn ->
                when (insn) {
                    is MethodInsnNode -> {
                        freshArray = false
                        isFacadeCall(insn)
                    }
                    is InvokeDynamicInsnNode -> true.also { freshArray = false }
                    else ->
                        when (insn.opcode) {
                            NEWARRAY, ANEWARRAY, MULTIANEWARRAY -> true.also { freshArray = true }
                            // A varargs array (`listOf(a, b)`) is filled before the call that takes it.
                            in IASTORE..SASTORE -> freshArray
                            PUTFIELD, PUTSTATIC, ATHROW -> false
                            else -> true
                        }
                }
            }
    }

    private fun isFacadeCall(call: MethodInsnNode): Boolean =
        when {
            functions.isLog(call.owner, call.name) -> true
            call.owner == INTRINSICS -> true
            Type.getReturnType(call.desc) == Type.VOID_TYPE -> false
            // The result must be used by the condition, not dropped or kept in a variable.
            else -> realAfter(call)?.opcode.let { it != POP && it != POP2 && it !in ISTORE..ASTORE }
        }
}
