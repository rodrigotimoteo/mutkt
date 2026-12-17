package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.RunSteps
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration
import kotlin.time.Duration.Companion.nanoseconds

/** The child's [RunSteps] of one run: the run's worker writes them, the thread that waits for it reads them. */
internal class StepTimer {
    private val times = AtomicReference(RunSteps.NONE)
    val steps: RunSteps get() = times.get()

    fun <T> loader(block: () -> T): T = timed(block) { copy(loader = it) }

    fun <T> discovery(block: () -> T): T = timed(block) { copy(discovery = it) }

    /** Adds one test class's [span]: the first test starting to the last finishing. */
    fun execute(span: Duration) {
        times.updateAndGet { it.copy(execute = it.execute + span) }
    }

    private fun <T> timed(
        block: () -> T,
        record: RunSteps.(Duration) -> RunSteps,
    ): T {
        val start = System.nanoTime()
        try {
            return block()
        } finally {
            val took = (System.nanoTime() - start).nanoseconds
            times.updateAndGet { it.record(took) }
        }
    }
}
