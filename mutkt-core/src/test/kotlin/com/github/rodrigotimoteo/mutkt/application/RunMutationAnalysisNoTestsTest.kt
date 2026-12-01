package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.seconds

class RunMutationAnalysisNoTestsTest {
    private val writer = RecordingWriter()

    private fun analysis(executor: FakeExecutor) =
        RunMutationAnalysis(
            FakeClassSource(listOf(classFile("a.Foo"))),
            FakeGenerator(listOf(mutant(), mutant(ordinal = 1))),
            FakeInstrumenter(),
            executor,
            writer,
            AnalysisConfig(ClassFilters(), TimeoutSetting(20.seconds), 1),
        )

    @Test
    fun `a baseline that runs no test fails the run before any mutant and writes no report`() {
        val executor = FakeExecutor(baseline = { Outcome.NoTests })

        val error = assertThrows(NoTestsRanException::class.java) { analysis(executor).run() }

        assertEquals("No test ran in the baseline, so no mutant was scored", error.message)
        assertTrue(executor.received.isEmpty(), "no mutant may run")
        assertTrue(writer.written.isEmpty(), "no report may be written")
    }

    @Test
    fun `a fallback baseline on the original classes that runs no test fails the same way`() {
        val executor =
            FakeExecutor(baseline = { Outcome.NoTests }, instrumentedBaseline = { Outcome.LoadError("VerifyError") })

        assertThrows(NoTestsRanException::class.java) { analysis(executor).run() }
        assertEquals(2, executor.baselines.size)
    }

    @Test
    fun `a run without mutants needs no test`() {
        val executor = FakeExecutor(baseline = { Outcome.NoTests })

        RunMutationAnalysis(
            FakeClassSource(listOf(classFile("a.Foo"))),
            FakeGenerator(emptyList()),
            FakeInstrumenter(),
            executor,
            writer,
            AnalysisConfig(ClassFilters(), TimeoutSetting(20.seconds), 1),
        ).run()

        assertEquals(1, writer.written.size)
    }
}
