package com.github.rodrigotimoteo.mutkt.asm.filters

import com.github.rodrigotimoteo.mutkt.asm.discover
import com.github.rodrigotimoteo.mutkt.asm.operators.NegateConditionalsOperator
import com.github.rodrigotimoteo.mutkt.asm.parse
import com.github.rodrigotimoteo.mutkt.asm.toBytes
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

// The state machine of a suspend function normalises each read of a Boolean it spilled to `x != 0 ? 1 : 0`.
class BooleanSpillFilterTest {
    private val classes =
        compileKotlin(
            """
            import kotlinx.coroutines.flow.Flow
            import kotlinx.coroutines.flow.combine
            import kotlinx.coroutines.launch
            import kotlinx.coroutines.runBlocking
            import kotlinx.coroutines.yield

            suspend fun other(): Int { yield(); return 1 }
            suspend fun flag(): Boolean { yield(); return true }
            fun sink(b: Boolean) {}
            fun count(n: Int, ok: Boolean, m: Int) {}
            class Holder {
                var on = false
                suspend fun set(b: Boolean) { other(); on = b }
            }

            interface Source { suspend fun set(id: String, on: Boolean) }
            class Repo(private val source: Source) {
                suspend fun toggled(id: String, followed: Boolean) { source.set(id, followed); other(); sink(followed) }
            }
            data class UiState(val items: List<Int>, val isLoading: Boolean = false, val n: Int = 0)
            fun parked(a: Flow<List<Int>>, l: Flow<Boolean>) =
                combine(a, l) { items, loading -> UiState(items = items, isLoading = loading, n = other()) }

            suspend fun param(b: Boolean) { sink(b); other(); sink(b) }
            suspend fun returned(b: Boolean): Boolean { other(); return b }
            suspend fun middle(b: Boolean) { other(); count(1, b, 2) }
            suspend fun computed(n: Int) { val z = n > 3; other(); sink(z) }
            suspend fun resumed() { val ok = flag(); other(); sink(ok) }
            fun launched() = runBlocking { launch { val ok = flag(); other(); sink(ok) } }

            suspend fun and(a: Boolean, b: Boolean) { other(); sink(a && b) }
            suspend fun or(a: Boolean, b: Boolean) { other(); sink(a || b) }
            suspend fun and3(a: Boolean, b: Boolean, c: Boolean) { other(); sink(a && b && c) }
            suspend fun mixed(a: Boolean, b: Boolean, c: Boolean) { other(); sink(a && (b || c)) }
            suspend fun same(b: Boolean) { other(); sink(if (b) true else false) }
            suspend fun branch(b: Boolean) { other(); if (b) sink(true) }
            suspend fun bit(b: Boolean): Int { other(); return if (b) 1 else 0 }
            suspend fun nonZero(n: Int) { other(); sink(n != 0) }
            suspend fun fresh() { val c = flag(); sink(if (c) true else false) }
            suspend fun reuse(c: Boolean) {
                if (c) { val f = flag(); other(); sink(f) }
                val n = other()
                other()
                sink(n != 0)
            }
            """.trimIndent(),
            inheritClassPath = true,
        )

    private fun noise(
        className: String,
        method: String,
        from: Map<String, ByteArray> = classes,
    ) = BooleanSpillFilter.noiseIn(from, className, method)

    private fun negations(method: String) =
        discover(classes.getValue("SourceKt"), NegateConditionalsOperator)
            .filter { it.methodName == method }
            .map { it.line }

    @Test
    fun `a spilled Boolean read as an argument, a result or a field value is noise`() {
        assertEquals(listOf("IFEQ", "IFEQ"), noise("SourceKt", "param"))
        assertEquals(listOf("IFEQ"), noise("SourceKt", "returned"))
        assertEquals(listOf("IFEQ"), noise("SourceKt", "middle"))
        assertEquals(listOf("IFEQ"), noise("Holder", "set"))
        // A suspend call takes the value too, with the state machine's own spills between the two.
        assertEquals(listOf("IFEQ", "IFEQ"), noise("Repo", "toggled"))
        assertEquals(emptyList<Int?>(), negations("param") + negations("returned") + negations("middle"))
    }

    // The local the value is stored in has a Boolean type in the debug info, whichever field kotlinc spilled it to.
    @Test
    fun `a Boolean spilled as an int or unboxed from a resume value is noise`() {
        assertEquals(listOf("IFEQ"), noise("SourceKt", "computed"))
        assertEquals(listOf("IFEQ"), noise("SourceKt", "resumed"))
        assertEquals(listOf("IFEQ"), noise("SourceKt\$launched\$1\$1", "invokeSuspend"))
        // The Boolean argument waits in a temporary no variable covers while `other()` runs.
        assertEquals(listOf("IFEQ"), noise("SourceKt\$parked\$1", "invokeSuspend"))
    }

    @Test
    fun `a condition the user wrote stays`() {
        assertEquals(emptyList<String>(), noise("SourceKt", "branch"))
        assertEquals(1, negations("branch").size)
    }

    // The result is an Int there, so the pattern is the user's `if (b) 1 else 0`, not a Boolean's normalisation.
    @Test
    fun `a spilled Boolean turned into an int stays`() {
        assertEquals(emptyList<String>(), noise("SourceKt", "bit"))
    }

    @Test
    fun `a test of an Int and a Boolean that was never spilled stay`() {
        assertEquals(emptyList<String>(), noise("SourceKt", "nonZero"))
        assertEquals(emptyList<String>(), noise("SourceKt", "fresh"))
    }

    // `n` reuses the slot `f` had, and `f` is spilled: only the load the debug info types Boolean is noise.
    @Test
    fun `a local that reuses the slot of a spilled Boolean stays`() {
        assertEquals(listOf("IFEQ"), noise("SourceKt", "reuse"))
        assertEquals(2, negations("reuse").size)
    }

    @Test
    fun `without a local variable table nothing is dropped`() {
        val node = parse(classes.getValue("SourceKt"))
        node.methods.forEach { it.localVariables = null }

        assertEquals(emptyList<String>(), noise("SourceKt", "param", classes + ("SourceKt" to node.toBytes())))
    }

    // `a && b` as a value compiles to jumps that share the `ICONST_0`; only the whole expression is a coercion.
    @Test
    fun `every operand of a connective on spilled Booleans stays`() {
        assertEquals(2, negations("and").size)
        assertEquals(2, negations("or").size)
        assertEquals(3, negations("and3").size)
        assertEquals(3, negations("mixed").size)
    }

    @Test
    fun `an identity ternary on a spilled Boolean is the plain read`() {
        assertEquals(listOf("IFEQ"), noise("SourceKt", "same"))
    }
}
