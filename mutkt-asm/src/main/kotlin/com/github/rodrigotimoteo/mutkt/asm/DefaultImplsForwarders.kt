package com.github.rodrigotimoteo.mutkt.asm

import org.objectweb.asm.Opcodes.ACC_STATIC
import org.objectweb.asm.Opcodes.ALOAD
import org.objectweb.asm.Opcodes.INVOKESTATIC
import org.objectweb.asm.Opcodes.IRETURN
import org.objectweb.asm.Opcodes.RETURN
import org.objectweb.asm.Type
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

private fun MethodInsnNode.isBridgeTo(method: MethodNode) = name == "access\$${method.name}\$jd" && desc == method.desc

// The receiver is the first parameter, of the inheriting interface here and of the declaring one in the call. Only the
// arity is compared: a generic default inherited with a concrete type argument (Gen<Int>) is erased in the call and
// boxed to it (the loads are compared after dropping the conversions).
private fun MethodInsnNode.isInheritedFrom(method: MethodNode) =
    owner.endsWith(DEFAULT_IMPLS) &&
        name == method.name &&
        Type.getArgumentTypes(desc).size == Type.getArgumentTypes(method.desc).size

// A line-less static DefaultImpls method that only calls I.access$name$jd (-Xjvm-default=all-compatibility) or the
// same method of another interface's DefaultImpls (-Xjvm-default=disable, the default before Kotlin 2.2): kotlinc's
// copy of a default method it inherits. Its body is in the interface that declares it, where it is mutated. A report
// could only point such a copy at line 1; a default method the interface declares keeps its line.
internal fun isDefaultImplsBridge(
    owner: String,
    method: MethodNode,
): Boolean {
    val code = withoutNullChecks(method.instructions.filter { it.opcode >= 0 })
    val at = code.indexOfLast { it is MethodInsnNode && !isConversion(it) }
    val call = code.getOrNull(at) as? MethodInsnNode
    return owner.endsWith(DEFAULT_IMPLS) &&
        method.access and ACC_STATIC != 0 &&
        !method.hasLines() &&
        call != null &&
        call.opcode == INVOKESTATIC &&
        (call.isBridgeTo(method) || call.isInheritedFrom(method)) &&
        code.last().opcode in IRETURN..RETURN &&
        code.subList(at + 1, code.size - 1).all(::isConversion) &&
        code.subList(0, at).filterNot(::isConversion).map(::loadOf) == parameterLoads(method.desc, firstSlot = 0)
}
