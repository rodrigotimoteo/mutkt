package com.github.rodrigotimoteo.mutkt.asm

import org.objectweb.asm.Opcodes.ACC_STATIC
import org.objectweb.asm.Opcodes.ALOAD
import org.objectweb.asm.Opcodes.CHECKCAST
import org.objectweb.asm.Opcodes.GETFIELD
import org.objectweb.asm.Opcodes.ILOAD
import org.objectweb.asm.Opcodes.INVOKEINTERFACE
import org.objectweb.asm.Opcodes.INVOKESTATIC
import org.objectweb.asm.Opcodes.INVOKEVIRTUAL
import org.objectweb.asm.Opcodes.IRETURN
import org.objectweb.asm.Opcodes.RETURN
import org.objectweb.asm.Type
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.FieldInsnNode
import org.objectweb.asm.tree.LdcInsnNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode
import org.objectweb.asm.tree.VarInsnNode

private const val NULL_CHECK_LENGTH = 3

/**
 * True for the shape kotlinc gives a member of an interface implemented `by` a delegate: parameter null checks,
 * the delegate field of this class (`$$delegate_N`, or the property field when the delegate is a constructor
 * property), every parameter in order (boxed for a generic interface), one INVOKEINTERFACE, an optional cast or
 * unboxing, return. A delegate declared as a class (an object or companion) is called with INVOKEVIRTUAL on the
 * field's type, with the forwarder's name and descriptor. An interface callee's name is not compared: `getSize`
 * forwards to `List.size`, `removeAt` to `remove`.
 */
internal fun isDelegationForwarder(
    owner: String,
    method: MethodNode,
): Boolean {
    val code = withoutNullChecks(method.instructions.filter { it.opcode >= 0 })
    val call = code.indexOfFirst { it.opcode == INVOKEINTERFACE || it.isVirtualCallOnDelegate(code, method) }
    return method.access and ACC_STATIC == 0 &&
        call >= 2 &&
        code[0].loads(ALOAD, 0) &&
        code[1].readsFieldOf(owner) &&
        code.subList(2, call).filterNot(::isConversion).map(::loadOf) == parameterLoads(method.desc, firstSlot = 1) &&
        code.last().opcode in IRETURN..RETURN &&
        code.subList(call + 1, code.size - 1).all(::isConversion)
}

internal tailrec fun withoutNullChecks(code: List<AbstractInsnNode>): List<AbstractInsnNode> =
    if (code.size > NULL_CHECK_LENGTH && isNullCheck(code[0], code[1], code[2])) {
        withoutNullChecks(code.drop(NULL_CHECK_LENGTH))
    } else {
        code
    }

private fun isNullCheck(
    load: AbstractInsnNode,
    name: AbstractInsnNode,
    check: AbstractInsnNode,
) = load.opcode == ALOAD &&
    name is LdcInsnNode &&
    check is MethodInsnNode &&
    check.owner == "kotlin/jvm/internal/Intrinsics" &&
    check.name == "checkNotNullParameter"

private fun AbstractInsnNode.loads(
    opcode: Int,
    slot: Int,
) = this is VarInsnNode && this.opcode == opcode && `var` == slot

private fun AbstractInsnNode.isVirtualCallOnDelegate(
    code: List<AbstractInsnNode>,
    method: MethodNode,
) = this is MethodInsnNode &&
    opcode == INVOKEVIRTUAL &&
    (code.getOrNull(1) as? FieldInsnNode)?.let { Type.getType(it.desc).internalName == owner } == true &&
    name == method.name &&
    desc == method.desc

private fun AbstractInsnNode.readsFieldOf(owner: String) =
    this is FieldInsnNode && opcode == GETFIELD && this.owner == owner

// A cast, or boxing and unboxing (Integer.valueOf, Number.intValue) around a generic interface's Object slots.
internal fun isConversion(insn: AbstractInsnNode) =
    insn.opcode == CHECKCAST || insn is MethodInsnNode && insn.isBoxing()

// Not String.valueOf or another java.lang method of the same name: those are code a user wrote.
private val BOXES = setOf("Boolean", "Byte", "Character", "Short", "Integer", "Long", "Float", "Double", "Number")

private fun MethodInsnNode.isBoxing() =
    owner.removePrefix("java/lang/") in BOXES &&
        (opcode == INVOKESTATIC && name == "valueOf" || opcode == INVOKEVIRTUAL && name.endsWith("Value"))

internal fun loadOf(insn: AbstractInsnNode) = (insn as? VarInsnNode)?.let { it.opcode to it.`var` }

// The load of each parameter, from firstSlot (1 after this); long and double take two slots.
internal fun parameterLoads(
    desc: String,
    firstSlot: Int,
): List<Pair<Int, Int>> {
    val types = Type.getArgumentTypes(desc)
    val slots = types.runningFold(firstSlot) { slot, type -> slot + type.size }
    return types.mapIndexed { i, type -> type.getOpcode(ILOAD) to slots[i] }
}
