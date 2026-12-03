package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import com.github.rodrigotimoteo.mutkt.testing.IsolatedClasses
import com.github.rodrigotimoteo.mutkt.testing.TEST_PROBE_REGISTRY
import com.github.rodrigotimoteo.mutkt.testing.clearProbes
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.Optional

private const val SOURCE_KT = "SourceKt"
private val NULL_RETURNS = OperatorId("null-returns")

/**
 * A return reached by jumping to a merge point (inline if/else, elvis, when, try/finally, inlined helpers) is hit on
 * every path: the probe sits right before the instruction, after the labels, frames and line numbers that jumps target.
 */
class ProbedMergePointsTest {
    private val classes = compileKotlin(SOURCE)
    private val files = classes.map { (name, bytes) -> ClassFile(name, bytes) }
    private val mutants = AsmMutantGenerator(::error, ::systemClass).discover(files, files)
    private val instrumented = AsmCoverageInstrumenter(TEST_PROBE_REGISTRY, ::systemClass).instrument(files, mutants)
    private val probedBytes = classes + instrumented.classes.associate { it.name to it.bytes }

    @BeforeEach
    fun forgetProbes() = clearProbes()

    // A fresh loader and probe array per path, so a hit on one path cannot cover for another.
    private fun assertHitOnPath(
        method: String,
        vararg args: Any?,
    ) = assertHitVia(method, method, *args)

    private fun assertHitVia(
        method: String,
        entry: String,
        vararg args: Any?,
    ) {
        clearProbes()
        val loaded = IsolatedClasses(probedBytes)
        val sites = mutants.filter { it.methodName == method && it.operator == NULL_RETURNS }
        assertTrue(sites.isNotEmpty(), "no null-returns site in $method")

        loaded.invoke(SOURCE_KT, entry, *args)

        val hits =
            sites.filter {
                val probe = instrumented.probes.getValue(it.id)
                loaded.probes(probe.className, PROBE_FIELD)?.get(probe.index) == true
            }
        assertEquals(1, hits.size, "$method(${args.toList()}) hit ${hits.size} of ${sites.size} return sites")
    }

    @Test
    fun `a return after an inline let is hit on both paths`() {
        assertHitOnPath("let", null)
        assertHitOnPath("let", "a")
    }

    @Test
    fun `a return after an if else expression is hit on both paths`() {
        assertHitOnPath("pick", true)
        assertHitOnPath("pick", false)
    }

    @Test
    fun `a return after an elvis is hit on both paths`() {
        assertHitOnPath("elvis", null)
        assertHitOnPath("elvis", "a")
    }

    @Test
    fun `a return after a when expression is hit on every branch`() {
        (0..2).forEach { assertHitOnPath("choose", it) }
    }

    @Test
    fun `a return after a try expression with finally is hit on every path`() {
        assertHitOnPath("guarded", true)
        assertHitOnPath("guarded", false)
        assertHitOnPath("failing")
    }

    @Test
    fun `a return of a platform call is hit`() {
        assertHitOnPath("orElseNull", Optional.empty<String>())
        assertHitOnPath("orElseNull", Optional.of("a"))
    }

    @Test
    fun `a getter that returns an inlined helper's merge is hit on both paths`() {
        assertHitVia("getUid", "uidOf", null)
        assertHitVia("getUid", "uidOf", "u")
    }

    private companion object {
        val SOURCE =
            """
            class Component(val value: String?)
            inline fun <T> T?.orNull(): T? = if (this != null) this else null
            val Component.uid: String? get() = value.orNull()
            fun uidOf(v: String?): String? = Component(v).uid

            fun let(x: String?): String? = x?.let { it }
            fun pick(b: Boolean): String? = if (b) "a" else null
            fun other(): String? = System.getProperty("mutkt.absent")
            fun elvis(x: String?): String? = x ?: other()
            fun choose(i: Int): String? = when (i) { 0 -> "a"; 1 -> other(); else -> null }
            var sink = 0
            fun guarded(b: Boolean): String? = try { if (b) "a" else other() } finally { sink++ }
            fun failing(): String? = try { error("x") } catch (e: IllegalStateException) { other() } finally { sink++ }
            fun orElseNull(o: java.util.Optional<String>) = o.orElse(null)
            """.trimIndent()

        fun systemClass(internalName: String): ByteArray? =
            ClassLoader.getSystemResourceAsStream("$internalName.class")?.use { it.readBytes() }
    }
}
