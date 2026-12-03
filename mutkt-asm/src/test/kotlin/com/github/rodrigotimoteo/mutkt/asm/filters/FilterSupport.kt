package com.github.rodrigotimoteo.mutkt.asm.filters

import com.github.rodrigotimoteo.mutkt.asm.SiteFilter
import com.github.rodrigotimoteo.mutkt.asm.SourceMap
import com.github.rodrigotimoteo.mutkt.asm.parse
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode
import org.objectweb.asm.util.Printer

private fun describe(insn: AbstractInsnNode): String {
    val call = insn as? MethodInsnNode ?: return Printer.OPCODES[insn.opcode]
    return "${Printer.OPCODES[insn.opcode]} ${call.owner.substringAfterLast('/')}.${call.name}"
}

private fun describeAll(
    noise: Set<AbstractInsnNode>,
    method: MethodNode,
) = noise.filter { it.opcode >= 0 }.sortedBy { method.instructions.indexOf(it) }.map(::describe)

/** What this filter marks as noise in a method, in instruction order, as "OPCODE" or "OPCODE Owner.name". */
internal fun SiteFilter.noiseIn(
    classes: Map<String, ByteArray>,
    className: String,
    method: String,
): List<String> {
    val node = parse(classes.getValue(className))
    val target = node.methods.single { it.name == method }
    return describeAll(noise(node.name, target), target)
}

/** Like [SiteFilter.noiseIn], with the class's own [SourceMap] (and [projectClasses] as the project's). */
internal fun InlinedBodyFilter.noiseIn(
    classes: Map<String, ByteArray>,
    className: String,
    method: String,
    projectClasses: Set<String> = emptySet(),
): List<String> {
    val node = parse(classes.getValue(className))
    val target = node.methods.single { it.name == method }
    return describeAll(noise(target, SourceMap(node, projectClasses::contains)), target)
}
