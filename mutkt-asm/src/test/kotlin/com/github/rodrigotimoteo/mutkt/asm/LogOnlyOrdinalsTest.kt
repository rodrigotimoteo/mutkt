package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.asm.filters.LogOnlyFilter
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import com.github.rodrigotimoteo.mutkt.testing.IsolatedClasses
import com.github.rodrigotimoteo.mutkt.testing.TEST_PROBE_REGISTRY
import com.github.rodrigotimoteo.mutkt.testing.clearProbes
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

private const val SOURCE_KT = "SourceKt"
private const val CUSTOM_LOGGER = "Audit#note"
private val NEGATE = OperatorId("negate-conditionals")

// Every log-only site comes before a kept site of the same operator in its method.
private val SOURCE =
    """
    import java.util.logging.Logger
    val log: Logger = Logger.getLogger("ordinals")
    class Audit { fun note(message: String) {} }
    fun pick(audit: Audit, x: String?, a: Int, b: Int, skip: Boolean): Int {
        if (x == null) log.warning("missing " + (a + b + 1))
        if (a > 100) audit.note("big " + (a - 100))
        if (skip) return 0
        var n = a
        n += 2
        return if (a > b) a * b + 7 else -n
    }
    """.trimIndent()

class LogOnlyOrdinalsTest {
    private val classes = compileKotlin(SOURCE)
    private val files = classes.map { (name, bytes) -> ClassFile(name, bytes) }
    private val generator = AsmMutantGenerator(emptySet(), ::error, listOf(CUSTOM_LOGGER)) { null }
    private val mutants = generator.discover(files, files)

    private fun negations() = mutants.filter { it.methodName == "pick" && it.operator == NEGATE }

    @BeforeEach
    fun forgetProbes() = clearProbes()

    @Test
    fun `a probe sits at the mutated instruction when log-only sites come earlier in the method`() {
        val instrumented = AsmCoverageInstrumenter(TEST_PROBE_REGISTRY) { null }.instrument(files, mutants)
        val loaded = IsolatedClasses(classes + instrumented.classes.associate { it.name to it.bytes })
        val compare = negations().maxBy { requireNotNull(it.line) }
        val probe = instrumented.probes.getValue(compare.id)

        fun hit() = loaded.probes(probe.className, PROBE_FIELD)?.get(probe.index) == true
        val audit = loaded.type("Audit").getDeclaredConstructor().newInstance()

        loaded.invoke(SOURCE_KT, "pick", audit, "x", 1, 2, true)
        assertFalse(hit())

        loaded.invoke(SOURCE_KT, "pick", audit, "x", 1, 2, false)
        assertTrue(hit())
    }

    @Test
    fun `every operator resolves a mutant id to the site discovery reported, whatever the log filter dropped`() {
        val bytes = classes.getValue(SOURCE_KT)
        val hierarchy = hierarchyOf(classes) { null }
        val templates = InlineTemplates.of(hierarchy, files)
        val logs = LogOnlyFilter(LogFunctions(listOf(CUSTOM_LOGGER)))
        val renumbered =
            Operators.all.filter { op ->
                val all = discover(bytes, op, hierarchy = hierarchy, templates = templates)
                val kept = discover(bytes, op, hierarchy = hierarchy, templates = templates, logs = logs)
                kept.forEach { found ->
                    val node = parse(bytes)
                    val located =
                        node.locate(
                            op,
                            node.info(hierarchy),
                            templates,
                            found.methodName,
                            found.descriptor,
                            found.ordinal,
                        )
                    val at = SourceMap(node, templates::isProjectClass).reported(located.sites.first().instruction)
                    assertEquals(found.description to found.line, located.sites.first().description to at.line)
                }
                !all.containsAll(kept)
            }

        assertEquals(emptyList<OperatorId>(), renumbered.map { it.id })
    }

    @Test
    fun `the source has log-only sites ahead of kept ones`() {
        assertEquals(listOf(1, 2), negations().map { it.id.ordinal })
    }
}
