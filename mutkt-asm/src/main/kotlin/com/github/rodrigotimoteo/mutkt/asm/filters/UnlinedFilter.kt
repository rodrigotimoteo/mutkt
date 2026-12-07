package com.github.rodrigotimoteo.mutkt.asm.filters

import com.github.rodrigotimoteo.mutkt.asm.SiteFilter
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.LineNumberNode
import org.objectweb.asm.tree.MethodNode

// kotlinc writes a suspend body's continuation set-up before its first line, where a report could only point at line 1.
// Methods with no line numbers (no debug info) are left alone.
internal object UnlinedFilter : SiteFilter {
    override val rule = "unlined code"

    override fun noise(
        className: String,
        method: MethodNode,
    ): Set<AbstractInsnNode> =
        if (isSuspendShape(method) && method.instructions.any { it is LineNumberNode }) {
            method.instructions.takeWhile { it !is LineNumberNode }.toSet()
        } else {
            emptySet()
        }
}
