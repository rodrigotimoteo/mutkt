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
    import kotlinx.coroutines.*
    import kotlinx.coroutines.flow.*

    fun numbers(): Flow<Int> = flowOf(1, 2, 3)
    fun branch(b: Boolean): Flow<Int> {
        if (b) return flowOf(1)
        return flowOf(2, 3)
    }
    fun built(): Flow<Int> = flow { emit(1) }
    fun nullable(f: Flow<Int>?): Flow<Int>? = f
    fun nothing(): Flow<Int>? = null
    fun alreadyEmpty(): Flow<Int> = emptyFlow()
    fun emptyOrNot(b: Boolean): Flow<Int> = if (b) emptyFlow() else flowOf(1)

    fun state(): StateFlow<Int> = MutableStateFlow(1)
    fun shared(): SharedFlow<Int> = MutableSharedFlow()
    fun mutableState(): MutableStateFlow<Int> = MutableStateFlow(1)
    fun mutableShared(): MutableSharedFlow<Int> = MutableSharedFlow()
    suspend fun suspended(): Flow<Int> = flowOf(1)
    fun listOfFlow(): List<Flow<Int>> = listOf(flowOf(1))
    fun lambda(): (Int) -> Flow<Int> = { flowOf(it) }
    fun transformed(f: Flow<Int>): Flow<Int> = f.flatMapConcat { flowOf(it) }

    class Holder(val source: Flow<Int>) {
        private val backing: Flow<Int> = flowOf(4)
        val events: Flow<Int> get() = backing
        val stored: Flow<Int> = flowOf(5)
        val forwarded: Flow<Int> get() = source
        fun own(): Flow<Int> = flowOf(6)
    }

    fun runNumbers() = runBlocking { numbers().toList() }
    fun runBranch(b: Boolean) = runBlocking { branch(b).toList() }
    fun runBuilt() = runBlocking { built().toList() }
    fun runNullable() = runBlocking { nullable(flowOf(1))?.toList() }
    fun runLambda() = runBlocking { lambda()(7).toList() }
    fun runTransformed() = runBlocking { transformed(flowOf(1, 2)).toList() }
    fun runEvents() = runBlocking { Holder(flowOf(0)).events.toList() }
    fun runForwarded() = runBlocking { Holder(flowOf(0)).forwarded.toList() }
    fun runOwn() = runBlocking { Holder(flowOf(0)).own().toList() }
    """.trimIndent()

// A class named Flow in the default package has the descriptor `LFlow;`, not the coroutines one.
private val LOOKALIKE =
    """
    class Flow(val n: Int)
    fun make(): Flow = Flow(1)
    fun runMake() = make().n
    """.trimIndent()

private const val FILE = "SourceKt"
private const val EMPTY = "areturn -> emptyFlow()"

class FlowReturnTest {
    private val classes = compileKotlin(SOURCE, inheritClassPath = true)
    private val noLookup: Hierarchy = { null }
    private val loader = IsolatedClasses(classes).type(FILE).classLoader

    private fun sites(
        method: String,
        cls: String = FILE,
        from: Map<String, ByteArray> = classes,
    ) = discover(from.getValue(cls), FlowOperator).filter { it.methodName == method }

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
    ) = loadAndInvoke(loaded, FILE, method, *args)

    @Test
    fun `a method returning Flow returns emptyFlow and collects nothing`() {
        assertEquals(listOf(EMPTY), sites("numbers").map { it.description })
        assertEquals(listOf(1, 2, 3), run(classes, "runNumbers"))
        assertEquals(emptyList<Int>(), run(mutant("numbers"), "runNumbers"))
    }

    @Test
    fun `each return of a method is its own ordinal`() {
        assertEquals(listOf(0, 1), sites("branch").map { it.ordinal })
        assertEquals(emptyList<Int>(), run(mutant("branch", 0), "runBranch", true))
        assertEquals(listOf(2, 3), run(mutant("branch", 0), "runBranch", false))
        assertEquals(listOf(1), run(mutant("branch", 1), "runBranch", true))
        assertEquals(emptyList<Int>(), run(mutant("branch", 1), "runBranch", false))
    }

    @Test
    fun `a flow builder method is a site and its lambda body is not`() {
        assertEquals(listOf(EMPTY), sites("built").map { it.description })
        assertEquals(emptyList<Int>(), run(mutant("built"), "runBuilt"))
        val generated = classes.keys.filter { it.startsWith("SourceKt\$built") }
        assertEquals(emptyList<Any>(), generated.flatMap { sites("invoke", it) })
    }

    @Test
    fun `a lambda returning Flow is a site, a suspend lambda returning Flow is not`() {
        val lambdas = discover(classes.getValue(FILE), FlowOperator).map { it.methodName }.filter { "lambda" in it }
        assertEquals(listOf("lambda\$lambda\$0"), lambdas)
        assertEquals(listOf(7), run(classes, "runLambda"))
        assertEquals(emptyList<Int>(), run(mutant("lambda\$lambda\$0"), "runLambda"))
        assertEquals(listOf(1, 2), run(classes, "runTransformed"))
    }

    @Test
    fun `a nullable Flow return is a site`() {
        assertEquals(listOf(EMPTY), sites("nullable").map { it.description })
        assertEquals(emptyList<Int>(), run(mutant("nullable"), "runNullable"))
    }

    @Test
    fun `a returned null is noise and not a site`() {
        assertEquals(emptyList<Any>(), sites("nothing"))
    }

    @Test
    fun `a returned emptyFlow is equivalent and not a site`() {
        assertEquals(emptyList<Any>(), sites("alreadyEmpty"))
    }

    @Test
    fun `a conditional emptyFlow still leaves the other return a site`() {
        assertEquals(listOf(EMPTY), sites("emptyOrNot").map { it.description })
    }

    @Test
    fun `StateFlow, SharedFlow, their mutable forms, suspend and other types are not sites`() {
        val names =
            listOf("state", "shared", "mutableState", "mutableShared", "suspended", "listOfFlow", "lambda")
        assertEquals(emptyList<Any>(), names.flatMap { sites(it) })
    }

    @Test
    fun `a class named Flow in another package has another descriptor and is not a site`() {
        val other = compileKotlin(LOOKALIKE)
        assertEquals(1, loadAndInvoke(other, FILE, "runMake"))
        assertEquals(emptyList<Any>(), sites("make", FILE, other))
    }

    @Test
    fun `a flow returned after a flatMapConcat keeps the call sites in instruction order`() {
        assertEquals(
            listOf("FlowKt.flatMapConcat -> flatMapLatest", EMPTY),
            sites("transformed").map { it.description },
        )
        assertEquals(listOf(1, 2), run(classes, "runTransformed"))
        assertEquals(emptyList<Int>(), run(mutant("transformed", 1), "runTransformed"))
        assertEquals(listOf(1, 2), run(mutant("transformed", 0), "runTransformed"))
    }

    @Test
    fun `a getter that forwards another field is the user's code and a site`() {
        assertEquals(listOf(EMPTY), sites("getEvents", "Holder").map { it.description })
        assertEquals(listOf(EMPTY), sites("getForwarded", "Holder").map { it.description })
        assertEquals(listOf(4), run(classes, "runEvents"))
        assertEquals(emptyList<Int>(), run(mutant("getEvents", cls = "Holder"), "runEvents"))
        assertEquals(emptyList<Int>(), run(mutant("getForwarded", cls = "Holder"), "runForwarded"))
    }

    @Test
    fun `the getter of the property's own field and constructors are not sites`() {
        assertEquals(emptyList<Any>(), sites("getStored", "Holder"))
        assertEquals(emptyList<Any>(), sites("<init>", "Holder"))
        assertEquals(emptyList<Int>(), run(mutant("own", cls = "Holder"), "runOwn"))
    }
}
