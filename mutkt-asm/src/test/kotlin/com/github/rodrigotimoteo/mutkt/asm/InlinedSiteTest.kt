package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.asm.operators.NegateConditionalsOperator
import com.github.rodrigotimoteo.mutkt.domain.InlinedSite
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

// Copies of one site of a project inline function carry the same InlinedSite, so a report can group them.
class InlinedSiteTest {
    private val source =
        """
        inline fun clampTo(x: Int, max: Int): Int = if (x > max) max else x
        inline fun both(x: Int, y: Int): Int {
            var n = 0
            if (x > 0) n++; if (y > 0) n++
            return n
        }
        inline fun outer(x: Int): Int = clampTo(x, 3)
        inline fun each(l: List<Int>): List<Int> = l.filter { it > 0 }
        inline fun scoped(x: Int): Boolean = x.let { it > 0 }
        fun one(x: Int): Int = clampTo(x, 5)
        fun two(x: Int): Int = clampTo(x, 7) + clampTo(x, 9)
        fun twice(x: Int): Int = both(x, x)
        fun nested(x: Int): Int = outer(x)
        fun filtered(l: List<Int>): List<Int> = each(l)
        fun positive(x: Int): Boolean = scoped(x)
        fun own(x: Int): Boolean = x > 0
        """.trimIndent()

    private val mutants = discover(compileKotlin(source))

    private fun discover(classes: Map<String, ByteArray>): List<Mutant> {
        val files = classes.map { ClassFile(it.key, it.value) }
        return AsmMutantGenerator(listOf(NegateConditionalsOperator), ::error) { null }.discover(files, files)
    }

    private fun lineOf(text: String) = source.lines().indexOfFirst { text in it } + 1

    private fun inlined(method: String) = mutants.filter { it.methodName == method }.map { it.inlined }

    private fun site(
        function: String,
        text: String,
        index: Int = 0,
    ) = InlinedSite("SourceKt", function, "Source.kt", lineOf(text), index)

    @Test
    fun `every copy of a site carries the function, its file, the line in it and the same index`() {
        val clamp = site("clampTo", "fun clampTo")

        assertEquals(listOf(clamp), inlined("one"))
        assertEquals(listOf(clamp, clamp), inlined("two"))
    }

    @Test
    fun `sites that read alike on one line are told apart by their index`() {
        val line = "if (x > 0) n++"

        assertEquals(listOf(site("both", line), site("both", line, 1)), inlined("twice"))
    }

    @Test
    fun `a copy inside another inline function belongs to the function that declares its line`() {
        assertEquals(listOf(site("clampTo", "fun clampTo")), inlined("nested"))
    }

    @Test
    fun `a lambda of an inline function belongs to it, not to the function the lambda is passed to`() {
        assertEquals(listOf(site("each", "fun each")), inlined("filtered"))
        assertEquals(listOf(site("scoped", "fun scoped")), inlined("positive"))
    }

    @Test
    fun `code the caller wrote has no inlined site`() {
        assertEquals(listOf(null), inlined("own"))
    }
}
