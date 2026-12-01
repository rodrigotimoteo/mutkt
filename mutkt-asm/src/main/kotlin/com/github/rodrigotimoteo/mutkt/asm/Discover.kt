package com.github.rodrigotimoteo.mutkt.asm

/**
 * Lists every site of [op] in the mutable, unsuppressed methods of the class [bytes], in method then
 * instruction order. Suppression removes whole methods, so ordinals of the remaining ones are unaffected.
 * [hierarchy] must be the one later given to [mutate], since operators may decide a site from the classes it knows.
 */
internal fun discover(
    bytes: ByteArray,
    op: Operator,
    suppressions: Suppressions? = null,
    hierarchy: Hierarchy = NoClasses,
    templates: InlineTemplates = InlineTemplates(hierarchy),
): List<Found> {
    val node = parse(bytes)
    val cls = node.info(hierarchy)
    val sources = SourceMap(node)
    // The operator contract test calls this without suppressions on purpose: it checks operators, not filtering.
    val methods =
        node
            .mutableMethods(templates)
            .filter { suppressions?.covers(node.name, it.name, it.desc, op.id) != true }
    return methods.flatMap { method ->
        sitesOf(op, cls, method, sources).mapIndexed { ordinal, site ->
            val at = checkNotNull(sources.position(lineOf(site.instruction)))
            Found(node.name, method.name, method.desc, ordinal, at.line, site.description, at.file)
        }
    }
}
