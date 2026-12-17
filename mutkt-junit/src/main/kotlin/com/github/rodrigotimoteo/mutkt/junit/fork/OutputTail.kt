package com.github.rodrigotimoteo.mutkt.junit.fork

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

private const val STDERR_LINES = 20
private const val STDERR_CHARS = 2048
private val CONTROL = Regex("\\p{Cntrl}")

internal fun OutputTail.shown(): String = text().ifBlank { "<empty>" }

/**
 * The last lines of a stderr tail on one line (the report shows one), or null when it holds none. Stack frames are
 * left out (the failure's own summary names the exception) and control characters, ANSI escapes included, are dropped.
 */
internal fun OutputTail.stderrBlock(): String? =
    text()
        .lines()
        .filterNot { it.startsWith("\tat ") || it.trimStart().startsWith("... ") }
        .map { it.replace(CONTROL, "").trim() }
        .filter(String::isNotEmpty)
        .takeLast(STDERR_LINES)
        .joinToString(" | ")
        .takeLast(STDERR_CHARS)
        .ifEmpty { null }

/** Reads this stream to its end into [tails]; a stream closed by the kill ends it too. */
internal fun InputStream.drainInto(vararg tails: OutputTail) {
    val buffer = ByteArray(STDERR_CHARS)
    try {
        while (true) {
            val read = read(buffer)
            if (read < 0) return
            tails.forEach { it.append(buffer, read) }
        }
    } catch (_: IOException) {
        // Closed by kill().
    }
}

// Keeps the last [limit] bytes; the buffer is trimmed at twice that to avoid copying on every append.
internal class OutputTail(
    private val limit: Int,
) {
    private val buffer = ByteArrayOutputStream()

    @Synchronized
    fun append(
        bytes: ByteArray,
        length: Int,
    ) {
        buffer.write(bytes, 0, length)
        if (buffer.size() > 2 * limit) {
            val all = buffer.toByteArray()
            buffer.reset()
            buffer.write(all, all.size - limit, limit)
        }
    }

    @Synchronized
    fun clear() = buffer.reset()

    @Synchronized
    fun text(): String {
        val all = buffer.toByteArray()
        return String(all, maxOf(0, all.size - limit), minOf(all.size, limit), Charsets.UTF_8).trim()
    }
}
