package com.github.rodrigotimoteo.mutkt.asm

import org.objectweb.asm.Opcodes.ACC_STATIC
import org.objectweb.asm.Opcodes.GETSTATIC
import org.objectweb.asm.Opcodes.INVOKEVIRTUAL
import org.objectweb.asm.Opcodes.IRETURN
import org.objectweb.asm.Opcodes.RETURN
import org.objectweb.asm.Type
import org.objectweb.asm.tree.FieldInsnNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode

/**
 * True for the static method kotlinc writes in a class for a `@JvmStatic` member of its companion (an object's
 * member is a single static method, not a forwarder): the companion field of this class, every parameter in order,
 * one INVOKEVIRTUAL of the companion's method with the same name and descriptor, return. The line kotlinc may put
 * on the return is the member's own, so lines are not compared; the mutants belong to the companion's method.
 */
internal fun isCompanionForwarder(
    owner: String,
    method: MethodNode,
): Boolean {
    val code = withoutNullChecks(method.instructions.filter { it.opcode >= 0 })
    val field = code.firstOrNull() as? FieldInsnNode
    val call = code.getOrNull(code.size - 2) as? MethodInsnNode
    return method.access and ACC_STATIC != 0 &&
        field != null &&
        call != null &&
        field.opcode == GETSTATIC &&
        field.owner == owner &&
        call.opcode == INVOKEVIRTUAL &&
        call.owner == Type.getType(field.desc).internalName &&
        call.name == method.name &&
        call.desc == method.desc &&
        code.last().opcode in IRETURN..RETURN &&
        code.subList(1, code.size - 2).map(::loadOf) == parameterLoads(method.desc, firstSlot = 0)
}
