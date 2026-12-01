package com.github.rodrigotimoteo.mutkt.asm

import org.objectweb.asm.Opcodes.ACC_STATIC
import org.objectweb.asm.Opcodes.ACONST_NULL
import org.objectweb.asm.Opcodes.ALOAD
import org.objectweb.asm.Opcodes.INVOKESTATIC
import org.objectweb.asm.Opcodes.IRETURN
import org.objectweb.asm.Opcodes.RETURN
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode

/**
 * True for an overload that `@JvmOverloads` generates, the shape kotlinc gives it: the receiver (an instance method)
 * and every parameter loaded in order (after the null checks of its non-null reference parameters), among
 * constants for the omitted ones and the mask, one INVOKESTATIC of the `name$default` bridge of its own class, a
 * return. kotlinc gives it no line number, so its mutants would be reported
 * at line 1 and repeat the ones of the full method. A value class parameter mangles the names with a hash that
 * differs between the overload and the bridge, so only the part before the `-` is compared.
 */
internal fun isDefaultForwarder(
    owner: String,
    method: MethodNode,
): Boolean {
    val code = withoutNullChecks(method.instructions.filter { it.opcode >= 0 })
    val call = code.getOrNull(code.size - 2) as? MethodInsnNode
    val static = method.access and ACC_STATIC != 0
    val receiver = if (static) emptyList() else listOf(ALOAD to 0)
    return call != null &&
        call.opcode == INVOKESTATIC &&
        call.owner == owner &&
        call.name.endsWith("\$default") &&
        call.name.removeSuffix("\$default").substringBefore('-') == method.name.substringBefore('-') &&
        code.last().opcode in IRETURN..RETURN &&
        code.dropLast(2).all { it.opcode in ACONST_NULL..ALOAD } &&
        code.dropLast(2).mapNotNull(::loadOf) == receiver + parameterLoads(method.desc, if (static) 0 else 1)
}
