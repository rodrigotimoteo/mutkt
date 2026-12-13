package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds

private const val WAIT_SECONDS = 30L

class RunMutationAnalysisWaitingTest {
    @Test
    fun `the calling thread hears of a run that finishes no mutant`() {
        val heard = CountDownLatch(2)
        val callers = mutableSetOf<Thread>()
        val executor =
            FakeExecutor {
                assertTrue(heard.await(WAIT_SECONDS, TimeUnit.SECONDS), "no call while the mutant ran")
                Outcome.Survived
            }
        val report =
            RunMutationAnalysis(
                FakeClassSource(listOf(classFile("a.Foo"))),
                FakeGenerator(listOf(mutant())),
                FakeInstrumenter(),
                executor,
                RecordingWriter(),
                AnalysisConfig(ClassFilters(), TimeoutSetting(60.seconds), 1),
            ).run(
                onMutantWait = {
                    callers += Thread.currentThread()
                    heard.countDown()
                },
            )

        assertEquals(setOf(Thread.currentThread()), callers)
        assertEquals(listOf(MutantStatus.SURVIVED), report.results.map { it.status })
    }
}
