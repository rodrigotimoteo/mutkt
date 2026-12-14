package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.asm.filters.LogOnlyFilter
import com.github.rodrigotimoteo.mutkt.domain.LOG_ONLY_RULE
import org.objectweb.asm.tree.MethodNode

/**
 * Lists every site of [op] in the mutable, unsuppressed methods of the class [bytes], in method then
 * instruction order. Suppression removes whole methods, so ordinals of the remaining ones are unaffected.
 * [hierarchy] must be the one later given to [mutate], since operators may decide a site from the classes it knows.
 * A suppression on a project inline function (or its class) also drops the sites of its copies; they keep their
 * ordinals, as do [logs]' sites: it leaves out those that only serve logging. [skips] counts every site the filters
 * and skip rules leave out, per rule; only this function counts, so each site is counted once per operator.
 */
@Suppress("LongParameterList")
internal fun discover(
    bytes: ByteArray,
    op: Operator,
    suppressions: Suppressions? = null,
    hierarchy: Hierarchy = NoClasses,
    templates: InlineTemplates = InlineTemplates(hierarchy),
    logs: LogOnlyFilter? = null,
    skips: SkippedSites? = null,
): List<Found> {
    val node = parse(bytes)
    val cls = node.info(hierarchy)
    val sources = SourceMap(node, templates::isProjectClass)
    val logOnly = logs?.noise(node).orEmpty()

    // The operator contract test calls this without suppressions on purpose: it checks operators, not filtering.
    fun covered(method: MethodNode) = suppressions?.covers(node.name, method.name, method.desc, op.id) == true
    val (mutable, skipped) = node.triage(templates)
    // A skipped method counts the sites its operator would have found there, past the site filters.
    skips?.let { all ->
        skipped.filterNot { covered(it.second) }.forEach { (rule, method) ->
            all.add(rule, sitesOf(op, cls, method, sources).size)
        }
    }
    return mutable.filterNot(::covered).flatMap { method ->
        val sites = sitesOf(op, cls, method, sources, skips)
        val inlined = inlinedSites(method, sites, sources)
        sites.withIndex().mapNotNull { (ordinal, site) ->
            val copy = inlined[site]
            when {
                copy != null && suppressions?.covers(copy, op.id) == true -> null
                site.instruction in logOnly -> null.also { skips?.add(LOG_ONLY_RULE) }
                else -> {
                    val at = sources.reported(site.instruction)
                    Found(node.name, method.name, method.desc, ordinal, at.line, site.description, at.file, copy)
                }
            }
        }
    }
}
