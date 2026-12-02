package com.github.rodrigotimoteo.mutkt.asm

import org.objectweb.asm.Opcodes.ACC_PRIVATE
import org.objectweb.asm.Opcodes.ACC_STATIC
import org.objectweb.asm.Opcodes.ACC_SYNTHETIC
import org.objectweb.asm.Opcodes.INVOKEINTERFACE
import org.objectweb.asm.Opcodes.IRETURN
import org.objectweb.asm.Opcodes.POP
import org.objectweb.asm.Opcodes.RETURN
import org.objectweb.asm.Type
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode

private const val PRIVATE_STATIC = ACC_PRIVATE or ACC_STATIC
private val FUNCTION_N = Regex("""kotlin/jvm/functions/Function\d+""")

// The function value and the parameters of a generated wrapper; a user lambda that captures a function value is `$f`.
private val WRAPPER_LOCALS = Regex("""[$]tmp\d+|p\d+""")

/**
 * True for the static `f$lambda$N` kotlinc writes to convert a function value (a lambda's `FunctionN`, or one the
 * user passes) to a Java SAM interface (`Supplier<String>`, `Stream.map`, `Comparator.comparingInt`): every parameter
 * loaded in order (boxed), `FunctionN.invoke`, then casts, unboxing or a `POP`, and a return. The result may be a
 * primitive, `void` or an object: the wrapper only adapts the erased `Object` signature, and the lambda's own code is
 * another method. A Kotlin `fun interface` gets an adapter class instead, not a wrapper. The wrapper has the call's
 * line, so a user lambda that captures a function value and only calls it
 * (`{ x -> f(x) }`) has the same code; their local variables tell them apart (kotlinc names a wrapper's `$tmp0`,
 * `p0`, ...), so without debug info that lambda is taken for a wrapper. A user lambda taking a function parameter
 * checks it for null first.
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
        method.hasOnlyLocals(WRAPPER_LOCALS) &&
        call > 0 &&
        (code[call] as MethodInsnNode).let { it.owner == function && it.name == "invoke" } &&
        code.subList(0, call).filterNot(::isConversion).map(::loadOf) == parameterLoads(method.desc, firstSlot = 0) &&
        code.last().opcode in IRETURN..RETURN &&
        code.subList(call + 1, code.size - 1).all { it.opcode == POP || isConversion(it) }
}

// A function value converted to a SAM interface is wrapped in a synthetic Caller$sam$Iface$0 whose
// equals, hashCode and getFunctionDelegate are generated, and so is the call it forwards.
internal fun ClassNode.isSamAdapter() =
    access and ACC_SYNTHETIC != 0 && "kotlin/jvm/internal/FunctionAdapter" in interfaces.orEmpty()
