package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.asm.filters.LogOnlyFilter

/** Applies the site [target] (from [discover]) of [op] to a fresh parse of [bytes]; [logs] is [discover]'s. */
@Suppress("LongParameterList")
internal fun mutate(
    bytes: ByteArray,
    op: Operator,
    target: Found,
    hierarchy: Hierarchy,
    templates: InlineTemplates = InlineTemplates(hierarchy),
    logs: LogOnlyFilter? = null,
): ByteArray {
    val node = parse(bytes)
    check(target.className == node.name) { "Site is for ${target.className} but the class is ${node.name}" }
    val located =
        node.locate(op, node.info(hierarchy), templates, target.methodName, target.descriptor, target.ordinal, logs)
    located.sites.forEach { op.apply(located.method, it) }
    return HierarchyClassWriter(hierarchy).also(node::accept).toByteArray()
}
