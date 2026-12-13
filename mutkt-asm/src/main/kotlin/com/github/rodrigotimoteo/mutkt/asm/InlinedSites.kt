package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.asm.filters.FUNCTION_MARKER
import com.github.rodrigotimoteo.mutkt.asm.filters.LAMBDA_MARKER
import com.github.rodrigotimoteo.mutkt.asm.filters.lambdaCallee
import com.github.rodrigotimoteo.mutkt.domain.InlinedSite
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.LocalVariableNode
import org.objectweb.asm.tree.MethodNode

// kotlinc adds "$iv" to the locals of a copy inside a copy, once per level.
private val NESTING = Regex("([$]iv)+$")

private class Region(
    val marker: LocalVariableNode,
    val instructions: Set<AbstractInsnNode>,
)

/**
 * The [InlinedSite] of each of [sites] (of one operator, in [method]) that changes a copy of a project inline function
 * ([SourceMap.inlineLine]). Needs debug info: the function is named by the `$i$f$` marker around the copy.
 */
internal fun inlinedSites(
    method: MethodNode,
    sites: List<Site>,
    sources: SourceMap,
): Map<Site, InlinedSite> {
    val markers =
        method.localVariables
            .orEmpty()
            .filter { it.name.startsWith(FUNCTION_MARKER) || it.name.startsWith(LAMBDA_MARKER) }
    val regions =
        markers
            .map { marker ->
                val inside = generateSequence<AbstractInsnNode>(marker.start) { it.next }
                Region(marker, inside.takeWhile { it !== marker.end }.toSet())
            }.sortedBy { it.instructions.size }
    val functions = markers.filter { it.name.startsWith(FUNCTION_MARKER) }.mapTo(HashSet()) { it.unmangledName() }
    val seen = HashMap<List<Any>, Int>()
    return sites
        .mapNotNull { site ->
            val at = sources.inlineLine(lineOf(site.instruction)) ?: return@mapNotNull null
            val region = declaring(site.instruction, regions, functions) ?: return@mapNotNull null
            // Counted within one copy, so the copies of a site get the same index.
            val key = listOf(region, at, site.description)
            val index = seen.getOrDefault(key, 0)
            seen[key] = index + 1
            val owner = at.owner.replace('/', '.')
            site to InlinedSite(owner, region.marker.functionName(), at.file, at.line, index)
        }.toMap()
}

private fun LocalVariableNode.functionName() = name.removePrefix(FUNCTION_MARKER).replace(NESTING, "")

// As a lambda marker names its callee ([lambdaCallee]).
private fun LocalVariableNode.unmangledName() = functionName().substringBefore('-')

// The function whose source holds [instruction]: the innermost copy around it, except that a lambda belongs to the
// code around the call it was passed to, not to the callee or what the callee inlines. An @InlineOnly callee has no
// marker of its own.
private fun declaring(
    instruction: AbstractInsnNode,
    innermostFirst: List<Region>,
    functions: Set<String>,
): Region? {
    val callees = mutableListOf<String>()
    return innermostFirst.filter { instruction in it.instructions }.firstOrNull { region ->
        if (region.marker.name.startsWith(LAMBDA_MARKER)) {
            lambdaCallee(region.marker).takeIf { it in functions }?.let(callees::add)
            false
        } else if (callees.isNotEmpty()) {
            callees.remove(region.marker.unmangledName())
            false
        } else {
            true
        }
    }
}
