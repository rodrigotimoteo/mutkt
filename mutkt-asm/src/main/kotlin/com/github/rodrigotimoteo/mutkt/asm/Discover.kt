package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.asm.filters.LogOnlyFilter
import com.github.rodrigotimoteo.mutkt.domain.LOG_ONLY_RULE
import org.objectweb.asm.tree.MethodNode

/**
 * Lists every site of [op] in the mutable, unsuppressed methods of the class [bytes], in method then
 * instruction order. Suppression removes whole methods, so ordinals of the remaining ones are unaffected.
 * [hierarchy] must be the one later given to [mutate], since operators may decide a site from the classes it knows.
 * [logs] leaves out the sites that only serve logging; they keep their ordinals. [skips] counts every site the filters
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
        sitesOf(op, cls, method, sources, skips).withIndex().mapNotNull { (ordinal, site) ->
            if (site.instruction in logOnly) {
                skips?.add(LOG_ONLY_RULE)
                null
            } else {
                val at = sources.reported(site.instruction)
                Found(node.name, method.name, method.desc, ordinal, at.line, site.description, at.file)
            }
        }
    }
}
