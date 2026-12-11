package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantId
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import com.github.rodrigotimoteo.mutkt.testing.TEST_PROBE_REGISTRY
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

private const val HUGE = "SourceKt"
private const val SMALL = "Small"

// ASM keeps one frame slot per local at every jump target, so locals times branches exhausts its per-method budget
// while the method stays well under the JVM's 64 KB.
private const val LOCALS = 700
private const val BRANCHES = 3000

class ComputeLimitTest {
    private val files =
        compileKotlin(
            buildString {
                appendLine("class Small { fun add(a: Int, b: Int) = a + b }")
                appendLine("fun huge(x: Int): Int {")
                appendLine("var r = 0")
                repeat(LOCALS) { appendLine("val v$it = x") }
                repeat(BRANCHES) { appendLine("if (x > $it) r++") }
                appendLine("return r")
                appendLine("}")
            },
        ).map { (name, bytes) -> ClassFile(name, bytes) }
    private val skipped = mutableListOf<String>()
    private val mutants = AsmMutantGenerator(skipped::add) { null }.discover(files, files)

    @Test
    fun `a class past ASM's frame computation budget is skipped and reported while the others are mutated`() {
        assertEquals(setOf(SMALL), mutants.map { it.className }.toSet())
        assertEquals(listOf("Skipped $HUGE: Too many operations"), skipped)
    }

    // Without a probe the mutant runs the whole suite; a probed class nothing entered would make it NO_COVERAGE.
    @Test
    fun `a class whose probed rewrite is past the budget is unprobed while the others are probed`() {
        val operator = OperatorId("negate-conditionals")
        val id = MutantId(operator, HUGE, "huge", "(I)I", 0)
        val huge = Mutant(id, operator, HUGE, "huge", "(I)I", null, "negated conditional")

        val result = AsmCoverageInstrumenter(TEST_PROBE_REGISTRY) { null }.instrument(files, mutants + huge)

        assertEquals(setOf(HUGE), result.unprobed)
        assertEquals(listOf(SMALL), result.classes.map { it.name })
        assertEquals(mutants.map { it.id }.toSet(), result.probes.keys)
    }
}
