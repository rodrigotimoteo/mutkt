package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.seconds

class RunMutationAnalysisLogOnlyTest {
    private fun run(mutants: List<Mutant>) =
        RunMutationAnalysis(
            FakeClassSource(listOf(classFile("a.Foo"))),
            FakeGenerator(mutants, logOnlySkipped = 5),
            FakeInstrumenter(),
            FakeExecutor(),
            RecordingWriter(),
            AnalysisConfig(ClassFilters(), TimeoutSetting(7.seconds), 1),
        ).run()

    @Test
    fun `the report carries the sites the generator skipped as log-only, with mutants or without`() {
        assertEquals(5, run(listOf(mutant())).logOnlySkipped)
        assertEquals(5, run(emptyList()).logOnlySkipped)
    }
}
