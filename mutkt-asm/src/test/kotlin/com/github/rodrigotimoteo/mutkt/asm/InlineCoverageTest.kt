package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import com.github.rodrigotimoteo.mutkt.testing.IsolatedClasses
import com.github.rodrigotimoteo.mutkt.testing.TEST_PROBE_REGISTRY
import com.github.rodrigotimoteo.mutkt.testing.clearProbes
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

private val NEGATE = OperatorId("negate-conditionals")
private val ARITHMETIC = OperatorId("arithmetic")

// Probes are placed where discovery found each site, so the copy of a project inline function (one the caller's own
// code follows) must count the same sites in both.
class InlineCoverageTest {
    private val clamp = "inline fun clampTo(x: Int, max: Int): Int = if (x > max) max else x"
    private val caller = "fun clamped(x: Int): Int { val y = clampTo(x, 5); return if (y > 3) y + 1 else y }"

    @BeforeEach
    fun forgetProbes() = clearProbes()

    private fun systemClass(name: String) = ClassLoader.getSystemResourceAsStream("$name.class")?.use { it.readBytes() }

    private fun Map<String, ByteArray>.files() = map { ClassFile(it.key, it.value) }

    // Instruments the caller's class, runs clamped(x) and tells which mutants (operator and ordinal) it reached.
    private fun reached(
        all: Map<String, ByteArray>,
        className: String,
        x: Int,
    ): Set<Pair<OperatorId, Int>> {
        val files = all.files()
        val mutants = AsmMutantGenerator(::error, ::systemClass).discover(files, files.filter { it.name == className })
        val instrumented = AsmCoverageInstrumenter(TEST_PROBE_REGISTRY, ::systemClass).instrument(files, mutants)
        val loaded = IsolatedClasses(all + instrumented.classes.associate { it.name to it.bytes })
        assertEquals(mutants.map { it.id }.toSet(), instrumented.probes.keys)

        loaded.invoke(className, "clamped", x)

        return mutants
            .filter { it.operator in setOf(NEGATE, ARITHMETIC) && hit(loaded, instrumented.probes.getValue(it.id)) }
            .map { it.operator to it.id.ordinal }
            .toSet()
    }

    private fun hit(
        loaded: IsolatedClasses,
        probe: com.github.rodrigotimoteo.mutkt.application.port.Probe,
    ) = loaded.probes(probe.className, PROBE_FIELD)?.get(probe.index) == true

    @Test
    fun `the copy of an inline function of the same file is probed with the caller's own code`() {
        val classes = compileKotlin("$clamp\n$caller")

        // 1: the copy's test, then y > 3 is false; 9: the copy's test, y > 3 and y + 1.
        assertEquals(setOf(NEGATE to 0, NEGATE to 1), reached(classes, "SourceKt", 1))
        assertEquals(setOf(NEGATE to 0, NEGATE to 1, ARITHMETIC to 0), reached(classes, "SourceKt", 9))
    }

    @Test
    fun `the copy of an inline function of another file is probed with the caller's own code`(
        @TempDir dir: Path,
    ) {
        val lib = compileKotlin("package p\nobject Lib {\n    $clamp\n}", fileName = "Util.kt")
        lib.forEach { (name, bytes) ->
            Files.write(
                dir.resolve(name.replace('.', '/') + ".class").also { Files.createDirectories(it.parent) },
                bytes,
            )
        }
        val other =
            compileKotlin(
                "package q\nimport p.Lib\n" +
                    "fun clamped(x: Int): Int { val y = Lib.clampTo(x, 5); return if (y > 3) y + 1 else y }",
                fileName = "Caller.kt",
                classpath = listOf(dir),
            )

        assertEquals(setOf(NEGATE to 0, NEGATE to 1), reached(lib + other, "q.CallerKt", 1))
        assertEquals(setOf(NEGATE to 0, NEGATE to 1, ARITHMETIC to 0), reached(lib + other, "q.CallerKt", 9))
    }
}
