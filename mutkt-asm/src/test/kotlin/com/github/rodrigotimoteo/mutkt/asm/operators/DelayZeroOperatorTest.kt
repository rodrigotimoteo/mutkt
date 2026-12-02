package com.github.rodrigotimoteo.mutkt.asm.operators

import com.github.rodrigotimoteo.mutkt.asm.Hierarchy
import com.github.rodrigotimoteo.mutkt.asm.discover
import com.github.rodrigotimoteo.mutkt.asm.mutate
import com.github.rodrigotimoteo.mutkt.testing.IsolatedClasses
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import com.github.rodrigotimoteo.mutkt.testing.loadAndInvoke
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTimeoutPreemptively
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.function.ThrowingSupplier
import org.objectweb.asm.ClassReader
import org.objectweb.asm.util.CheckClassAdapter
import java.io.PrintWriter
import java.io.StringWriter
import java.time.Duration

// Delays long enough that an original would time the test out: only mutants are run on them.
private val SOURCE =
    """
    import kotlinx.coroutines.*
    import kotlin.time.Duration.Companion.hours

    var sink = 0

    suspend fun wait(ms: Long): Int { delay(ms); return 7 }
    fun runWait(ms: Long): Int = runBlocking { wait(ms) }

    suspend fun waitFixed(): Int { delay(1000000L); return 8 }
    fun runFixed(): Int = runBlocking { waitFixed() }

    suspend fun waitDuration(): Int { delay(10.hours); return 9 }
    fun runDuration(): Int = runBlocking { waitDuration() }

    suspend fun twoDelays(a: Long, b: Long): Int { delay(a); sink = 1; delay(b); return sink + 1 }
    fun runTwo(a: Long, b: Long): Int = runBlocking { twoDelays(a, b) }

    suspend fun noDelay(a: Int): Int = a + 1
    suspend fun inLoop(n: Int): Int { var total = 0; for (i in 0 until n) { delay(1000000L); total += i }; return total }
    fun runLoop(n: Int): Int = runBlocking { inLoop(n) }

    class Waiter {
        suspend fun hold(ms: Long): Long { delay(ms); return ms }
    }
    fun runHold(ms: Long): Long = runBlocking { Waiter().hold(ms) }
    """.trimIndent()

private const val FILE = "SourceKt"

class DelayZeroOperatorTest {
    private val classes = compileKotlin(SOURCE, inheritClassPath = true)
    private val noLookup: Hierarchy = { null }
    private val loader = IsolatedClasses(classes).type(FILE).classLoader

    private fun sites(
        method: String,
        cls: String = FILE,
    ) = discover(classes.getValue(cls), DelayZeroOperator).filter { it.methodName == method }

    private fun mutant(
        method: String,
        ordinal: Int = 0,
        cls: String = FILE,
    ): Map<String, ByteArray> {
        val found = sites(method, cls).single { it.ordinal == ordinal }
        val bytes = mutate(classes.getValue(cls), DelayZeroOperator, found, noLookup)
        val log = StringWriter().also { CheckClassAdapter.verify(ClassReader(bytes), loader, false, PrintWriter(it)) }
        assertEquals("", log.toString(), "$found produced an invalid class")
        return classes + (cls to bytes)
    }

    private fun run(
        loaded: Map<String, ByteArray>,
        method: String,
        vararg args: Any,
    ): Any? =
        assertTimeoutPreemptively(
            Duration.ofSeconds(30),
            ThrowingSupplier { loadAndInvoke(loaded, FILE, method, *args) },
        )

    @Test
    fun `a delay is a site and its mutant no longer waits`() {
        assertEquals(listOf("delay time -> 0"), sites("wait").map { it.description })
        assertEquals(7, run(classes, "runWait", 1L))
        assertEquals(7, run(mutant("wait"), "runWait", 1000000L))
    }

    @Test
    fun `a constant delay is a site`() {
        assertEquals(8, run(mutant("waitFixed"), "runFixed"))
    }

    @Test
    fun `a delay of a Duration is a site`() {
        assertEquals(1, sites("waitDuration").size)
        assertEquals(9, run(mutant("waitDuration"), "runDuration"))
    }

    @Test
    fun `each delay of a state machine is its own ordinal`() {
        assertEquals(listOf(0, 1), sites("twoDelays").map { it.ordinal })
        assertEquals(2, run(classes, "runTwo", 1L, 1L))
        assertEquals(2, run(mutant("twoDelays", 0), "runTwo", 0L, 1L))
        assertEquals(2, run(mutant("twoDelays", 1), "runTwo", 1L, 0L))
    }

    @Test
    fun `a delay in a loop is still reached on every pass`() {
        assertEquals(6, run(mutant("inLoop"), "runLoop", 4))
    }

    @Test
    fun `an instance method's delay is a site`() {
        assertEquals(5L, run(mutant("hold", cls = "Waiter"), "runHold", 5L))
    }

    @Test
    fun `calls that do not delay are not sites`() {
        assertEquals(emptyList<Any>(), sites("noDelay") + sites("runWait"))
    }
}
