package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantId
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import com.github.rodrigotimoteo.mutkt.domain.UnmutatedClass
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.seconds

class RunMutationAnalysisSinceLinesTest {
    private val op = OperatorId("op")
    private val warnings = mutableListOf<String>()

    private fun site(
        className: String,
        line: Int?,
        ordinal: Int,
        file: String? = className.substringAfterLast('.') + ".kt",
    ) = Mutant(MutantId(op, className, "m", "()V", ordinal), op, className, "m", "()V", line, "d", file)

    // Foo changed lines 3 to 4 and 9; the Bar file changed but none of its lines did.
    private val ranges = mapOf("Foo.kt" to listOf(3..4, 9..9), "Bar.kt" to emptyList())

    private fun run(
        mutants: List<Mutant>,
        lines: Boolean = true,
        changed: Set<String> = setOf("Foo.kt", "Bar.kt"),
    ) = RunMutationAnalysis(
        FakeClassSource(listOf("a.Foo", "a.Bar", "a.Baz").map(::classFile)),
        FakeGenerator(mutants),
        FakeInstrumenter(),
        FakeExecutor(),
        RecordingWriter(),
        AnalysisConfig(
            ClassFilters(),
            TimeoutSetting(7.seconds),
            1,
            ChangeScope(
                "origin/master",
                if (lines) { _, file -> ranges[file].orEmpty() } else null,
            ) { _, file -> file in changed },
        ),
    ).run(onWarning = { warnings += it })

    @Test
    fun `only the mutants on changed lines run and the others are counted`() {
        val report = run(listOf(site("a.Foo", 2, 0), site("a.Foo", 3, 1), site("a.Foo", 9, 2), site("a.Foo", 10, 3)))

        assertEquals(listOf(3, 9), report.results.map { it.mutant.line })
        assertEquals(2, report.outsideChangedLines)
    }

    @Test
    fun `a changed file without changed lines and a class that did not change contribute only their mutants`() {
        val report = run(listOf(site("a.Foo", 3, 0), site("a.Bar", 1, 1), site("a.Baz", 3, 2)))

        assertEquals(listOf("a.Foo"), report.results.map { it.mutant.className })
        assertEquals(1, report.outsideChangedLines)
        assertEquals(1, report.notChanged)
    }

    @Test
    fun `a mutant without a line or a file cannot be attributed and is dropped and counted`() {
        val report = run(listOf(site("a.Foo", 3, 0), site("a.Foo", null, 1), site("a.Foo", 3, 2, file = null)))

        assertEquals(1, report.results.size)
        assertEquals(2, report.outsideChangedLines)
    }

    @Test
    fun `a class whose mutants are all outside the changed lines is not reported as unmutated`() {
        val report = run(listOf(site("a.Foo", 3, 0), site("a.Bar", 1, 1)))

        assertEquals(emptyList<UnmutatedClass>(), report.unmutated)
        assertTrue(warnings.isEmpty(), warnings.toString())
    }

    @Test
    fun `a run with nothing on the changed lines analyses nothing and does not blame the classes`() {
        val report = run(listOf(site("a.Foo", 1, 0)))

        assertEquals(emptyList<Any>(), report.results)
        assertEquals(1, report.outsideChangedLines)
        assertTrue(warnings.isEmpty(), warnings.toString())
    }

    @Test
    fun `the classes scope keeps every mutant of a changed class and counts no lines`() {
        val report = run(listOf(site("a.Foo", 2, 0), site("a.Foo", null, 1)), lines = false)

        assertEquals(2, report.results.size)
        assertNull(report.outsideChangedLines)
    }
}
