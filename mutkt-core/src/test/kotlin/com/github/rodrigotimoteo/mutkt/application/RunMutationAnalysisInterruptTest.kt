package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.application.port.TestId
import com.github.rodrigotimoteo.mutkt.domain.KillKind
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.seconds

private val KILLED = Outcome.Killed("a.FooTest.adds", KillKind.ASSERTION, "boom", TestId("a.FooTest"))

// A worker interrupted at shutdown must not turn the interrupt into a result.
class RunMutationAnalysisInterruptTest {
    private val m = mutant()
    private val writer = RecordingWriter()

    private fun run(executor: FakeExecutor) =
        RunMutationAnalysis(
            FakeClassSource(listOf(classFile(m.className))),
            FakeGenerator(listOf(m)),
            FakeInstrumenter(),
            executor,
            writer,
            AnalysisConfig(ClassFilters(), TimeoutSetting(7.seconds), 1),
        ).run()

    @Test
    fun `a mutant run interrupted is not an ERROR result, the interrupt ends the analysis`() {
        assertThrows(InterruptedException::class.java) {
            run(FakeExecutor(behavior = { throw InterruptedException("stop") }))
        }
        assertEquals(emptyList<Any>(), writer.written.toList())
    }

    @Test
    fun `a kill confirmation interrupted is not a verdict, the interrupt ends the analysis`() {
        val executor = FakeExecutor(behavior = { KILLED }, original = { throw InterruptedException("stop") })
        assertThrows(InterruptedException::class.java) { run(executor) }
        assertEquals(emptyList<Any>(), writer.written.toList())
    }
}
