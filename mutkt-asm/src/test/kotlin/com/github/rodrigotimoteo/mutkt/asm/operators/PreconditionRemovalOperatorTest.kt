package com.github.rodrigotimoteo.mutkt.asm.operators

import com.github.rodrigotimoteo.mutkt.asm.Hierarchy
import com.github.rodrigotimoteo.mutkt.asm.discover
import com.github.rodrigotimoteo.mutkt.asm.mutate
import com.github.rodrigotimoteo.mutkt.testing.IsolatedClasses
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import com.github.rodrigotimoteo.mutkt.testing.loadAndInvoke
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.objectweb.asm.ClassReader
import org.objectweb.asm.util.CheckClassAdapter
import java.io.PrintWriter
import java.io.StringWriter

private val SOURCE =
    """
    fun req(x: Int): Int { require(x > 0); return x * 2 }
    fun reqMsg(x: Int): Int { require(x > 0) { "x=" + x }; return x * 2 }
    fun chk(x: Int): Int { check(x > 0); return x * 2 }
    fun chkMsg(x: Int): Int { check(x > 0) { "bad" }; return x * 2 }
    fun reqFlag(b: Boolean): Int { require(b); return 1 }
    fun nn(s: String?): String = requireNotNull(s)
    fun nnLength(s: String?): Int = requireNotNull(s) { "null" }.length
    fun cnn(s: String?): String = checkNotNull(s)
    fun cnnMsg(s: String?): String = checkNotNull(s) { "missing" }
    fun all(x: Int, s: String?): Int { require(x > 0); check(x < 10); requireNotNull(s); return x }
    fun wide(a: Long, d: Double): Long { require(a > 0L && d > 0.0); return a }
    fun over(x: Int): Int { require(x > 0); return 1 }
    fun over(x: Long): Int { check(x > 0L); return 2 }
    fun overInt(x: Int) = over(x)
    fun overLong(x: Long) = over(x)
    fun twice(x: Int): Int { if (x > 100) { require(x < 200) }; require(x > 0); return x }
    fun multi(x: Int): Int {
        require(
            x > 0,
        ) {
            "x=" + x
        }
        return x
    }
    fun lambda(xs: List<Int>): Int = xs.sumOf { require(it > 0); it }
    fun lambdaOf(a: Int) = lambda(listOf(a, 1))
    fun boxed(x: Int): Int = Box(1).also { it.set(x) }.get()
    fun inner(x: Int) = Outer.Inner().check(x)

    class Box(private var v: Int) {
        fun set(x: Int) { require(x >= 0) { "negative" }; v = x }
        fun get() = v
    }
    class Outer { class Inner { fun check(x: Int): Int { check(x != 0); return x } } }

    fun userThrow(x: Int) { if (x < 0) throw IllegalArgumentException("neg") }
    fun userSameMessage(x: Int) { if (x < 0) throw IllegalStateException("Check failed.") }
    fun userError(x: Int) { if (x < 0) error("neg") }
    fun userToString(x: Int, m: Any) { if (x < 0) throw IllegalArgumentException(m.toString()) }
    fun elvisError(s: String?): String = s ?: error("none")
    fun elvisThrow(s: String?): String = s ?: throw IllegalStateException("none")
    fun branchy(x: Int) { require(x > 0) { "bad " + (if (x == 0) "zero" else "negative") } }
    fun noGuard(): Nothing = throw IllegalArgumentException("always")
    """.trimIndent()

class PreconditionRemovalOperatorTest {
    private val classes = compileKotlin(SOURCE)
    private val noLookup: Hierarchy = { null }
    private val loader = IsolatedClasses(classes).type("SourceKt").classLoader

    private fun sites(
        method: String,
        cls: String = "SourceKt",
    ) = discover(classes.getValue(cls), PreconditionRemovalOperator).filter { it.methodName == method }

    private fun mutant(
        method: String,
        cls: String = "SourceKt",
        descriptor: String? = null,
        ordinal: Int = 0,
    ): Map<String, ByteArray> {
        val found =
            sites(method, cls).single { it.ordinal == ordinal && (descriptor == null || it.descriptor == descriptor) }
        val bytes = mutate(classes.getValue(cls), PreconditionRemovalOperator, found, noLookup)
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

    @Test
    fun `require and check are removed, with or without a message lambda`() {
        val kinds = mapOf("req" to "require", "reqMsg" to "require", "chk" to "check", "chkMsg" to "check")
        kinds.forEach { (method, kind) ->
            val thrown =
                if (kind ==
                    "require"
                ) {
                    IllegalArgumentException::class.java
                } else {
                    IllegalStateException::class.java
                }
            assertEquals(listOf("remove precondition: $kind"), sites(method).map { it.description })
            assertThrows(thrown) { call(classes, method, -1) }
            assertEquals(-2, call(mutant(method), method, -1), method)
            assertEquals(4, call(mutant(method), method, 2), method)
        }
        assertEquals(1, call(mutant("reqFlag"), "reqFlag", false))
    }

    @Test
    fun `requireNotNull and checkNotNull still produce their value`() {
        assertEquals("abc", call(mutant("nn"), "nn", "abc"))
        assertNull(call(mutant("nn"), "nn", null))
        assertNull(call(mutant("cnn"), "cnn", null))
        assertNull(call(mutant("cnnMsg"), "cnnMsg", null))
        assertEquals(listOf("remove precondition: requireNotNull"), sites("nn").map { it.description })
        assertEquals(listOf("remove precondition: checkNotNull"), sites("cnn").map { it.description })
        assertThrows(IllegalArgumentException::class.java) { call(classes, "nn", null) }
        assertThrows(IllegalStateException::class.java) { call(classes, "cnn", null) }
        assertThrows(NullPointerException::class.java) { call(mutant("nnLength"), "nnLength", null) }
        assertEquals(3, call(mutant("nnLength"), "nnLength", "abc"))
    }

    @Test
    fun `each precondition of a method is its own ordinal`() {
        assertEquals(
            listOf("require", "check", "requireNotNull").map { "remove precondition: $it" },
            sites("all").map { it.description },
        )
        assertThrows(IllegalArgumentException::class.java) { call(classes, "all", 0, "s") }
        assertEquals(0, call(mutant("all", ordinal = 0), "all", 0, "s"))
        assertThrows(IllegalStateException::class.java) { call(mutant("all", ordinal = 0), "all", 50, "s") }
        assertEquals(50, call(mutant("all", ordinal = 1), "all", 50, "s"))
        assertThrows(IllegalArgumentException::class.java) { call(mutant("all", ordinal = 1), "all", 5, null) }
        assertEquals(5, call(mutant("all", ordinal = 2), "all", 5, null))
    }

    @Test
    fun `a condition with long and double operands is removed whole`() {
        assertThrows(IllegalArgumentException::class.java) { call(classes, "wide", 3L, -1.0) }
        assertEquals(3L, call(mutant("wide"), "wide", 3L, -1.0))
        assertEquals(0L, call(mutant("wide"), "wide", 0L, 1.0))
    }

    @Test
    fun `overloads are told apart by descriptor`() {
        assertEquals(listOf("(I)I", "(J)I"), sites("over").map { it.descriptor })
        val intChanged = mutant("over", descriptor = "(I)I")
        val longChanged = mutant("over", descriptor = "(J)I")

        assertEquals(1, call(intChanged, "overInt", -1))
        assertThrows(IllegalStateException::class.java) { call(intChanged, "overLong", -1L) }
        assertEquals(2, call(longChanged, "overLong", -1L))
        assertThrows(IllegalArgumentException::class.java) { call(longChanged, "overInt", -1) }
    }

    @Test
    fun `a nested precondition and two in one method are separate sites`() {
        assertEquals(2, sites("twice").size)
        assertThrows(IllegalArgumentException::class.java) { call(classes, "twice", 500) }
        assertEquals(500, call(mutant("twice", ordinal = 0), "twice", 500))
        assertThrows(IllegalArgumentException::class.java) { call(mutant("twice", ordinal = 0), "twice", -1) }
        assertEquals(-1, call(mutant("twice", ordinal = 1), "twice", -1))
    }

    @Test
    fun `the site is on the line of the call, also when the call spans lines`() {
        val call = SOURCE.lines().indexOfFirst { it.trim() == "require(" } + 1

        assertEquals(listOf(call), sites("multi").map { it.line })
        assertEquals(-3, call(mutant("multi"), "multi", -3))
    }

    @Test
    fun `an inlined lambda body, an instance method and a nested class are sites`() {
        assertEquals(2, call(classes, "lambdaOf", 1))
        assertThrows(IllegalArgumentException::class.java) { call(classes, "lambdaOf", -1) }
        assertEquals(0, call(mutant("lambda"), "lambdaOf", -1))
        assertThrows(IllegalArgumentException::class.java) { call(classes, "boxed", -1) }
        assertEquals(-1, call(mutant("set", "Box"), "boxed", -1))
        assertThrows(IllegalStateException::class.java) { call(classes, "inner", 0) }
        assertEquals(0, call(mutant("check", "Outer\$Inner"), "inner", 0))
    }

    @Test
    fun `a hand-written throw, error(), an elvis throw and a message with a branch are not sites`() {
        val none =
            listOf("userThrow", "userError", "userToString", "elvisError", "elvisThrow", "branchy", "noGuard")
        assertEquals(emptyList<Any>(), none.flatMap { sites(it) })
    }

    // The stdlib's own default message is the only mark of a literal-message check(Boolean), so a guard that
    // spells it out compiles to the same code.
    @Test
    fun `a hand-written guard with a stdlib default message has the same bytecode`() {
        assertEquals(listOf("remove precondition: check"), sites("userSameMessage").map { it.description })
        assertNull(call(mutant("userSameMessage"), "userSameMessage", -1))
    }
}
