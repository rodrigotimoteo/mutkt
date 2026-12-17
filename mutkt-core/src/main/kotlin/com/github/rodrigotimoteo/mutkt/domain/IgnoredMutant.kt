package com.github.rodrigotimoteo.mutkt.domain

/** What left a mutant out of a run. */
public enum class IgnoreSource { COMMENT, EXCLUSION_FILE }

/** A mutant a `// mutkt:ignore` comment or the exclusion file left out: it was not run and is in no score. */
public data class IgnoredMutant(
    val mutant: Mutant,
    val reason: String? = null,
    val source: IgnoreSource = IgnoreSource.COMMENT,
)
