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
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.util.CheckClassAdapter
import java.io.PrintWriter
import java.io.StringWriter
import java.time.Duration

private val SOURCE =
    """
    @file:OptIn(kotlinx.coroutines.FlowPreview::class)

    import kotlinx.coroutines.*
    import kotlinx.coroutines.flow.*
    import kotlin.time.Duration.Companion.milliseconds

    val seen = mutableListOf<Int>()

    fun src(): Flow<Int> = flowOf(1, 1, 2, 3, 3)

    fun takeIt(f: Flow<Int>) = f.take(2)
    fun dropIt(f: Flow<Int>) = f.drop(2)
    fun distinct(f: Flow<Int>) = f.distinctUntilChanged()
    fun distinctBy(f: Flow<Int>) = f.distinctUntilChanged { a, b -> a % 2 == b % 2 }
    fun each(f: Flow<Int>) = f.onEach { seen.add(it) }
    fun debounceLong(f: Flow<Int>) = f.debounce(10L)
    fun debounceSelector(f: Flow<Int>) = f.debounce { 10L }
    fun debounceDuration(f: Flow<Int>) = f.debounce(10.milliseconds)
    fun debounceDurationSelector(f: Flow<Int>) = f.debounce { 10.milliseconds }
    fun sampleLong(f: Flow<Int>) = f.sample(10L)
    fun sampleDuration(f: Flow<Int>) = f.sample(10.milliseconds)
    fun onState(f: StateFlow<Int>) = f.take(1)
    fun chain(f: Flow<Int>) = f.take(5).drop(1).distinctUntilChanged()

    fun mixed(f: Flow<Int>) = f.take(1).flatMapConcat { flowOf(it) }

    fun conflated(f: Flow<Int>) = f.conflate()
    fun buffered(f: Flow<Int>) = f.buffer()
    fun bufferedSize(f: Flow<Int>) = f.buffer(3)
    fun bufferedFull(f: Flow<Int>) = f.buffer(3, kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST)
    fun filtered(f: Flow<Int>) = f.filter { it > 1 }.filterNot { it > 2 }
    fun whiles(f: Flow<Int>) = f.takeWhile { it < 3 }.dropWhile { it < 2 }
    fun distinctKey(f: Flow<Int>) = f.distinctUntilChangedBy { it % 2 }

    fun runTake() = runBlocking { takeIt(src()).toList() }
    fun runDrop() = runBlocking { dropIt(src()).toList() }
    fun runDistinct() = runBlocking { distinct(src()).toList() }
    fun runDistinctBy() = runBlocking { distinctBy(src()).toList() }
    fun runEach(): List<Int> = runBlocking { seen.clear(); each(src()).take(2).toList(); seen.toList() }
    fun runDebounce() = runBlocking { debounceLong(src()).toList() }
    fun runChain() = runBlocking { chain(flowOf(1, 2, 2, 3, 3, 4)).toList() }
    fun runState() = runBlocking { onState(MutableStateFlow(7)).first() }

    // Same names on other receivers: not the library calls.
    class Fake {
        fun take(n: Int) = n
        fun drop(n: Int) = n
        fun onEach(f: (Int) -> Unit) = f(1)
    }
    fun lookalike(): Int = Fake().take(1) + Fake().drop(2)
    fun lookalikeList(): List<Int> = listOf(1, 2, 3).take(2).drop(1)
    fun lookalikeSequence(): List<Int> = sequenceOf(1, 2, 3).take(2).drop(1).toList()
    fun lookalikeEach(): List<Int> = listOf(1, 2).onEach { }
    """.trimIndent()

private const val FILE = "SourceKt"

class FlowRemovalTest {
    private val classes = compileKotlin(SOURCE, inheritClassPath = true)
    private val noLookup: Hierarchy = { null }
    private val loader = IsolatedClasses(classes).type(FILE).classLoader

    // The return family has its own test; the fixtures' Flow-returning methods would add a site to every list here.
    private fun sites(method: String) =
        discover(classes.getValue(FILE), FlowOperator)
            .filter { it.methodName == method && !it.description.startsWith("areturn") }

    private fun mutant(
        method: String,
        ordinal: Int = 0,
    ): Map<String, ByteArray> {
        val found = sites(method).single { it.ordinal == ordinal }
        val bytes = mutate(classes.getValue(FILE), FlowOperator, found, noLookup)
        val log = StringWriter().also { CheckClassAdapter.verify(ClassReader(bytes), loader, false, PrintWriter(it)) }
        assertEquals("", log.toString(), "$found produced an invalid class")
        return classes + (FILE to bytes)
    }

    private fun run(
        loaded: Map<String, ByteArray>,
        method: String,
    ): Any? =
        assertTimeoutPreemptively(
            Duration.ofSeconds(30),
            ThrowingSupplier { loadAndInvoke(loaded, FILE, method) },
        )

    private fun flowCalls(
        loaded: Map<String, ByteArray>,
        method: String,
    ) = ClassNode()
        .also { ClassReader(loaded.getValue(FILE)).accept(it, 0) }
        .methods
        .single { it.name == method }
        .instructions
        .filterIsInstance<MethodInsnNode>()
        .filter { it.owner.endsWith("FlowKt") }
        .map { it.name }

    @Test
    fun `take is removed and the whole flow is emitted`() {
        assertEquals(listOf("FlowKt.take removed"), sites("takeIt").map { it.description })
        assertEquals(listOf(1, 1), run(classes, "runTake"))
        assertEquals(listOf(1, 1, 2, 3, 3), run(mutant("takeIt"), "runTake"))
    }

    @Test
    fun `drop is removed and the first values stay`() {
        assertEquals(listOf(2, 3, 3), run(classes, "runDrop"))
        assertEquals(listOf(1, 1, 2, 3, 3), run(mutant("dropIt"), "runDrop"))
    }

    @Test
    fun `distinctUntilChanged is removed with and without a comparator`() {
        assertEquals(listOf(1, 2, 3), run(classes, "runDistinct"))
        assertEquals(listOf(1, 1, 2, 3, 3), run(mutant("distinct"), "runDistinct"))
        assertEquals(listOf(1, 2, 3), run(classes, "runDistinctBy"))
        assertEquals(listOf(1, 1, 2, 3, 3), run(mutant("distinctBy"), "runDistinctBy"))
    }

    @Test
    fun `onEach is removed and its lambda no longer runs`() {
        assertEquals(listOf(1, 1), run(classes, "runEach"))
        assertEquals(emptyList<Int>(), run(mutant("each"), "runEach"))
    }

    @Test
    fun `debounce with a long pops two slots and keeps every value`() {
        assertEquals(listOf("debounce"), flowCalls(classes, "debounceLong"))
        assertEquals(emptyList<String>(), flowCalls(mutant("debounceLong"), "debounceLong"))
        assertEquals(listOf(1, 1, 2, 3, 3), run(mutant("debounceLong"), "runDebounce"))
    }

    @Test
    fun `the other debounce and sample overloads are removed and verified`() {
        listOf(
            "debounceSelector",
            "debounceDuration",
            "debounceDurationSelector",
            "sampleLong",
            "sampleDuration",
        ).forEach {
            assertEquals(1, flowCalls(classes, it).size, it)
            assertEquals(emptyList<String>(), flowCalls(mutant(it), it), it)
        }
        assertEquals(listOf("FlowKt.debounce removed"), sites("debounceDuration").map { it.description })
        assertEquals(listOf("FlowKt.sample removed"), sites("sampleDuration").map { it.description })
    }

    @Test
    fun `chained calls are separate ordinals`() {
        assertEquals(listOf(0, 1, 2), sites("chain").map { it.ordinal })
        assertEquals(listOf(2, 3), run(classes, "runChain"))
        assertEquals(listOf(2, 3, 4), run(mutant("chain", 0), "runChain"))
        assertEquals(listOf("drop", "distinctUntilChanged"), flowCalls(mutant("chain", 0), "chain"))
        assertEquals(listOf(1, 2, 3), run(mutant("chain", 1), "runChain"))
        assertEquals(listOf("take", "distinctUntilChanged"), flowCalls(mutant("chain", 1), "chain"))
        assertEquals(listOf(2, 2, 3, 3), run(mutant("chain", 2), "runChain"))
    }

    @Test
    fun `a swap and a removal in one method are ordinals in instruction order`() {
        assertEquals(
            listOf("FlowKt.take removed", "FlowKt.flatMapConcat -> flatMapLatest"),
            sites("mixed").map { it.description },
        )
        assertEquals(listOf(0, 1), sites("mixed").map { it.ordinal })
        assertEquals(listOf("flatMapConcat"), flowCalls(mutant("mixed", 0), "mixed"))
        assertEquals(listOf("take", "flatMapLatest"), flowCalls(mutant("mixed", 1), "mixed"))
    }

    @Test
    fun `a StateFlow receiver verifies once the call is gone`() {
        assertEquals(7, run(mutant("onState"), "runState"))
    }

    @Test
    fun `conflate, buffer, filters, takeWhile and distinctUntilChangedBy are not sites`() {
        val names = listOf("conflated", "buffered", "bufferedSize", "bufferedFull", "filtered", "whiles", "distinctKey")
        assertEquals(emptyList<Any>(), names.flatMap { sites(it) })
    }

    @Test
    fun `take, drop and onEach of other receivers are not sites`() {
        val names = listOf("lookalike", "lookalikeList", "lookalikeSequence", "lookalikeEach")
        assertEquals(emptyList<Any>(), names.flatMap { sites(it) })
    }
}
