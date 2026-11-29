package com.github.rodrigotimoteo.mutkt.junit

import java.util.Collections
import java.util.IdentityHashMap

// A baseline's traces cross the fork protocol in one frame, so each is bounded and so is their number.
internal const val MAX_TRACED_CLASSES: Int = 1_000

private const val MAX_FRAMES = 40

private const val MAX_TRACE_CHARS = 8_000

/** The throwable, its frames, suppressed throwables and "Caused by" chain as `printStackTrace` writes them, bounded. */
internal fun Throwable.boundedTrace(): String {
    // A cause chain can loop.
    val seen = Collections.newSetFromMap(IdentityHashMap<Throwable, Boolean>())
    val chain = generateSequence(this) { it.cause }.takeWhile(seen::add)
    val text =
        buildString {
            for ((index, throwable) in chain.withIndex()) {
                if (length >= MAX_TRACE_CHARS) break
                appendThrowable(if (index > 0) "Caused by: " else "", throwable, "")
                // One level: a suppressed exception is usually a close() that failed after the real failure.
                throwable.suppressed
                    .asSequence()
                    .takeWhile { length < MAX_TRACE_CHARS }
                    .forEach { appendThrowable("\tSuppressed: ", it, "\t") }
            }
        }.trimEnd()
    return if (text.length <= MAX_TRACE_CHARS) text else text.take(MAX_TRACE_CHARS - 1) + "…"
}

private fun StringBuilder.appendThrowable(
    label: String,
    throwable: Throwable,
    indent: String,
) {
    append(label).appendLine(throwable)
    val frames = throwable.stackTrace
    frames.take(MAX_FRAMES).forEach { appendLine("$indent\tat $it") }
    if (frames.size > MAX_FRAMES) appendLine("$indent\t... ${frames.size - MAX_FRAMES} frames omitted")
}
