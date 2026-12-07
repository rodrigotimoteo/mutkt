package com.github.rodrigotimoteo.mutkt.application

private const val MAX_CAUSE = 200

// A discovery failure's chain arrives as one LoadError line; it needs more room than a single cause.
private const val MAX_LOAD_ERROR = 1000

private const val OUTPUT_MARKER = ". Last output:"

// Stack traces stay out of the report: the first line names the cause.
// The output tail of a crashed child is long and may hold paths; the exit state before it is the cause.
internal fun causeText(text: String): String? = firstCause(text, MAX_CAUSE)

internal fun loadErrorText(text: String): String? = firstCause(text, MAX_LOAD_ERROR)

private fun firstCause(
    text: String,
    limit: Int,
): String? =
    text
        .lineSequence()
        .firstOrNull { it.isNotBlank() }
        ?.substringBefore(OUTPUT_MARKER)
        ?.trim()
        ?.take(limit)
