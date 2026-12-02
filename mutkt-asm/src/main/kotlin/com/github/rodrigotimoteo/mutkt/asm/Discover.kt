package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.asm.filters.LogOnlyFilter

/**
 * Lists every site of [op] in the mutable, unsuppressed methods of the class [bytes], in method then
 * instruction order. Suppression removes whole methods, so ordinals of the remaining ones are unaffected.
 * [hierarchy] and [logs] must be the ones later given to [mutate], since operators may decide a site from the classes
 * it knows and [logs] drops the sites that only serve logging (counting them).
 */
@Suppress("LongParameterList")
internal fun discover(
    bytes: ByteArray,
    op: Operator,
    suppressions: Suppressions? = null,
    hierarchy: Hierarchy = NoClasses,
    templates: InlineTemplates = InlineTemplates(hierarchy),
    logs: LogOnlyFilter? = null,
): List<Found> {
    val node = parse(bytes)
    val cls = node.info(hierarchy)
    val sources = SourceMap(node, templates::isProjectClass)
    val logOnly = logs?.noise(node).orEmpty()
    // The operator contract test calls this without suppressions on purpose: it checks operators, not filtering.
    val methods =
        node
            .mutableMethods(templates)
            .filter { suppressions?.covers(node.name, it.name, it.desc, op.id) != true }
    return methods.flatMap { method ->
        val sites = sitesOf(op, cls, method, sources, logOnly)
        if (logOnly.isNotEmpty()) logs?.skip(sitesOf(op, cls, method, sources).size - sites.size)
        sites.mapIndexed { ordinal, site ->
            val at = checkNotNull(sources.position(lineOf(site.instruction)))
            Found(node.name, method.name, method.desc, ordinal, at.line, site.description, at.file)
        }
    }
}
