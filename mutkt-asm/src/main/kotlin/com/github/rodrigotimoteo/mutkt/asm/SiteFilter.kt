package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.asm.filters.InlinedBodyFilter
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.MethodNode

/** A rule that recognises instructions the compiler generated; sites on them are not mutation opportunities. */
internal interface SiteFilter {
    /** The name the skipped-site counts report; filters of one kind may share it. */
    val rule: String

    /** The instructions of [method] (in class [className]) that are compiler-generated; must not modify it. */
    fun noise(
        className: String,
        method: MethodNode,
    ): Set<AbstractInsnNode>
}

/**
 * The sites of [op] in [method] that are not on noise nor on code inlined from outside the project ([sources]).
 * Ordinals index this list, so it depends on the class and the project alone, never on a setting: [discover] and
 * [locate] agree on them without being configured alike. [skips] counts each dropped site under the first filter that
 * dropped it; a site on code from outside the project is dropped uncounted.
 */
internal fun sitesOf(
    op: Operator,
    cls: ClassInfo,
    method: MethodNode,
    sources: SourceMap,
    skips: SkippedSites? = null,
): List<Site> {
    val sites = op.sites(method, cls)
    if (sites.isEmpty()) return sites
    // The inlined-body filter needs the class's SourceMap, so it is not in SiteFilters.all.
    val noise =
        SiteFilters.all.map { it.rule to it.noise(cls.internalName, method) } +
            (InlinedBodyFilter.rule to InlinedBodyFilter.noise(method, sources))
    return sites.filter { site ->
        val insn = site.instruction
        val rule = noise.firstOrNull { insn in it.second }?.first
        when {
            rule != null -> false.also { skips?.add(rule) }
            sources.position(lineOf(insn)) == null -> false
            else -> true
        }
    }
}
