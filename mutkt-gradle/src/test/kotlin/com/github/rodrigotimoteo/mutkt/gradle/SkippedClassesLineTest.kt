package com.github.rodrigotimoteo.mutkt.gradle

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class SkippedClassesLineTest {
    @Test
    fun `no skipped class has no line`() {
        assertNull(skippedClassesLine(emptyList()))
    }

    @Test
    fun `one skipped class is named in the singular`() {
        assertEquals("MutKt skipped 1 class (reason for each above): a.A", skippedClassesLine(listOf("a.A")))
    }

    @Test
    fun `the count and the names are in one line`() {
        assertEquals(
            "MutKt skipped 2 classes (reason for each above): a.A, b.B",
            skippedClassesLine(listOf("a.A", "b.B")),
        )
    }

    @Test
    fun `only the first ten names are listed`() {
        val line = skippedClassesLine((1..12).map { "C$it" })

        assertEquals(
            "MutKt skipped 12 classes (reason for each above): C1, C2, C3, C4, C5, C6, C7, C8, C9, C10 and 2 more",
            line,
        )
    }
}
