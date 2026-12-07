package com.github.rodrigotimoteo.mutkt.asm.filters

import com.github.rodrigotimoteo.mutkt.asm.Operator
import com.github.rodrigotimoteo.mutkt.asm.discover
import com.github.rodrigotimoteo.mutkt.asm.operators.NegateConditionalsOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.NonVoidMethodCallsOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.NullSafetyOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.StringsOperator
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

// What stays a site in a method that calls one @InlineOnly looping function with a lambda: the lambda's own sites, and
// whatever kotlinc copies outside the loop around the lambda. Each test lists all of it for one function.
class InlineOnlyLoopsTest {
    private val file =
        compileKotlin(
            """
            fun viaFind(l: List<String>, n: Int) = l.find { it.length > n }
            fun viaFindLast(l: List<String>, n: Int) = l.findLast { it.length > n }
            fun viaFirstNotNullOf(l: List<String>, n: Int) = l.firstNotNullOf { if (it.length > n) it else null }
            fun viaFirstNotNullOfOrNull(l: List<String>, n: Int) = l.firstNotNullOfOrNull { if (it.length > n) it else null }
            fun viaMaxOf(l: List<String>, n: Int) = l.maxOf { if (it.length > n) 1 else 0 }
            fun viaMinOf(l: List<String>, n: Int) = l.minOf { if (it.length > n) 1 else 0 }
            fun viaMaxOfComparable(l: List<String>, n: Int) = l.maxOf { if (it.length > n) "a" else "b" }
            fun viaSumOf(l: List<String>, n: Int) = l.sumOf { if (it.length > n) 1 else 0 }
            fun viaRepeat(n: Int) = repeat(n) { if (it > 2) println(it) }
            fun beside(l: List<Int>, ys: List<Int>): Int {
                var s = 0
                for (y in ys) { if (y > 1) s += y }
                return s + (l.minOfOrNull { it * 2 } ?: 0)
            }
            """.trimIndent(),
        ).getValue("SourceKt")

    private val inspected: List<Operator> =
        listOf(NegateConditionalsOperator, NonVoidMethodCallsOperator, NullSafetyOperator, StringsOperator)

    private fun stays(method: String) =
        inspected.flatMap { op ->
            discover(file, op)
                .filter {
                    it.methodName == method
                }.map { "${op.javaClass.simpleName.removeSuffix("Operator")} ${it.description}" }
        }

    private companion object {
        const val LAMBDA = "NegateConditionals if_icmple -> if_icmpgt"
        const val LENGTH = "NonVoidMethodCalls replace call with default: String.length"
    }

    @Test
    fun `find, repeat and sumOf keep only the lambda`() {
        assertEquals(listOf(LAMBDA, LENGTH), stays("viaFind"))
        assertEquals(listOf(LAMBDA), stays("viaRepeat"))
        assertEquals(listOf(LAMBDA, LENGTH), stays("viaSumOf"))
    }

    // findLast walks a listIterator(size): both calls come before the loop and are not its iterator() preamble.
    @Test
    fun `findLast keeps the size and listIterator calls`() {
        assertEquals(
            listOf(
                LAMBDA,
                "NonVoidMethodCalls replace call with default: List.size",
                "NonVoidMethodCalls replace call with default: List.listIterator",
                LENGTH,
            ),
            stays("viaFindLast"),
        )
    }

    @Test
    fun `firstNotNullOfOrNull keeps only the lambda`() {
        assertEquals(listOf(LAMBDA, LENGTH), stays("viaFirstNotNullOfOrNull"))
    }

    // After the loop, firstNotNullOf throws when the function found nothing: the null test and the message stay.
    @Test
    fun `firstNotNullOf keeps the lambda and the check of its result`() {
        assertEquals(
            listOf(
                LAMBDA,
                LENGTH,
                "NullSafety ifnonnull -> ifnull",
                "Strings \"No element of the collection w...\" -> \"\"",
            ),
            stays("viaFirstNotNullOf"),
        )
    }

    // They test hasNext() once and call the lambda on the first element before the loop, so what stays is the
    // iterator(), hasNext() and next() calls and the hasNext() test before it, and the lambda's two copies.
    @Test
    fun `maxOf and minOf keep the code before the loop and both copies of the lambda`() {
        val before =
            listOf(
                "NegateConditionals ifne -> ifeq",
                LAMBDA,
                LAMBDA,
                "NonVoidMethodCalls replace call with default: Iterable.iterator",
                "NonVoidMethodCalls replace call with default: Iterator.hasNext",
                "NonVoidMethodCalls replace call with default: Iterator.next",
                LENGTH,
                LENGTH,
            )

        assertEquals(before, stays("viaMaxOf"))
        assertEquals(before, stays("viaMinOf"))
    }

    // minOfOrNull and maxOfOrNull are not in the list: a loop of the project beside one is not touched.
    @Test
    fun `a loop of the project beside minOfOrNull keeps its sites`() {
        val kept = stays("beside")

        assertEquals(
            listOf("NegateConditionals if_icmple -> if_icmpgt"),
            kept.filter { it.startsWith("NegateConditionals if_icmp") },
        )
        assertEquals(
            listOf("NegateConditionals ifeq -> ifne", "NegateConditionals ifeq -> ifne"),
            kept.filter { it.startsWith("NegateConditionals ifeq") },
        )
    }

    @Test
    fun `maxOf over a Comparable selector keeps the same`() {
        assertEquals(
            listOf("NegateConditionals ifne -> ifeq", LAMBDA, LAMBDA),
            stays("viaMaxOfComparable").filter { it.startsWith("NegateConditionals") },
        )
    }
}
