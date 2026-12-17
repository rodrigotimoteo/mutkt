package com.github.rodrigotimoteo.mutkt.domain

/** A mutant a `// mutkt:ignore` comment left out: it was not run and is in no score; [reason] is the comment's. */
public data class IgnoredMutant(
    val mutant: Mutant,
    val reason: String? = null,
)
