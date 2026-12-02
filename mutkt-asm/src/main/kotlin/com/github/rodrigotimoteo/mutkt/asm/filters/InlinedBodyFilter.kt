package com.github.rodrigotimoteo.mutkt.asm.filters

import com.github.rodrigotimoteo.mutkt.asm.SiteFilter
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.MethodNode

/**
 * The body of an inline function copied into a caller: the code whose innermost kotlinc marker is a `$i$f$` one,
 * and the loop of an @InlineOnly function, which has no marker ([inlineOnlyLoopBodies]). Lambda bodies inside
 * any copy are user code. A user-defined inline function's own method is not analysed at all (`isMutable`).
 */
internal object InlinedBodyFilter : SiteFilter {
    override val rule = "inlined bodies"

    override fun noise(
        className: String,
        method: MethodNode,
    ): Set<AbstractInsnNode> =
        innermostMarkers(method).filterValues { it.startsWith(FUNCTION_MARKER) }.keys + inlineOnlyLoopBodies(method)
}
