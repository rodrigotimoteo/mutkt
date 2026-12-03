package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.asm.filters.FUNCTION_MARKER
import com.github.rodrigotimoteo.mutkt.asm.operators.ArithmeticOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.NegateConditionalsOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.NonVoidMethodCallsOperator
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class LibraryInlineSitesTest {
    private val file =
        compileKotlin(
            """
            fun orElse(l: List<Int>, i: Int): Int = l.getOrElse(i) { -1 }
            fun req(x: Int): Int { require(x > 0); return x }
            fun co(x: Int): Int = x.coerceIn(0, 10)
            fun le(x: Int?): Int = x?.let { it + 1 } ?: 0
            fun fst(l: List<Int>): Int = l.first { it > 2 }
            inline fun own(x: Int): Int = if (x > 5) x * 2 else x
            fun useOwn(x: Int): Int = own(x) + 1
            """.trimIndent(),
        ).getValue("SourceKt")

    private fun sites(
        op: Operator,
        method: String,
    ) = discover(file, op).filter { it.methodName == method }.map { it.line to it.description }

    @Test
    fun `a marked library inline body keeps only the comparison of the user's lambda`() {
        assertEquals(listOf(5 to "if_icmple -> if_icmpgt"), sites(NegateConditionalsOperator, "fst"))
    }

    @Test
    fun `a user lambda passed to an inline-only function stays a site`() {
        assertEquals(listOf(4 to "iadd -> isub"), sites(ArithmeticOperator, "le"))
    }

    @Test
    fun `a copy of the project's own inline function is a site at the function's line, the function itself is not`() {
        assertEquals(listOf(6 to "if_icmple -> if_icmpgt"), sites(NegateConditionalsOperator, "useOwn"))
        assertEquals(listOf(6 to "imul -> idiv", 7 to "iadd -> isub"), sites(ArithmeticOperator, "useOwn"))
        assertEquals(false, discover(file, ArithmeticOperator).any { it.methodName == "own" })
    }

    @Test
    fun `a library function that is not inline is a call the user wrote`() {
        val calls = sites(NonVoidMethodCallsOperator, "co").map { it.second }

        assertEquals(listOf("replace call with default: RangesKt.coerceIn"), calls)
    }

    // Documented limit: kotlinc copies an @InlineOnly body (getOrElse, require, check, let, takeIf) with the
    // caller's line numbers, no SMAP range and no $i$f$ marker, so its tests cannot be told from the user's.
    @Test
    fun `inline-only library bodies carry no marker, so their tests stay sites on the caller's line`() {
        val markers = parse(file).methods.flatMap { it.localVariables.orEmpty() }.map { it.name }

        assertEquals(listOf("\$i\$f\$first"), markers.filter { it.startsWith(FUNCTION_MARKER) && "own" !in it })
        assertEquals(
            listOf(1 to "if_icmpgt -> if_icmple", 1 to "if_icmpge -> if_icmplt", 1 to "ifeq -> ifne"),
            sites(NegateConditionalsOperator, "orElse"),
        )
        assertEquals(listOf(2 to "ifle -> ifgt", 2 to "ifne -> ifeq"), sites(NegateConditionalsOperator, "req"))
    }
}
