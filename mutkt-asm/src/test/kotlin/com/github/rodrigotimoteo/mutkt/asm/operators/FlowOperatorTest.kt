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

// Every inner flow waits: a flatMapLatest cancels all but the last one, and a merge emits in the order the waits end
// (innerRev ends the last value first), where a concat keeps the order of the source.
private val SOURCE =
    """
    @file:OptIn(kotlinx.coroutines.FlowPreview::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)

    import kotlinx.coroutines.*
    import kotlinx.coroutines.flow.*

    fun inner(v: Int): Flow<Int> = flow { delay(500); emit(v) }
    fun innerRev(v: Int): Flow<Int> = flow { delay((4 - v) * 200L); emit(v) }
    fun upTo(n: Int): Flow<Int> = (1..n).asFlow()

    // The calls sit in suspend functions: in a runBlocking lambda they would be in the lambda's class.
    suspend fun concat(n: Int): List<Int> = upTo(n).flatMapConcat { inner(it) }.toList()
    suspend fun latest(n: Int): List<Int> = upTo(n).flatMapLatest { inner(it) }.toList()
    suspend fun merge(n: Int): List<Int> = upTo(n).flatMapMerge(4) { innerRev(it) }.toList()
    suspend fun mergeDefault(n: Int): List<Int> = upTo(n).flatMapMerge { innerRev(it) }.toList()
    suspend fun both(n: Int): List<List<Int>> =
        listOf(upTo(n).flatMapConcat { innerRev(it) }.toList(), upTo(n).flatMapMerge(4) { innerRev(it) }.toList())
    suspend fun mapped(n: Int): List<Int> = upTo(n).mapLatest { it * 2 }.toList()
    suspend fun collected(n: Int): Int { var s = 0; upTo(n).collect { s += it }; return s }
    suspend fun latestCollected(n: Int): Int { var s = 0; upTo(n).collectLatest { s += it }; return s }

    fun runConcat(n: Int) = runBlocking { concat(n) }
    fun runMerge(n: Int) = runBlocking { merge(n) }
    fun runBoth(n: Int) = runBlocking { both(n) }
    fun runHolder(n: Int) = runBlocking { Holder().run(n) }

    // Same names on other receivers: not the library calls.
    class Fake { fun flatMapConcat(f: (Int) -> Int) = f(1) }
    fun lookalike(): Int = Fake().flatMapConcat { it + 1 }
    fun <T, R> List<T>.flatMapLatest(f: (T) -> R): List<R> = map(f)
    fun lookalikeExtension(): List<Int> = listOf(1, 2).flatMapLatest { it * 2 }

    class Holder {
        suspend fun run(n: Int): List<Int> = (1..n).asFlow().flatMapConcat { flow { delay(500); emit(it) } }.toList()
    }
    """.trimIndent()

private const val FILE = "SourceKt"

class FlowOperatorTest {
    private val classes = compileKotlin(SOURCE, inheritClassPath = true)
    private val noLookup: Hierarchy = { null }
    private val loader = IsolatedClasses(classes).type(FILE).classLoader

    private fun sites(
        method: String,
        cls: String = FILE,
    ) = discover(classes.getValue(cls), FlowOperator)
        // The return family has its own test; the fixtures' Flow-returning methods would add a site to every list here.
        .filter { it.methodName == method && !it.description.startsWith("areturn") }

    private fun mutant(
        method: String,
        ordinal: Int = 0,
        cls: String = FILE,
    ): Map<String, ByteArray> {
        val found = sites(method, cls).single { it.ordinal == ordinal }
        val bytes = mutate(classes.getValue(cls), FlowOperator, found, noLookup)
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
    fun `flatMapConcat becomes flatMapLatest and cancels the earlier inner flows`() {
        assertEquals(listOf("FlowKt.flatMapConcat -> flatMapLatest"), sites("concat").map { it.description })
        assertEquals(listOf(1, 2, 3), run(classes, "runConcat", 3))
        assertEquals(listOf(3), run(mutant("concat"), "runConcat", 3))
    }

    @Test
    fun `flatMapMerge with a concurrency becomes flatMapConcat and drops the int`() {
        assertEquals(listOf("FlowKt.flatMapMerge -> flatMapConcat"), sites("merge").map { it.description })
        assertEquals(listOf(3, 2, 1), run(classes, "runMerge", 3))
        assertEquals(listOf(1, 2, 3), run(mutant("merge"), "runMerge", 3))
    }

    @Test
    fun `flatMapLatest is inlined by kotlinc, leaving no call to swap`() {
        assertEquals(emptyList<Any>(), sites("latest"))
    }

    @Test
    fun `flatMapMerge with the default concurrency goes through a bridge and is not a site`() {
        assertEquals(emptyList<Any>(), sites("mergeDefault"))
    }

    @Test
    fun `chained calls are separate ordinals`() {
        assertEquals(listOf(0, 1), sites("both").map { it.ordinal })
        assertEquals(listOf(listOf(1, 2, 3), listOf(3, 2, 1)), run(classes, "runBoth", 3))
        assertEquals(listOf(listOf(3), listOf(3, 2, 1)), run(mutant("both", 0), "runBoth", 3))
        assertEquals(listOf(listOf(1, 2, 3), listOf(1, 2, 3)), run(mutant("both", 1), "runBoth", 3))
    }

    @Test
    fun `a call in an instance method is a site`() {
        assertEquals(listOf(1, 2, 3), run(classes, "runHolder", 3))
        assertEquals(listOf(3), run(mutant("run", cls = "Holder"), "runHolder", 3))
    }

    @Test
    fun `other flow calls and lookalikes are not sites`() {
        val names = listOf("mapped", "collected", "latestCollected", "lookalike", "lookalikeExtension", "inner")
        assertEquals(emptyList<Any>(), names.flatMap { sites(it) })
    }
}
