package com.github.rodrigotimoteo.mutkt.asm.filters

import com.github.rodrigotimoteo.mutkt.asm.SiteFilter
import org.objectweb.asm.Opcodes.ACONST_NULL
import org.objectweb.asm.Opcodes.ARETURN
import org.objectweb.asm.Opcodes.ATHROW
import org.objectweb.asm.Opcodes.GETSTATIC
import org.objectweb.asm.Opcodes.GOTO
import org.objectweb.asm.Opcodes.IRETURN
import org.objectweb.asm.Opcodes.RETURN
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.FieldInsnNode
import org.objectweb.asm.tree.JumpInsnNode
import org.objectweb.asm.tree.LabelNode
import org.objectweb.asm.tree.LookupSwitchInsnNode
import org.objectweb.asm.tree.MethodNode
import org.objectweb.asm.tree.TableSwitchInsnNode

/**
 * In `invokeSuspend`: an `ARETURN` that every path reaches with `Unit.INSTANCE` or `null` pushed right before it or
 * before its `GOTO`, the end of a lambda whose last expression is `x?.let { unitFun() }`. Its result is a Unit the
 * caller never reads, as for the single `Unit.INSTANCE` return that `null-returns` leaves out. A path that pushes
 * anything else, or any other jump or switch into the return, keeps it. No debug info needed.
 */
internal object SuspendUnitResultFilter : SiteFilter {
    override val rule = "coroutine plumbing"

    override fun noise(
        className: String,
        method: MethodNode,
    ): Set<AbstractInsnNode> =
        if (method.name + method.desc == INVOKE_SUSPEND) {
            method.instructions.filter { it.opcode == ARETURN && endsInUnitOrNull(it, method) }.toSet()
        } else {
            emptySet()
        }

    private fun endsInUnitOrNull(
        ret: AbstractInsnNode,
        method: MethodNode,
    ): Boolean {
        val before = realBefore(ret)
        val labels = generateSequence(ret.previous) { it.previous }.takeWhile { it.opcode < 0 }.toSet()
        val jumps = method.instructions.filter { it is JumpInsnNode && it.label in labels }
        val switches = method.instructions.filter { it.targets().any { label -> label in labels } }
        val fallsThrough = before != null && before.opcode !in NO_FALLTHROUGH
        return jumps.all { it.opcode == GOTO && isUnitOrNull(realBefore(it)) } &&
            switches.isEmpty() &&
            (fallsThrough || jumps.isNotEmpty()) &&
            (!fallsThrough || isUnitOrNull(before))
    }

    private fun AbstractInsnNode.targets(): List<LabelNode> =
        when (this) {
            is TableSwitchInsnNode -> labels + dflt
            is LookupSwitchInsnNode -> labels + dflt
            else -> emptyList()
        }

    private fun isUnitOrNull(insn: AbstractInsnNode?) =
        insn?.opcode == ACONST_NULL ||
            insn is FieldInsnNode &&
            insn.opcode == GETSTATIC &&
            insn.owner == "kotlin/Unit" &&
            insn.name == "INSTANCE"

    private val NO_FALLTHROUGH = setOf(GOTO, ATHROW, ARETURN, IRETURN, RETURN)
}
