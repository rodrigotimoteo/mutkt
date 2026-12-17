package com.github.rodrigotimoteo.mutkt.application

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class ExclusionsTest {
    private fun failure(text: String) =
        assertThrows<IllegalArgumentException> { parseExclusions(text) }.message.orEmpty()

    @Test
    fun `a row has a class glob, a method glob, an operator, lines and a reason`() {
        val row = parseExclusions("a.*Foo | do* | arithmetic | 40-45 | cache key").single()

        assertEquals(Exclusion(Glob("a.*Foo"), Glob("do*"), "arithmetic", 40..45, "cache key", 1), row)
    }

    @Test
    fun `a star operator or lines means every one, a single line is a one-line range`() {
        val (all, one) = parseExclusions("a.Foo | m | * | * | r\na.Foo | m | * | 42 | r")

        assertEquals(null, all.operator)
        assertEquals(null, all.lines)
        assertEquals(42..42, one.lines)
    }

    @Test
    fun `blank lines and comment lines are skipped but still counted`() {
        val rows = parseExclusions("# why\n\n  # indented\na.Foo | m | * | * | r\n")

        assertEquals(listOf(4), rows.map { it.line })
    }

    @Test
    fun `fields are trimmed and the reason keeps a pipe`() {
        val row = parseExclusions("  a.Foo  |  m  |  *  |  *  |  one | two  ").single()

        assertEquals("one | two", row.reason)
        assertEquals("m", row.methodGlob.pattern)
    }

    @Test
    fun `a malformed row fails naming the file and the line`() {
        val rows =
            listOf(
                "a.Foo | m | * | *",
                "a.Foo | m | * | * | ",
                "a.Foo | m | * | * |   ",
                " | m | * | * | r",
                "a.Foo | m | * | 0 | r",
                "a.Foo | m | * | 45-40 | r",
                "a.Foo | m | * | 1-2-3 | r",
                "a.Foo | m | * | x | r",
                "a.Foo | m |  | * | r",
            )
        rows.forEach { row ->
            val message = failure("# first\n$row")
            assertTrue(message.startsWith("mutkt-exclusions.txt:2 "), "$row -> $message")
        }
    }

    @Test
    fun `the field count error names the format`() {
        assertTrue("classGlob | methodGlob | operator | lines | reason" in failure("a.Foo | m"), failure("a.Foo | m"))
    }

    @Test
    fun `a byte order mark before the first row is skipped`() {
        assertEquals(listOf(1), parseExclusions("\uFEFFa.Foo | m | * | * | r").map { it.line })
    }

    @Test
    fun `a text without rows has none`() {
        assertTrue(parseExclusions("").isEmpty())
    }
}
