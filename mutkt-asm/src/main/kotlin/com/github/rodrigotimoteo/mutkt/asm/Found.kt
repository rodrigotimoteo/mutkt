package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.domain.InlinedSite

/**
 * A site found by [discover]; [ordinal] is its index among the operator's sites of that method. [line] and
 * [sourceFile] are the project position of the site ([SourceMap]); [inlined] is set for a site of an inline copy.
 */
internal data class Found(
    val className: String,
    val methodName: String,
    val descriptor: String,
    val ordinal: Int,
    val line: Int?,
    val description: String,
    val sourceFile: String?,
    val inlined: InlinedSite? = null,
)
