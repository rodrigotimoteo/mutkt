package com.github.rodrigotimoteo.mutkt.application

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class LineIgnoresTest {
    private val known = setOf("arithmetic", "negate-conditionals")

    private fun parse(text: String) = lineIgnores(text, "Foo.kt", known)

    @Test
    fun `a line without the comment has no ignore`() {
        assertTrue(parse("val a = 1 + 2\n// a plain comment\nval b = 3").isEmpty())
    }

    @Test
    fun `a bare comment at the end of a line ignores every operator of that line`() {
        assertEquals(mapOf(2 to LineIgnore(emptySet(), null)), parse("val a = 1\nval b = a + 1 // mutkt:ignore"))
    }

    @Test
    fun `trailing spaces and no space after the slashes are accepted`() {
        assertEquals(setOf(1, 2), parse("a //mutkt:ignore   \nb //   mutkt:ignore\t").keys)
    }

    @Test
    fun `empty parentheses ignore every operator`() {
        assertEquals(LineIgnore(emptySet(), null), parse("a // mutkt:ignore()").getValue(1))
    }

    @Test
    fun `operators are comma separated and trimmed`() {
        val ignore = parse("a // mutkt:ignore(arithmetic , negate-conditionals)").getValue(1)
        assertEquals(LineIgnore(setOf("arithmetic", "negate-conditionals"), null), ignore)
    }

    @Test
    fun `the text after the first colon is the reason`() {
        assertEquals(
            LineIgnore(setOf("arithmetic"), "kept for the cache key: see #12"),
            parse("a // mutkt:ignore(arithmetic: kept for the cache key: see #12)").getValue(1),
        )
        assertEquals(LineIgnore(emptySet(), "equivalent"), parse("a // mutkt:ignore(: equivalent)").getValue(1))
    }

    @Test
    fun `an unknown operator fails naming the file and the line`() {
        val e = assertThrows<IllegalArgumentException> { parse("ok\na // mutkt:ignore(arithmetik)") }
        assertTrue("Foo.kt:2" in e.message.orEmpty() && "'arithmetik'" in e.message.orEmpty(), e.message)
        assertTrue("'arithmetic'" in e.message.orEmpty(), "lists the valid operators: ${e.message}")
    }

    @Test
    fun `a reason may contain parentheses, the last one closes the list`() {
        assertEquals(
            LineIgnore(setOf("arithmetic"), "kept for f(x)"),
            parse("a // mutkt:ignore(arithmetic: kept for f(x))").getValue(1),
        )
    }

    @Test
    fun `an operator known to the generator is valid whether or not the run enables it`() {
        assertEquals(
            setOf("negate-conditionals"),
            parse("a // mutkt:ignore(negate-conditionals)").getValue(1).operators,
        )
    }

    @Test
    fun `an attempt that is not read is reported by line, and a near miss or a block comment is not an attempt`() {
        val text =
            "a // mutkt:ignore and more\nb // mutkt:ignore: why\nc // mutkt:ignore arithmetic\n" +
                "d // mutkt:ignore(arithmetic) tail\ne // mutkt:ignored\nf /* mutkt:ignore */\n" +
                "g // mutkt:ignore(arithmetic)"

        assertEquals(setOf(7), parse(text).keys)
        assertEquals(listOf(1, 2, 3, 4), malformedIgnores(text))
    }

    // Accepted limit: the match is textual, so a line of a raw string that reads like the comment counts as one.
    @Test
    fun `a raw string line with the comment text is read as a comment`() {
        assertEquals(setOf(2), parse("val s = \"\"\"\n// mutkt:ignore\n\"\"\"").keys)
    }
}
