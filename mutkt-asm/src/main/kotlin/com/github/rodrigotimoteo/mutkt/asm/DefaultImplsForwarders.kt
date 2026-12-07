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

// A static DefaultImpls method that only calls I.access$name$jd: kotlinc's copy of a default method. Its body is in the
// interface, where it is mutated. An inherited forwarder has no line, so a report could only point at line 1; one the
// interface declares keeps its line.
internal fun isDefaultImplsBridge(
    owner: String,
    method: MethodNode,
): Boolean {
    val code = method.instructions.filter { it.opcode >= 0 }
    val call = code.getOrNull(code.size - 2) as? MethodInsnNode
    return owner.endsWith(DEFAULT_IMPLS) &&
        method.access and ACC_STATIC != 0 &&
        !method.hasLines() &&
        call != null &&
        call.opcode == INVOKESTATIC &&
        call.name == "access\$${method.name}\$jd" &&
        call.desc == method.desc &&
        code.last().opcode in IRETURN..RETURN &&
        code.dropLast(2).map(::loadOf) == parameterLoads(method.desc, firstSlot = 0)
}
