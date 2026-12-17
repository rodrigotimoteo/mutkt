package com.github.rodrigotimoteo.mutkt.domain

/** What left a mutant out of a run. */
public enum class IgnoreSource { COMMENT, EXCLUSION_FILE, GENERATED_SOURCE }

/** A mutant left out by a `// mutkt:ignore` comment, the exclusion file or `@Generated`: not run, in no score. */
public data class IgnoredMutant(
    val mutant: Mutant,
    val reason: String? = null,
    val source: IgnoreSource = IgnoreSource.COMMENT,
)
