package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.asm.filters.InlinedBodyFilter
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.MethodNode

/** A rule that recognises instructions the compiler generated; sites on them are not mutation opportunities. */
internal interface SiteFilter {
    /** The instructions of [method] (in class [className]) that are compiler-generated; must not modify it. */
    fun noise(
        className: String,
        method: MethodNode,
    ): Set<AbstractInsnNode>
}

/**
 * The sites of [op] in [method] that are not on noise nor on code inlined from outside the project ([sources]).
 * Ordinals index this list, so [discover] and [mutate] agree on them whatever the filters drop. [logOnly] is the
 * instructions that only serve logging (`LogOnlyFilter`).
 */
internal fun sitesOf(
    op: Operator,
    cls: ClassInfo,
    method: MethodNode,
    sources: SourceMap,
    logOnly: Set<AbstractInsnNode> = emptySet(),
): List<Site> {
    val sites = op.sites(method, cls)
    if (sites.isEmpty()) return sites
    val noise =
        SiteFilters.all.flatMapTo(HashSet()) { it.noise(cls.internalName, method) } +
            InlinedBodyFilter.noise(method, sources)
    return sites.filterNot {
        it.instruction in noise || it.instruction in logOnly || sources.position(lineOf(it.instruction)) == null
    }
}
