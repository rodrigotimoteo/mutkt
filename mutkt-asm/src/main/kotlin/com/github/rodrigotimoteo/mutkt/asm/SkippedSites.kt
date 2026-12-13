package com.github.rodrigotimoteo.mutkt.asm

/** How many sites each shape rule left out of discovery, by the rule's report name. */
internal class SkippedSites {
    private val counts = HashMap<String, Int>()

    fun add(
        rule: String,
        sites: Int = 1,
    ) {
        if (sites > 0) counts.merge(rule, sites, Int::plus)
    }

    fun addAll(other: SkippedSites) = other.counts.forEach { (rule, sites) -> add(rule, sites) }

    /** The counts, largest first. */
    fun byRule(): Map<String, Int> =
        counts.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .associate { it.key to it.value }
}
