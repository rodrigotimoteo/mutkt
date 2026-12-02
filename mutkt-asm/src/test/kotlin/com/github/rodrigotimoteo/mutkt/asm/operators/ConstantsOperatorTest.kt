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

// No string templates: they would need escaping inside this raw string.
private val SOURCE =
    """
    var field = 0
    var longField = 0L
    var flagField = false

    fun small(a: Int) = a + 5
    fun minusOne(a: Int) = a * -1
    fun byte(a: Int) = a - 100
    fun short(a: Int) = a + 1000
    fun large(a: Int) = a + 100000
    fun zero(a: Int) = a + 0
    fun edge(a: Int) = a + 127
    fun edgeShort(a: Int) = a + 32767
    fun edgeMin(a: Int) = a + 2147483647
    fun long1(a: Long) = a + 1L
    fun long0(a: Long) = a - 0L
    fun longBig(a: Long) = a - 5000000000L
    fun hours() = java.util.concurrent.TimeUnit.HOURS.toMillis(2L)
    fun sub(s: String) = s.substring(1, 3)
    fun stored(a: Int): Int { field = a + 7; return field }
    fun storedLong(): Long { longField = 9L; return longField }
    fun local(a: Int): Int { var n = 10; n += a; return n }
    fun counter(a: Int): Int { var count = 0; count += a; return count }
    fun greater(a: Int) = a > 5
    fun atLeast(a: Int) = a >= 5
    fun less(a: Int) = a < 5
    fun atMost(a: Int) = a <= 5
    fun equal(a: Int) = a == 5
    fun other(a: Int) = a != 5
    fun reversed(a: Int) = 5 < a
    fun longGreater(a: Long) = a > 5L
    fun longEqual(a: Long) = a == 5L
    fun viaIf(c: Boolean, a: Int): Int = a + if (c) 3 else 8
    fun returned(a: Int): Int { if (a > 100) return 42; return 7 }
    fun overload(a: Int) = a + 2
    fun overload(a: Long) = a + 2L
    fun overInt() = overload(3)
    fun overLong() = overload(3L)
    fun lambda(xs: List<Int>) = xs.map { it + 3 }.sum()
    fun lambdaOf(a: Int) = lambda(listOf(a, 1))
    fun fin(a: Int): Int { try { field = a } finally { field += 3 }; return field }

    class Box(val v: Int) {
        fun grow() = v + 4
        class Inner { fun twice(a: Int) = a * 2 }
    }
    fun grown(a: Int) = Box(a).grow()
    fun innerTwice(a: Int) = Box.Inner().twice(a)

    suspend fun leaf(a: Int): Int = a + 1
    suspend fun twice(a: Int): Int = leaf(a) + leaf(a + 1)

    fun yes() = true
    fun no(): Boolean = false
    fun twoArgs(f: Boolean, n: Int): Int = n
    fun callTwo() = twoArgs(true, 3)
    fun setFlag() { flagField = true }
    fun localFlag(a: Int): String { var done = false; if (a > 3) done = true; return done.toString() }
    fun sized() = IntArray(5).size
    fun indexed(a: IntArray) = a[0] + a[1]
    fun masked(a: Int) = (a and 255) or (a shl 3) xor (a ushr 2)
    fun char(sb: StringBuilder) = sb.append('x').toString()
    fun text(a: Int) = "n=" + a
    fun pick(n: Int) = when (n) { 1 -> "a"; 2 -> "b"; else -> "c" }
    fun isPositive(a: Int) = a > 0
    fun doubles(a: Double) = a + 2.0
    """.trimIndent()

class ConstantsOperatorTest {
    private val classes = compileKotlin(SOURCE)
    private val noLookup: Hierarchy = { null }
    private val loader = IsolatedClasses(classes).type("SourceKt").classLoader

    private fun sites(
        method: String,
        cls: String = "SourceKt",
    ) = discover(classes.getValue(cls), ConstantsOperator).filter { it.methodName == method }

    private fun descriptions(method: String) = sites(method).map { it.description }

    private fun mutant(
        method: String,
        description: String,
        cls: String = "SourceKt",
        descriptor: String? = null,
    ): Map<String, ByteArray> {
        val found =
            sites(method, cls).single {
                it.description == description &&
                    (descriptor == null || it.descriptor == descriptor)
            }
        val bytes = mutate(classes.getValue(cls), ConstantsOperator, found, noLookup)
        assertEquals("", verify(bytes), "$found produced an invalid class")
        return classes + (cls to bytes)
    }

    private fun verify(bytes: ByteArray) =
        StringWriter().also { CheckClassAdapter.verify(ClassReader(bytes), loader, false, PrintWriter(it)) }.toString()

    private fun call(
        loaded: Map<String, ByteArray>,
        method: String,
        vararg args: Any,
    ) = loadAndInvoke(loaded, "SourceKt", method, *args)

    // The original's result, then the result of each mutant named by [changes].
    private fun results(
        method: String,
        vararg args: Any,
        changes: List<String>,
    ) = listOf(call(classes, method, *args)) + changes.map { call(mutant(method, it), method, *args) }

    @Test
    fun `an int constant shifts up and down in every encoding`() {
        assertEquals(listOf(15, 16, 14), results("small", 10, changes = listOf("5 -> 6", "5 -> 4")))
        assertEquals(listOf(-10, 0, -20), results("minusOne", 10, changes = listOf("-1 -> 0", "-1 -> -2")))
        assertEquals(listOf(-90, -91, -89), results("byte", 10, changes = listOf("100 -> 101", "100 -> 99")))
        assertEquals(listOf(1010, 1011, 1009), results("short", 10, changes = listOf("1000 -> 1001", "1000 -> 999")))
        assertEquals(
            listOf(100010, 100011, 100009),
            results("large", 10, changes = listOf("100000 -> 100001", "100000 -> 99999")),
        )
        assertEquals(listOf(10, 11, 9), results("zero", 10, changes = listOf("0 -> 1", "0 -> -1")))
    }

    @Test
    fun `a constant moved across an encoding boundary is re-encoded`() {
        assertEquals(listOf(137, 138, 136), results("edge", 10, changes = listOf("127 -> 128", "127 -> 126")))
        assertEquals(
            listOf(32777, 32778, 32776),
            results("edgeShort", 10, changes = listOf("32767 -> 32768", "32767 -> 32766")),
        )
        assertEquals(
            listOf(Int.MAX_VALUE + 10, Int.MIN_VALUE + 10, Int.MAX_VALUE - 1 + 10),
            results("edgeMin", 10, changes = listOf("2147483647 -> -2147483648", "2147483647 -> 2147483646")),
        )
    }

    @Test
    fun `a long constant shifts up and down in every encoding`() {
        assertEquals(listOf(11L, 12L, 10L), results("long1", 10L, changes = listOf("1L -> 2L", "1L -> 0L")))
        assertEquals(listOf(10L, 9L, 11L), results("long0", 10L, changes = listOf("0L -> 1L", "0L -> -1L")))
        assertEquals(
            listOf(-4999999990L, -4999999991L, -4999999989L),
            results("longBig", 10L, changes = listOf("5000000000L -> 5000000001L", "5000000000L -> 4999999999L")),
        )
    }

    @Test
    fun `call arguments are sites, each constant with its own ordinals`() {
        assertEquals(listOf(7200000L, 10800000L, 3600000L), results("hours", changes = listOf("2L -> 3L", "2L -> 1L")))
        assertEquals(listOf("1 -> 2", "1 -> 0", "3 -> 4", "3 -> 2"), descriptions("sub"))
        assertEquals(listOf(0, 1, 2, 3), sites("sub").map { it.ordinal })
        assertEquals(
            listOf("bc", "c", "abc", "bcd", "b"),
            results("sub", "abcdef", changes = listOf("1 -> 2", "1 -> 0", "3 -> 4", "3 -> 2")),
        )
    }

    @Test
    fun `stored and returned constants are sites, a zero stored to an int local too`() {
        assertEquals(listOf(11, 12, 10), results("stored", 4, changes = listOf("7 -> 8", "7 -> 6")))
        assertEquals(listOf(9L, 10L, 8L), results("storedLong", changes = listOf("9L -> 10L", "9L -> 8L")))
        assertEquals(listOf(11, 12, 10), results("local", 1, changes = listOf("10 -> 11", "10 -> 9")))
        assertEquals(listOf(5, 6, 4), results("counter", 5, changes = listOf("0 -> 1", "0 -> -1")))
        assertEquals(listOf("100 -> 101", "42 -> 43", "42 -> 41", "7 -> 8", "7 -> 6"), descriptions("returned"))
        assertEquals(listOf(7, 8, 6), results("returned", 1, changes = listOf("7 -> 8", "7 -> 6")))
    }

    @Test
    fun `a constant compared directly gives only the shift that is not a boundary mutant`() {
        assertEquals(listOf("5 -> 6"), descriptions("greater"))
        assertEquals(listOf(true, false), results("greater", 6, changes = listOf("5 -> 6")))
        assertEquals(listOf("5 -> 4"), descriptions("atLeast"))
        assertEquals(listOf(false, true), results("atLeast", 4, changes = listOf("5 -> 4")))
        assertEquals(listOf("5 -> 4"), descriptions("less"))
        assertEquals(listOf(true, false), results("less", 4, changes = listOf("5 -> 4")))
        assertEquals(listOf("5 -> 6"), descriptions("atMost"))
        assertEquals(listOf(false, true), results("atMost", 6, changes = listOf("5 -> 6")))
        assertEquals(listOf("5L -> 6L"), descriptions("longGreater"))
        assertEquals(listOf(true, false), results("longGreater", 6L, changes = listOf("5L -> 6L")))
    }

    @Test
    fun `an equality, or a constant on the left, gives both shifts`() {
        assertEquals(listOf("5 -> 6", "5 -> 4"), descriptions("equal"))
        assertEquals(listOf(true, false, false), results("equal", 5, changes = listOf("5 -> 6", "5 -> 4")))
        assertEquals(listOf("5 -> 6", "5 -> 4"), descriptions("other"))
        assertEquals(listOf("5 -> 6", "5 -> 4"), descriptions("reversed"))
        assertEquals(listOf("5L -> 6L", "5L -> 4L"), descriptions("longEqual"))
        assertEquals(listOf(true, false, false), results("longEqual", 5L, changes = listOf("5L -> 6L", "5L -> 4L")))
    }

    @Test
    fun `the arms of an if expression are each a site`() {
        assertEquals(listOf("3 -> 4", "3 -> 2", "8 -> 9", "8 -> 7"), descriptions("viaIf"))
        assertEquals(listOf(9, 10, 8), results("viaIf", false, 1, changes = listOf("8 -> 9", "8 -> 7")))
        assertEquals(listOf(4, 5, 3), results("viaIf", true, 1, changes = listOf("3 -> 4", "3 -> 2")))
    }

    @Test
    fun `overloads are told apart by descriptor`() {
        assertEquals(listOf("(I)I", "(I)I", "(J)J", "(J)J"), sites("overload").map { it.descriptor })
        val intChanged = mutant("overload", "2 -> 3", descriptor = "(I)I")
        val longChanged = mutant("overload", "2L -> 3L", descriptor = "(J)J")

        assertEquals(listOf<Any>(5, 5L), listOf("overInt", "overLong").map { call(classes, it) })
        assertEquals(listOf<Any>(6, 5L), listOf("overInt", "overLong").map { call(intChanged, it) })
        assertEquals(listOf<Any>(5, 6L), listOf("overInt", "overLong").map { call(longChanged, it) })
    }

    @Test
    fun `lambda bodies, instance and nested class methods are sites`() {
        assertEquals(listOf("3 -> 4", "3 -> 2"), descriptions("lambda"))
        assertEquals(
            listOf(9, 11),
            listOf(call(classes, "lambdaOf", 2), call(mutant("lambda", "3 -> 4"), "lambdaOf", 2)),
        )
        assertEquals(listOf(8, 9), listOf(call(classes, "grown", 4), call(mutant("grow", "4 -> 5", "Box"), "grown", 4)))
        assertEquals(
            listOf(8, 12),
            listOf(call(classes, "innerTwice", 4), call(mutant("twice", "2 -> 3", "Box\$Inner"), "innerTwice", 4)),
        )
    }

    @Test
    fun `the copies of a finally body change together`() {
        assertEquals(listOf("3 -> 4", "3 -> 2"), descriptions("fin"))
        assertEquals(listOf(4, 5, 3), results("fin", 1, changes = listOf("3 -> 4", "3 -> 2")))
    }

    @Test
    fun `a suspend function's state machine label is not a site`() {
        assertEquals(listOf("1 -> 2", "1 -> 0"), descriptions("leaf"))
        assertEquals(listOf("1 -> 2", "1 -> 0"), descriptions("twice"))
        sites("twice").forEach { mutant("twice", it.description) }
    }

    @Test
    fun `booleans keep their constants, and only the numeric argument beside one is a site`() {
        assertEquals(listOf("3 -> 4", "3 -> 2"), descriptions("callTwo"))
        assertEquals(listOf("3 -> 4"), descriptions("localFlag"))
        assertEquals(emptyList<String>(), listOf("yes", "no", "setFlag", "twoArgs").flatMap(::descriptions))
    }

    @Test
    fun `array sizes and indexes, masks and shifts, chars, text, switch keys and other types are not sites`() {
        val none = listOf("sized", "indexed", "masked", "char", "text", "pick", "isPositive", "doubles")

        assertEquals(emptyList<String>(), none.flatMap(::descriptions))
    }
}
