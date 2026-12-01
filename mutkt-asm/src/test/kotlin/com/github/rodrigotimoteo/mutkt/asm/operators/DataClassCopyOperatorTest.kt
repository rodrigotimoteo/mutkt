package com.github.rodrigotimoteo.mutkt.asm.operators

import com.github.rodrigotimoteo.mutkt.asm.Hierarchy
import com.github.rodrigotimoteo.mutkt.asm.discover
import com.github.rodrigotimoteo.mutkt.asm.mutate
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import com.github.rodrigotimoteo.mutkt.testing.loadAndInvoke
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.objectweb.asm.ClassReader
import org.objectweb.asm.util.CheckClassAdapter
import java.io.PrintWriter
import java.io.StringWriter

private const val DATA_CLASSES =
    """
    data class Point(val x: Int, val y: Int) {
        fun shifted() = copy(x = x + 1).x
    }
    data class Wide(val a: Long, val b: Double, val c: String)
    data class Cart(val item: String, val quantity: Int)
    data class Box(var v: Int)
    @JvmInline value class Id(val v: Int)
    data class Tagged(val id: Id, val n: Int)
    class Counter { var n = 0; fun next() = ++n }
    """

private const val CALLERS =
    """
    class Mover { fun move(p: Point) = p.copy(x = 1).x }
    class Plain(val v: Int) { fun copy(v: Int): Plain = Plain(v) }
    class Other { fun copy(x: Int): Int = x }

    fun viaMover(a: Int) = Mover().move(Point(a, a))
    fun viaMember(a: Int) = Point(a, a).shifted()
    fun explicit(a: Int) = Point(a, a).copy(7, 8).x
    fun defaulted(a: Int) = Point(a, a).copy(y = 3).y
    fun chained(a: Int): Int {
        val p = Point(a, a).copy(x = 1).copy(y = 2)
        return p.x * 10 + p.y
    }
    fun wide(a: Long) = Wide(a, 1.5, "s").copy(b = 2.5).b
    fun wideAll(a: Long) = Wide(a, 1.5, "s").copy(a + 1, 2.5, "t").a
    fun withQuantity(item: String) = Cart(item, 1).copy(quantity = 2)
    fun counted(a: Int): Int {
        val c = Counter()
        val p = Point(a, a).copy(x = c.next())
        return c.n * 100 + p.x
    }
    fun nullable(a: Int): Int {
        val p: Point? = if (a > 0) Point(a, a) else null
        return p?.copy(x = 9)?.x ?: -1
    }
    fun aliased(a: Int): Int {
        val b = Box(a)
        val c = b.copy()
        c.v = 9
        return b.v
    }
    fun plain(a: Int) = Plain(a).copy(a + 1).v
    fun ordinary(a: Int) = Other().copy(a)
    fun mangled(a: Int) = Tagged(Id(a), a).copy(n = 2).n
    fun noCopy(a: Int) = Point(a, a).x
    """

private val AFTER = compileKotlin((CALLERS + DATA_CLASSES).trimIndent())
private val BEFORE = compileKotlin((DATA_CLASSES + CALLERS).trimIndent())

class DataClassCopyOperatorTest {
    private val classes = AFTER
    private val noLookup: Hierarchy = { null }

    private fun sites(
        method: String,
        className: String = "SourceKt",
        from: Map<String, ByteArray> = classes,
    ) = discover(from.getValue(className), DataClassCopyOperator).filter { it.methodName == method }

    private fun mutant(
        method: String,
        ordinal: Int = 0,
        className: String = "SourceKt",
        checked: Boolean = true,
    ): Map<String, ByteArray> {
        val found = sites(method, className).single { it.ordinal == ordinal }
        val bytes = mutate(classes.getValue(className), DataClassCopyOperator, found, noLookup)
        if (checked) assertEquals("", verify(bytes), "$method#$ordinal produced an invalid class")
        return classes + (className to bytes)
    }

    private fun verify(bytes: ByteArray) =
        StringWriter().also { CheckClassAdapter.verify(ClassReader(bytes), false, PrintWriter(it)) }.toString()

    private fun original(
        method: String,
        vararg args: Any?,
    ) = loadAndInvoke(classes, "SourceKt", method, *args)

    private fun run(
        method: String,
        vararg args: Any?,
        ordinal: Int = 0,
    ) = loadAndInvoke(mutant(method, ordinal), "SourceKt", method, *args)

    private fun Any.read(getter: String) = javaClass.getMethod(getter).invoke(this)

    @Test
    fun `an explicit copy call returns its receiver unchanged`() {
        assertEquals("replace copy with its receiver: Point.copy", sites("explicit").single().description)
        assertEquals(7, original("explicit", 1))
        assertEquals(1, run("explicit", 1))
    }

    @Test
    fun `a copy with defaulted arguments goes through copy default`() {
        assertEquals("replace copy with its receiver: Point.copy\$default", sites("defaulted").single().description)
        assertEquals(3, original("defaulted", 1))
        assertEquals(1, run("defaulted", 1))
    }

    // The mutant models an omitted state update: only an assertion on the field the copy changes detects it.
    @Test
    fun `an assertion on an unchanged field survives and one on the changed field kills`() {
        val before = original("withQuantity", "book")!!
        val after = run("withQuantity", "book")!!
        assertEquals(before.read("getItem"), after.read("getItem"))
        assertEquals(2, before.read("getQuantity"))
        assertEquals(1, after.read("getQuantity"))
    }

    @Test
    fun `arguments are still evaluated, so their side effects happen`() {
        assertEquals(101, original("counted", 5))
        assertEquals(105, run("counted", 5))
    }

    @Test
    fun `chained copies are separate sites in order, each dropping only its own update`() {
        assertEquals(listOf(0, 1), sites("chained").map { it.ordinal })
        assertEquals(12, original("chained", 5))
        assertEquals(52, run("chained", 5, ordinal = 0))
        assertEquals(15, run("chained", 5, ordinal = 1))
    }

    @Test
    fun `long and double arguments are popped as two slots`() {
        assertEquals(2.5, original("wide", 1L))
        assertEquals(1.5, run("wide", 1L))
        assertEquals(2L, original("wideAll", 1L))
        assertEquals(1L, run("wideAll", 1L))
    }

    @Test
    fun `a copy on a nullable receiver keeps the null branch`() {
        assertEquals(listOf(9, -1), listOf(original("nullable", 1), original("nullable", 0)))
        assertEquals(listOf(1, -1), listOf(run("nullable", 1), run("nullable", 0)))
    }

    // copy() with every argument defaulted is equal to its receiver; only identity tells the mutant apart.
    @Test
    fun `a copy without arguments shares the receiver, so writes to it reach the original`() {
        assertEquals(1, sites("aliased").size)
        assertEquals(4, original("aliased", 4))
        assertEquals(9, run("aliased", 4))
    }

    @Test
    fun `a copy inside the data class itself is a site`() {
        assertEquals(1, sites("shifted", "Point").size)
        assertEquals(2, original("viaMember", 1))
        assertEquals(1, loadAndInvoke(mutant("shifted", className = "Point"), "SourceKt", "viaMember", 1))
    }

    @Test
    fun `a copy called from another class is a site`() {
        assertEquals(1, sites("move", "Mover").size)
        assertEquals(1, original("viaMover", 4))
        // CheckClassAdapter cannot resolve Point from Mover without a loader; loading links the class instead, so the
        // JVM verifier checks the mutant.
        assertEquals(4, loadAndInvoke(mutant("move", className = "Mover", checked = false), "SourceKt", "viaMover", 4))
    }

    @Test
    fun `declaration order of the data class does not change the sites`() {
        fun summary(from: Map<String, ByteArray>) =
            from.keys.sorted().associateWith { name ->
                discover(from.getValue(name), DataClassCopyOperator).map { it.methodName + it.ordinal }
            }

        assertEquals(summary(AFTER), summary(BEFORE))
        assertEquals(1, summary(BEFORE).getValue("Mover").size)
    }

    @Test
    fun `ordinary methods named copy that do not return their owner are not sites`() {
        assertEquals(emptyList<Any>(), sites("ordinary") + sites("noCopy"))
    }

    // A value class parameter mangles the name to copy-<hash>, so the call is not recognised.
    @Test
    fun `a mangled copy of a value class property is not a site`() {
        assertEquals(emptyList<Any>(), sites("mangled"))
        val others =
            discover(classes.getValue("SourceKt"), NonVoidMethodCallsOperator).filter { it.methodName == "mangled" }
        assertEquals(1, others.count { it.description.contains("Tagged.copy-") })
    }

    // Known limit: without class context a same-shaped copy method of a non-data class is a site.
    @Test
    fun `a non-data class copy returning its own type has the same shape and is a site`() {
        assertEquals(1, sites("plain").size)
        assertEquals(2, original("plain", 1))
        assertEquals(1, run("plain", 1))
    }
}
