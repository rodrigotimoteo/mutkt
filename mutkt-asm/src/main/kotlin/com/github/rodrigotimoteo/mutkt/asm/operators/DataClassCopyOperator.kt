package com.github.rodrigotimoteo.mutkt.asm.operators

import com.github.rodrigotimoteo.mutkt.asm.ClassInfo
import com.github.rodrigotimoteo.mutkt.asm.Operator
import com.github.rodrigotimoteo.mutkt.asm.Site
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import org.objectweb.asm.Opcodes.INVOKESTATIC
import org.objectweb.asm.Opcodes.POP
import org.objectweb.asm.Opcodes.POP2
import org.objectweb.asm.Type
import org.objectweb.asm.tree.InsnList
import org.objectweb.asm.tree.InsnNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode

/**
 * Replaces a call to a data class `copy` (`copy(...)` or the default-argument bridge `copy$default(...)`) by its
 * receiver: the arguments are evaluated and popped, so only the state update is omitted.
 *
 * The data class is the callee's, in another class the operator never sees, so a copy call is recognised by
 * shape only (see [isCopyCall]); a non-data class with a same-shaped `copy` method is a site too.
 */
internal object DataClassCopyOperator : Operator {
    override val id = OperatorId("data-class-copy")

    override fun sites(
        method: MethodNode,
        cls: ClassInfo,
    ): List<Site> =
        method.instructions
            .filterIsInstance<MethodInsnNode>()
            .filter { it.isCopyCall() }
            .map { Site(it, it.describe("replace copy with its receiver:")) }

    // The receiver stays on the stack as the result: below the arguments of copy, or the bridge's first argument.
    // Every copy shape has at least one argument after it, so the replacement is never empty.
    override fun apply(
        method: MethodNode,
        site: Site,
    ) {
        val call = site.instruction as MethodInsnNode
        val arguments = Type.getArgumentTypes(call.desc).drop(if (call.opcode == INVOKESTATIC) 1 else 0)
        val pops = InsnList().apply { arguments.reversed().forEach { add(InsnNode(if (it.size == 2) POP2 else POP)) } }
        method.instructions.insertBefore(call, pops)
        method.instructions.remove(call)
    }
}
