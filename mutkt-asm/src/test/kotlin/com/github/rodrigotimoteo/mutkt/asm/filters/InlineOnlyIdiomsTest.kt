package com.github.rodrigotimoteo.mutkt.asm.filters

import com.github.rodrigotimoteo.mutkt.asm.Operator
import com.github.rodrigotimoteo.mutkt.asm.discover
import com.github.rodrigotimoteo.mutkt.asm.operators.ConditionalsBoundaryOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.NegateConditionalsOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.NonVoidMethodCallsOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.NullSafetyOperator
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

// A method that calls one @InlineOnly function keeps the sites of the code around the call and drops those of the
// function's copied body.
class InlineOnlyIdiomsTest {
    private val file =
        compileKotlin(
            """
            fun str(s: String): Int { if (s.isNotEmpty()) return 1; return 2 }
            fun strEmpty(s: String): Boolean = s.isEmpty()
            fun chars(s: CharSequence): Boolean = s.isNotEmpty()
            fun list(l: List<Int>): Int { if (l.isNotEmpty()) return 1; return 2 }
            fun map(m: Map<String, Int>): Boolean = m.isNotEmpty()
            fun nullOrEmpty(s: String?): Boolean = s.isNullOrEmpty()
            fun nullOrBlank(l: List<Int>?): Boolean = l.isNullOrEmpty()
            fun blank(s: String?): Boolean = s.isNullOrBlank()
            fun notBlank(s: String): Boolean = s.isNotBlank()
            fun catching(x: () -> Int) { runCatching { x() }.getOrNull() }
            fun catchingValue(x: () -> Int): Int? = runCatching { x() }.getOrNull()
            fun catchingElse(x: () -> Int): Int = runCatching { x() }.getOrElse { 3 }
            fun orDefault(x: () -> Int): Int = runCatching { x() }.getOrDefault(3)
            fun orElse(l: List<Int>, i: Int): Int = l.getOrElse(i) { -1 }
            fun taking(x: Int): Int? = x.takeIf { it > 2 }
            fun takingUnless(x: Int): Int? = x.takeUnless { it > 2 }
            fun ifEmptyList(l: List<Int>): List<Int> = l.ifEmpty { listOf(1) }
            fun ifEmptyString(s: String): String = s.ifEmpty { "x" }
            fun ifBlankString(s: String): String = s.ifBlank { "x" }
            fun code(c: Int): Char = Char(c)
            """.trimIndent(),
        ).getValue("SourceKt")

    private val inspected: List<Operator> =
        listOf(
            NegateConditionalsOperator,
            ConditionalsBoundaryOperator,
            NullSafetyOperator,
            NonVoidMethodCallsOperator,
        )

    // The boxing kotlinc adds around a lambda's value is not what these tests are about.
    private fun sites(method: String) =
        inspected
            .flatMap { op -> discover(file, op).filter { it.methodName == method }.map { it.description } }
            .filterNot { "Integer.valueOf" in it || "Number.intValue" in it }

    @Test
    fun `isNotEmpty and isEmpty on a string, a char sequence, a collection and a map leave no site`() {
        listOf("strEmpty", "chars", "map", "notBlank").forEach { assertEquals(emptyList<String>(), sites(it), it) }
    }

    // The `if` on the result is the user's own condition.
    @Test
    fun `the if on the result of isNotEmpty stays`() {
        assertEquals(listOf("ifeq -> ifne"), sites("str"))
        assertEquals(listOf("ifeq -> ifne"), sites("list"))
    }

    @Test
    fun `isNullOrEmpty and isNullOrBlank leave no site`() {
        listOf("nullOrEmpty", "nullOrBlank", "blank").forEach { assertEquals(emptyList<String>(), sites(it), it) }
    }

    @Test
    fun `getOrNull, getOrElse and getOrDefault of a Result keep only the lambda's code`() {
        listOf("catching", "catchingValue", "catchingElse", "orDefault").forEach { name ->
            assertEquals(emptyList<String>(), sites(name).filterNot { "Function0.invoke" in it }, name)
        }
    }

    @Test
    fun `getOrElse of a list leaves no site`() {
        assertEquals(emptyList<String>(), sites("orElse"))
    }

    @Test
    fun `takeIf and takeUnless keep the lambda's comparison and not the test of its result`() {
        val lambda = listOf("if_icmple -> if_icmpgt", "if_icmple -> if_icmplt")

        assertEquals(lambda, sites("taking"))
        assertEquals(lambda, sites("takingUnless"))
    }

    @Test
    fun `ifEmpty and ifBlank leave no site`() {
        listOf("ifEmptyList", "ifEmptyString", "ifBlankString").forEach {
            assertEquals(emptyList<String>(), sites(it).filterNot { d -> "listOf" in d }, it)
        }
    }

    @Test
    fun `Char(Int) leaves no site`() {
        assertEquals(emptyList<String>(), sites("code"))
    }
}
