package com.github.rodrigotimoteo.mutkt.asm

import org.objectweb.asm.Opcodes.INVOKESTATIC
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode

/**
 * True for an overload that `@JvmOverloads` generates: it passes the omitted arguments' mask to the `name$default`
 * bridge of its own class. kotlinc gives it no line number, so its mutants would be reported at line 1 and repeat
 * the ones of the full method.
 */
internal fun isDefaultForwarder(
    owner: String,
    method: MethodNode,
) = method.instructions.any {
    it is MethodInsnNode && it.opcode == INVOKESTATIC && it.owner == owner && it.name == method.name + "\$default"
}
