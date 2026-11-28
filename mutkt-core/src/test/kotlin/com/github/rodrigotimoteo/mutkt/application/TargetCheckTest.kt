package com.github.rodrigotimoteo.mutkt.application

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TargetCheckTest {
    private val warnings = mutableListOf<String>()

    private fun check(
        patterns: List<String>,
        classes: List<String>,
    ) = checkTargets(patterns.map(::Glob), classes) { warnings += it }

    @Test
    fun `warns naming each pattern, its zero matches, the double-star hint and the nearest packages`() {
        check(listOf("com.example.*", "org.other.Foo"), listOf("com.example.a.B", "com.example.b.c.D", "x.Y"))

        val message = warnings.single()
        assertTrue(message.startsWith("targetClasses matched no class:"), message)
        val nearest = "nearest packages: com.example.a, com.example.b.c"
        assertTrue("com.example.* matched 0 classes; $nearest" in message, message)
        assertTrue("`**`" in message, message)
    }

    @Test
    fun `names no nearest package when none shares a prefix with the pattern`() {
        check(listOf("org.other.Foo"), listOf("com.example.a.B", "x.Y"))

        assertTrue("  org.other.Foo matched 0 classes\n" in warnings.single(), warnings.single())
    }

    @Test
    fun `warns naming only the entries that match nothing when others match`() {
        check(listOf("com.example.**", "com.exmaple.*"), listOf("com.example.a.B"))

        val message = warnings.single()
        assertTrue(message.startsWith("Some targetClasses entries match no class:"), message)
        assertTrue("com.exmaple.* matched 0 classes; nearest packages: com.example.a" in message, message)
        assertTrue("com.example.**" !in message, message)
    }

    @Test
    fun `says nothing when every entry matches, when there are no entries or no classes`() {
        check(listOf("com.example.**"), listOf("com.example.a.B"))
        check(emptyList(), listOf("com.example.a.B"))
        check(listOf("com.example.*"), emptyList())

        assertEquals(emptyList<String>(), warnings)
    }

    @Test
    fun `lists at most three nearest packages`() {
        check(listOf("p.*"), listOf("p.a.A", "p.b.B", "p.c.C", "p.d.D"))

        assertTrue("nearest packages: p.a, p.b, p.c\n" in warnings.single(), warnings.single())
    }
}
