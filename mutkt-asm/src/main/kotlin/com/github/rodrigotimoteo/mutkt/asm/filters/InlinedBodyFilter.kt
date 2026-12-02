package com.github.rodrigotimoteo.mutkt.asm.filters

import com.github.rodrigotimoteo.mutkt.asm.SourceMap
import com.github.rodrigotimoteo.mutkt.asm.lineOf
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.MethodNode

/**
 * The body of a library inline function copied into a caller: the code whose innermost kotlinc marker is a `$i$f$`
 * one and whose line [SourceMap] does not map to a project file, and the loop of an @InlineOnly function, which has
 * no marker ([inlineOnlyLoopBodies]). A project inline function's copy keeps its sites (one per copy, at the
 * function's own file and line), and so do lambda bodies inside any copy. The function's own method is not analysed
 * at all (`isMutable`). Without an SMAP every marked body is noise.
 *
 * Not a [com.github.rodrigotimoteo.mutkt.asm.SiteFilter]: it needs the class's [SourceMap].
 */
internal object InlinedBodyFilter {
    fun noise(
        method: MethodNode,
        sources: SourceMap,
    ): Set<AbstractInsnNode> =
        innermostMarkers(method)
            .filter { (insn, marker) -> marker.startsWith(FUNCTION_MARKER) && !sources.isProjectCopy(lineOf(insn)) }
            .keys + inlineOnlyLoopBodies(method)
}
