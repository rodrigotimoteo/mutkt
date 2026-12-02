package com.github.rodrigotimoteo.mutkt.application

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

class HeartbeatTest {
    @Test
    fun `ticks with the elapsed time while the block runs, then stops`() {
        val ticks = CopyOnWriteArrayList<Duration>()
        val result = withHeartbeat(20.milliseconds, ticks::add) { Thread.sleep(250).let { "done" } }
        assertEquals("done", result)
        assertTrue(ticks.size >= 2, "ticks: $ticks")
        assertTrue(ticks.first() >= 20.milliseconds)
        val seen = ticks.size
        Thread.sleep(100)
        assertEquals(seen, ticks.size)
    }

    @Test
    fun `a tick that throws ends the run with its error instead of silencing the later ticks`() {
        val failure =
            assertThrows(IllegalStateException::class.java) {
                withHeartbeat(20.milliseconds, { error("tick failed") }) { Thread.sleep(250) }
            }
        assertEquals("tick failed", failure.message)
    }

    @Test
    fun `a block shorter than the interval never ticks`() {
        val ticks = CopyOnWriteArrayList<Duration>()
        withHeartbeat(1.minutes, ticks::add) {}
        assertTrue(ticks.isEmpty())
    }
}
