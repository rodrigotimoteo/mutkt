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

private val SOURCE =
    """
    interface Port { fun send(a: Long, b: Double, c: Int) }
    class Recorder : Port {
        var sum = 0L
        override fun send(a: Long, b: Double, c: Int) { sum += a + b.toLong() + c }
    }
    class Holder(val port: Port)

    fun viaInterface(): Long { val r = Recorder(); val p: Port = r; p.send(10L, 2.5, 3); return r.sum }
    fun viaJavaInterface(): Int { var n = 0; val r = Runnable { n++ }; r.run(); return n }
    fun viaField(): Long { val r = Recorder(); Holder(r).port.send(1L, 1.0, 1); return r.sum }
    fun resultUsed(): Int { val l = ArrayList<Int>(); val added = l.add(1); return if (added) l.size else -1 }
    fun construct(): Int = StringBuilder().length
    """.trimIndent()

class VoidMethodCallsShapesTest {
    private val classes = compileKotlin(SOURCE)
    private val noLookup: Hierarchy = { null }
    private val bytes = classes.getValue("SourceKt")

    private fun sites(method: String) = discover(bytes, VoidMethodCallsOperator).filter { it.methodName == method }

    private fun mutantRun(method: String): Pair<Any?, Any?> {
        val changed = classes + ("SourceKt" to mutate(bytes, VoidMethodCallsOperator, sites(method).single(), noLookup))
        val problems =
            StringWriter().also {
                CheckClassAdapter.verify(
                    ClassReader(changed.getValue("SourceKt")),
                    false,
                    PrintWriter(it),
                )
            }
        assertEquals("", problems.toString(), method)
        return loadAndInvoke(classes, "SourceKt", method) to loadAndInvoke(changed, "SourceKt", method)
    }

    @Test
    fun `an interface call with wide arguments is removed and the stack stays valid`() {
        assertEquals(15L to 0L, mutantRun("viaInterface"))
        assertEquals(3L to 0L, mutantRun("viaField"))
    }

    @Test
    fun `a call of a Java interface method is removed`() {
        assertEquals(1 to 0, mutantRun("viaJavaInterface"))
    }

    @Test
    fun `a call whose result is used or a constructor is not a site`() {
        assertEquals(emptyList<Any>(), sites("resultUsed"))
        assertEquals(emptyList<Any>(), sites("construct"))
    }

    @Test
    fun `only the void call of a suspend function is a site, not the suspend call`() {
        // The state machine class cannot be verified without a loader, so this stays a discovery check.
        val suspending =
            compileKotlin(
                "suspend fun sus(): String = \"x\"\nsuspend fun caller(r: Runnable): Int { r.run(); sus(); return 1 }",
            )
        val found =
            discover(suspending.getValue("SourceKt"), VoidMethodCallsOperator).filter {
                it.methodName ==
                    "caller"
            }

        assertEquals(listOf("remove call Runnable.run"), found.map { it.description })
    }
}
