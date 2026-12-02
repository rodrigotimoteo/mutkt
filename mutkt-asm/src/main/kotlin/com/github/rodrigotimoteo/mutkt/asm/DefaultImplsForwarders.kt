package com.github.rodrigotimoteo.mutkt.asm

import org.objectweb.asm.Opcodes.ACC_STATIC
import org.objectweb.asm.Opcodes.ALOAD
import org.objectweb.asm.Opcodes.INVOKESTATIC
import org.objectweb.asm.Opcodes.IRETURN
import org.objectweb.asm.Opcodes.RETURN
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode

private const val DEFAULT_IMPLS = "\$DefaultImpls"

/**
 * True for the forwarder kotlinc writes into a named class or an object expression that implements an interface
 * with default methods compiled without `-Xjvm-default`: the receiver and every parameter loaded in order, one
 * INVOKESTATIC of the same-named method of `<Iface>$DefaultImpls`, a return. Unlike the other generated members it
 * carries the line of the class or object, so it is recognised by shape alone. kotlinc 2.4 also marks it
 * ACC_BRIDGE, which `isMutable` already skips; the shape is what covers a compiler that does not.
 */
internal fun isDefaultImplsForwarder(method: MethodNode): Boolean {
    val code = withoutNullChecks(method.instructions.filter { it.opcode >= 0 })
    val call = code.getOrNull(code.size - 2) as? MethodInsnNode
    return method.access and ACC_STATIC == 0 &&
        call != null &&
        call.opcode == INVOKESTATIC &&
        call.owner.endsWith(DEFAULT_IMPLS) &&
        call.name == method.name &&
        call.desc == "(L${call.owner.removeSuffix(DEFAULT_IMPLS)};" + method.desc.removePrefix("(") &&
        code.last().opcode in IRETURN..RETURN &&
        code.dropLast(2).map(::loadOf) == listOf(ALOAD to 0) + parameterLoads(method.desc, firstSlot = 1)
}
