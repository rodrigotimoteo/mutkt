package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class ReplayMutantsTest {
    private val first = "arithmetic:demo.Calc#add(II)I:0"
    private val second = "return-vals:demo.Calc\$Inner#get()Ljava/lang/String;:12"

    @Test
    fun `without the property nothing is replayed`() {
        assertEquals(emptySet<String>(), mutantIds(null))
    }

    @Test
    fun `commas separate ids, spaces and a trailing comma are ignored`() {
        assertEquals(setOf(first, second), mutantIds(" $first , $second,"))
        assertEquals(setOf(first, second), mutantIds("$first,,$second"))
    }

    @Test
    fun `a comma inside a method name does not split the id`() {
        val backticked = "arithmetic:demo.CalcKt#adds a, then b(II)I:0"

        assertEquals(setOf(backticked, first), mutantIds("$backticked,$first"))
    }

    @Test
    fun `a property without an id fails instead of running everything`() {
        val failure = assertThrows<GradleException> { mutantIds("  ") }

        assertEquals("mutkt.mutants names no mutant id", failure.message)
    }
}
