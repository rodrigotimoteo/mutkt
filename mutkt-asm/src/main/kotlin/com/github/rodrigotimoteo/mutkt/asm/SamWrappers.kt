package com.github.rodrigotimoteo.mutkt.asm

import org.objectweb.asm.Opcodes.ACC_PRIVATE
import org.objectweb.asm.Opcodes.ACC_STATIC
import org.objectweb.asm.Opcodes.INVOKEINTERFACE
import org.objectweb.asm.Opcodes.IRETURN
import org.objectweb.asm.Opcodes.POP
import org.objectweb.asm.Opcodes.RETURN
import org.objectweb.asm.Type
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode

private const val PRIVATE_STATIC = ACC_PRIVATE or ACC_STATIC
private val FUNCTION_N = Regex("""kotlin/jvm/functions/Function\d+""")

/**
 * True for the static `f$lambda$N` kotlinc writes to convert a function value (a lambda's `FunctionN`, or one the
 * user passes) to a Java SAM interface whose method a `FunctionN` cannot implement directly (primitive parameters or
 * result, `void`): every parameter loaded in order (boxed), `FunctionN.invoke`, then a cast and unboxing or a `POP`,
 * and a return. A user lambda taking a function parameter checks it for null first, so it never has this shape.
 */
internal fun isSamWrapper(method: MethodNode): Boolean {
    val first = Type.getArgumentTypes(method.desc).firstOrNull()
    val function = first?.takeIf { it.sort == Type.OBJECT }?.internalName
    val code = method.instructions.filter { it.opcode >= 0 }
    val call = code.indexOfFirst { it.opcode == INVOKEINTERFACE }
    return method.access and PRIVATE_STATIC == PRIVATE_STATIC &&
        "\$lambda\$" in method.name &&
        function != null &&
        FUNCTION_N.matches(function) &&
        call > 0 &&
        (code[call] as MethodInsnNode).let { it.owner == function && it.name == "invoke" } &&
        code.subList(0, call).filterNot(::isConversion).map(::loadOf) == parameterLoads(method.desc, firstSlot = 0) &&
        code.last().opcode in IRETURN..RETURN &&
        code.subList(call + 1, code.size - 1).all { it.opcode == POP || isConversion(it) }
}
