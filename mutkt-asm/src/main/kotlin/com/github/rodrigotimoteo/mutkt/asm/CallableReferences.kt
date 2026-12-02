package com.github.rodrigotimoteo.mutkt.asm

import org.objectweb.asm.Opcodes.ACC_PRIVATE
import org.objectweb.asm.Opcodes.ACC_STATIC
import org.objectweb.asm.Opcodes.ACC_SYNTHETIC
import org.objectweb.asm.Opcodes.IRETURN
import org.objectweb.asm.Opcodes.RETURN
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode

private const val PRIVATE_STATIC = ACC_PRIVATE or ACC_STATIC
private val REFERENCE_BASE =
    Regex(
        """kotlin/jvm/internal/(FunctionReference(Impl)?|AdaptedFunctionReference|FunInterfaceConstructorReference""" +
            """|\w*PropertyReference[012](Impl)?)""",
    )

/**
 * True for the synthetic class kotlinc writes for a callable reference (`::f`, `x::f`, `X::p`, `::X`), extending a
 * function reference or a (mutable) property reference of kotlin.jvm.internal: its `invoke`, `get` and `set` only call
 * the referenced member, boxing and casting around it.
 */
internal fun ClassNode.isCallableReference() =
    access and ACC_SYNTHETIC != 0 && superName?.let(REFERENCE_BASE::matches) == true

// The receiver and the parameters of a generated forwarder; a local function names its own.
private val FORWARDER_LOCALS = Regex("""<this>|p\d+""")

/**
 * True for the static `caller$name` kotlinc (2.4) writes for a reference converted to a Java SAM interface through
 * invokedynamic: null checks of its parameters, every parameter loaded in order (boxed or cast), one call of a method
 * named `name`, an optional cast or unboxing, and a return. User lambdas are named `caller$lambda$N`. A local
 * function (`outer$name`) that only passes its parameters to a function of its own name has the same code and a line,
 * but it names its parameters (and the variables it captures, `$v`) where a forwarder's are `<this>` and `p0`, `p1`,
 * ...; without debug info it is taken for a forwarder.
 */
internal fun isReferenceForwarder(method: MethodNode): Boolean {
    val code = withoutNullChecks(method.instructions.filter { it.opcode >= 0 })
    val call = code.indexOfFirst { it is MethodInsnNode && !isConversion(it) }
    return method.access and PRIVATE_STATIC == PRIVATE_STATIC &&
        '$' in method.name &&
        method.hasOnlyLocals(FORWARDER_LOCALS) &&
        call >= 0 &&
        (code[call] as MethodInsnNode).name == method.name.substringAfterLast('$') &&
        code.subList(0, call).filterNot(::isConversion).map(::loadOf) == parameterLoads(method.desc, firstSlot = 0) &&
        code.last().opcode in IRETURN..RETURN &&
        code.subList(call + 1, code.size - 1).all(::isConversion)
}
