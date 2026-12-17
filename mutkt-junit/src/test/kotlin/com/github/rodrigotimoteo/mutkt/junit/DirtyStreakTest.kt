package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.junit.fork.ForkReply
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.Callable
import java.util.concurrent.Executors

class DirtyStreakTest {
    private fun first(
        dirty: Boolean,
        millis: Long,
    ) = ForkReply.Result(Outcome.Survived, millis, dirty = dirty)

    private fun streak(startMillis: Long = 100) = DirtyStreak().also { it.started(startMillis) }

    @Test
    fun `the fifth slow dirty first attempt in a row switches, once`() {
        val streak = streak()
        repeat(4) { assertFalse(streak.record(first(true, 200))) }
        assertFalse(streak.exhausted)
        assertTrue(streak.record(first(true, 200)))
        assertTrue(streak.exhausted)
        assertFalse(streak.record(first(true, 200)))
    }

    @Test
    fun `dirty runs shorter than a start do not switch, however many`() {
        val streak = streak()
        repeat(20) { assertFalse(streak.record(first(true, 10))) }
        assertFalse(streak.exhausted)
    }

    @Test
    fun `the mean of the streak decides, and a later slow run can tip it`() {
        val streak = streak()
        repeat(5) { assertFalse(streak.record(first(true, 20))) }
        assertFalse(streak.record(first(true, 300)))
        assertFalse(streak.record(first(true, 250)))
        assertTrue(streak.record(first(true, 900)))
    }

    @Test
    fun `a clean first attempt starts the count again`() {
        val streak = streak()
        repeat(4) { streak.record(first(true, 200)) }
        streak.record(first(false, 200))
        repeat(4) { assertFalse(streak.record(first(true, 200))) }
        assertFalse(streak.exhausted)
        assertTrue(streak.record(first(true, 200)))
    }

    @Test
    fun `threads recording together switch exactly once`() {
        val streak = streak()
        val pool = Executors.newFixedThreadPool(8)
        try {
            val switches = (1..64).map { pool.submit(Callable { streak.record(first(true, 200)) }) }.count { it.get() }
            assertEquals(1, switches)
        } finally {
            pool.shutdownNow()
        }
    }
}
