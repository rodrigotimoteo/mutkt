package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.seconds

class RunMutationAnalysisLoadErrorTest {
    @Test
    fun `a load error keeps more of its line than other causes, up to 1000 characters`() {
        val message = "Discovering a.FooTest failed: " + "x".repeat(1200)
        val report =
            RunMutationAnalysis(
                FakeClassSource(listOf(classFile("a.Foo"))),
                FakeGenerator(listOf(mutant())),
                FakeInstrumenter(),
                FakeExecutor { Outcome.LoadError(message) },
                RecordingWriter(),
                AnalysisConfig(ClassFilters(), TimeoutSetting(7.seconds), 1),
            ).run()
        assertEquals(listOf(message.take(1000)), report.results.map { it.detail })
    }
}
