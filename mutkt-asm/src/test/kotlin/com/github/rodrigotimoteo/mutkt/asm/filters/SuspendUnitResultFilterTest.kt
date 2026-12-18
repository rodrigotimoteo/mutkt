package com.github.rodrigotimoteo.mutkt.asm.filters

import com.github.rodrigotimoteo.mutkt.asm.Hierarchy
import com.github.rodrigotimoteo.mutkt.asm.discover
import com.github.rodrigotimoteo.mutkt.asm.mutate
import com.github.rodrigotimoteo.mutkt.asm.operators.NullReturnsOperator
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import com.github.rodrigotimoteo.mutkt.testing.loadAndInvoke
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

// `x?.let { unitFun() }` ends a lambda in `Unit` on one path and `null` on the other, the one shape of a Unit result
// null-returns cannot tell from a value.
class SuspendUnitResultFilterTest {
    private val classes =
        compileKotlin(
            """
            import kotlinx.coroutines.async
            import kotlinx.coroutines.runBlocking
            import kotlinx.coroutines.yield

            suspend fun unitFn() { yield() }
            fun sink(n: Int) {}

            fun unitOrNull(x: String?) = runBlocking { async { x?.let { unitFn() } }.await() }
            fun callOrNull(x: String?) = runBlocking { async { x?.let { sink(it.length) } }.await() }
            fun valueOrNull(x: String?) = runBlocking { async { x?.let { it.length } }.await() }
            fun textOrNull(x: String?) = runBlocking { async { if (x == null) null else "<" + x }.await() }
            fun unitOrText(x: String?) = runBlocking { async<Any?> { if (x == null) unitFn() else x }.await() }
            fun nested(x: String?, y: String?) = runBlocking { async { x?.let { y?.let { unitFn() } } }.await() }
            """.trimIndent(),
            inheritClassPath = true,
        )

    private val classpath: Hierarchy = { name ->
        classes[name] ?: ClassLoader.getSystemResourceAsStream("$name.class")?.use { it.readBytes() }
    }

    private fun lambda(declaration: String) =
        classes.keys.single { it.startsWith("SourceKt\$$declaration\$") && it.endsWith("\$1\$1") }

    private fun nullReturns(declaration: String) =
        discover(classes.getValue(lambda(declaration)), NullReturnsOperator, hierarchy = classpath)
            .filter { it.methodName == "invokeSuspend" }

    @Test
    fun `a lambda that ends in Unit or null has no null-returns site`() {
        assertEquals(listOf("ARETURN"), SuspendUnitResultFilter.noiseIn(classes, lambda("unitOrNull"), "invokeSuspend"))
        assertEquals(emptyList<Any>(), nullReturns("unitOrNull"))
        assertEquals(emptyList<Any>(), nullReturns("callOrNull"))
        assertEquals(emptyList<Any>(), nullReturns("nested"))
    }

    @Test
    fun `a lambda that ends in a value or null keeps its site`() {
        listOf("valueOrNull", "textOrNull", "unitOrText").forEach {
            assertEquals(emptyList<String>(), SuspendUnitResultFilter.noiseIn(classes, lambda(it), "invokeSuspend"), it)
            assertEquals(1, nullReturns(it).size, it)
        }
    }

    @Test
    fun `the Unit result outside invokeSuspend is not noise`() {
        assertEquals(emptyList<String>(), SuspendUnitResultFilter.noiseIn(classes, "SourceKt", "unitOrNull"))
    }

    @Test
    fun `the lambda's other sites and behavior stay`() {
        val name = lambda("valueOrNull")
        val site = nullReturns("valueOrNull").single()
        val bytes = mutate(classes.getValue(name), NullReturnsOperator, site, classpath)

        assertEquals(3, loadAndInvoke(classes, "SourceKt", "valueOrNull", "abc"))
        assertEquals(null, loadAndInvoke(classes + (name to bytes), "SourceKt", "valueOrNull", "abc"))
    }
}
