package com.github.rodrigotimoteo.mutkt.asm.operators

import com.github.rodrigotimoteo.mutkt.asm.Hierarchy
import com.github.rodrigotimoteo.mutkt.asm.discover
import com.github.rodrigotimoteo.mutkt.asm.mutate
import com.github.rodrigotimoteo.mutkt.testing.IsolatedClasses
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import com.github.rodrigotimoteo.mutkt.testing.loadAndInvoke
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.objectweb.asm.ClassReader
import org.objectweb.asm.util.CheckClassAdapter
import java.io.PrintWriter
import java.io.StringWriter

private val SOURCE =
    """
    fun and2(a: Boolean, b: Boolean) = a && b
    fun or2(a: Boolean, b: Boolean) = a || b
    fun andIf(a: Int, b: Int): Int { if (a > 0 && b > 0) return 1; return 2 }
    fun orIf(a: Int, b: Int): Int { if (a > 0 || b > 0) return 1; return 2 }
    fun and3(a: Boolean, b: Boolean, c: Boolean) = a && b && c
    fun andOr(a: Boolean, b: Boolean, c: Boolean) = a && b || c
    fun orAnd(a: Boolean, b: Boolean, c: Boolean) = a || b && c
    fun groupedOr(a: Boolean, b: Boolean, c: Boolean) = (a || b) && c
    fun groupedAnd(a: Boolean, b: Boolean, c: Boolean) = a && (b || c)
    fun wide(a: Long, d: Double, s: String?) = a > 0L && d < 1.0 && s != null
    fun over(a: Int, b: Int) = a > 0 && b > 0
    fun over(a: Long, b: Long) = a > 0L || b > 0L
    fun overInt() = over(1, -1)
    fun overLong() = over(1L, -1L)
    fun never() = false
    fun call(a: Boolean) = a && never()
    fun lambda(xs: List<Int>) = xs.count { it > 0 && it < 10 }
    fun lambdaOf(a: Int) = lambda(listOf(a, 5))
    fun gate(a: Int, b: Int) = Gate().open(a, b)
    fun inner(a: Boolean, b: Boolean) = Outer.Inner().either(a, b)

    class Gate { fun open(a: Int, b: Int) = a > 0 && b > 0 }
    class Outer { class Inner { fun either(a: Boolean, b: Boolean) = a || b } }

    fun single(a: Int) = if (a > 0) 1 else 2
    fun sequential(a: Boolean, b: Boolean): Int { var n = 0; if (a) n++; if (b) n += 2; return n }
    fun elseIf(a: Boolean, b: Boolean) = if (a) 1 else if (b) 2 else 3
    fun inRange(n: Int) = n in 1..9
    fun listed(n: Int) = when (n) { 1, 2 -> "x"; else -> "y" }
    fun storing(a: Boolean, b: Boolean): Int { var n = 0; if (a && run { n++; b }) n += 5; return n }
    fun branching(a: Boolean, s: String?) = a && (s ?: "none").isNotEmpty()
    """.trimIndent()

private val CASES = (0 until 8).map { listOf(it and 1 != 0, it and 2 != 0, it and 4 != 0) }

class LogicalConnectivesOperatorTest {
    private val classes = compileKotlin(SOURCE)
    private val noLookup: Hierarchy = { null }
    private val loader = IsolatedClasses(classes).type("SourceKt").classLoader

    private fun sites(
        method: String,
        cls: String = "SourceKt",
    ) = discover(classes.getValue(cls), LogicalConnectivesOperator).filter { it.methodName == method }

    private fun mutant(
        method: String,
        cls: String = "SourceKt",
        descriptor: String? = null,
        ordinal: Int = 0,
    ): Map<String, ByteArray> {
        val found =
            sites(method, cls).single { it.ordinal == ordinal && (descriptor == null || it.descriptor == descriptor) }
        val bytes = mutate(classes.getValue(cls), LogicalConnectivesOperator, found, noLookup)
        assertEquals("", verify(bytes), "$found produced an invalid class")
        return classes + (cls to bytes)
    }

    private fun verify(bytes: ByteArray) =
        StringWriter().also { CheckClassAdapter.verify(ClassReader(bytes), loader, false, PrintWriter(it)) }.toString()

    private fun call(
        loaded: Map<String, ByteArray>,
        method: String,
        vararg args: Any?,
    ) = loadAndInvoke(loaded, "SourceKt", method, *args)

    // Every input of three booleans: the mutant must act as [expected] on all of them, the original as [original].
    private fun assertTruthTable(
        method: String,
        ordinal: Int,
        original: (Boolean, Boolean, Boolean) -> Boolean,
        expected: (Boolean, Boolean, Boolean) -> Boolean,
    ) {
        val changed = mutant(method, ordinal = ordinal)
        CASES.forEach { (a, b, c) ->
            assertEquals(original(a, b, c), call(classes, method, a, b, c), "$method($a, $b, $c)")
            assertEquals(expected(a, b, c), call(changed, method, a, b, c), "mutant $method($a, $b, $c)")
        }
    }

    @Test
    fun `a conjunction becomes a disjunction`() {
        assertEquals(listOf("replace && with ||"), sites("and2").map { it.description })
        assertEquals(false, call(classes, "and2", true, false))
        assertEquals(true, call(mutant("and2"), "and2", true, false))
        assertEquals(false, call(mutant("and2"), "and2", false, false))
    }

    @Test
    fun `a disjunction becomes a conjunction`() {
        assertEquals(listOf("replace || with &&"), sites("or2").map { it.description })
        assertEquals(true, call(classes, "or2", true, false))
        assertEquals(false, call(mutant("or2"), "or2", true, false))
        assertEquals(true, call(mutant("or2"), "or2", true, true))
    }

    @Test
    fun `integer comparisons in an if are sites`() {
        assertEquals(listOf(2, 1), listOf(call(classes, "andIf", 1, -1), call(mutant("andIf"), "andIf", 1, -1)))
        assertEquals(listOf(1, 2), listOf(call(classes, "orIf", 1, -1), call(mutant("orIf"), "orIf", 1, -1)))
    }

    @Test
    fun `each operator of a chain is its own ordinal`() {
        assertEquals(listOf("replace && with ||", "replace && with ||"), sites("and3").map { it.description })
        assertTruthTable("and3", 0, { a, b, c -> a && b && c }, { a, b, c -> (a || b) && c })
        assertTruthTable("and3", 1, { a, b, c -> a && b && c }, { a, b, c -> a && (b || c) })
    }

    @Test
    fun `mixed chains swap the pair of conditions the jumps join`() {
        assertEquals(listOf("replace || with &&"), sites("andOr").map { it.description })
        assertTruthTable("andOr", 0, { a, b, c -> a && b || c }, { a, b, c -> a || b || c })
        assertEquals(listOf("replace && with ||"), sites("orAnd").map { it.description })
        assertTruthTable("orAnd", 0, { a, b, c -> a || b && c }, { a, b, c -> a || b || c })
    }

    @Test
    fun `a grouped operand pairs only the conditions inside the group`() {
        assertEquals(listOf("replace || with &&"), sites("groupedOr").map { it.description })
        assertTruthTable("groupedOr", 0, { a, b, c -> (a || b) && c }, { a, b, c -> a && b && c })
        assertEquals(listOf("replace || with &&"), sites("groupedAnd").map { it.description })
        assertTruthTable("groupedAnd", 0, { a, b, c -> a && (b || c) }, { a, b, c -> a && b && c })
    }

    @Test
    fun `long and double comparisons, null tests and calls are operands`() {
        assertEquals(2, sites("wide").size)
        assertEquals(false, call(classes, "wide", 1L, 5.0, "x"))
        assertEquals(true, call(mutant("wide", ordinal = 0), "wide", 1L, 5.0, "x"))
        assertEquals(true, call(mutant("wide", ordinal = 1), "wide", 1L, 5.0, "x"))
        assertEquals(false, call(mutant("wide", ordinal = 0), "wide", 1L, 5.0, null))
        assertEquals(false, call(classes, "call", true))
        assertEquals(true, call(mutant("call"), "call", true))
    }

    @Test
    fun `overloads are told apart by descriptor`() {
        assertEquals(listOf("(II)Z", "(JJ)Z"), sites("over").map { it.descriptor })
        val intChanged = mutant("over", descriptor = "(II)Z")
        val longChanged = mutant("over", descriptor = "(JJ)Z")

        assertEquals(listOf(false, true), listOf("overInt", "overLong").map { call(classes, it) })
        assertEquals(listOf(true, true), listOf("overInt", "overLong").map { call(intChanged, it) })
        assertEquals(listOf(false, false), listOf("overInt", "overLong").map { call(longChanged, it) })
    }

    @Test
    fun `a condition in an inlined lambda body, an instance method and a nested class are sites`() {
        assertEquals(1, call(classes, "lambdaOf", 20))
        assertEquals(2, call(mutant("lambda"), "lambdaOf", 20))
        assertEquals(false, call(classes, "gate", 1, -1))
        assertEquals(true, call(mutant("open", "Gate"), "gate", 1, -1))
        assertEquals(true, call(classes, "inner", true, false))
        assertEquals(false, call(mutant("either", "Outer\$Inner"), "inner", true, false))
    }

    @Test
    fun `a single condition, separate ifs, an else-if, a range, a multi-value when and stores are not sites`() {
        val none = listOf("single", "sequential", "elseIf", "inRange", "listed", "storing", "branching")
        assertEquals(emptyList<Any>(), none.flatMap { sites(it) })
    }
}
