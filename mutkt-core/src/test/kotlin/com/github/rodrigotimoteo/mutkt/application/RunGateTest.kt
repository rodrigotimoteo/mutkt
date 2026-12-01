package com.github.rodrigotimoteo.mutkt.application

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

private const val WAIT_SECONDS = 10L

class RunGateTest {
    private val gate = RunGate()

    @Test
    fun `a run waiting alone starts nothing when its thread is interrupted`() {
        val holding = CountDownLatch(1)
        val release = CountDownLatch(1)
        val shared =
            Thread {
                gate.concurrent {
                    holding.countDown()
                    release.await(WAIT_SECONDS, TimeUnit.SECONDS)
                }
            }
        shared.start()
        assertTrue(holding.await(WAIT_SECONDS, TimeUnit.SECONDS))
        val started = AtomicBoolean()
        val failure = AtomicReference<Throwable>()
        val waiting =
            Thread {
                try {
                    gate.alone { started.set(true) }
                } catch (e: InterruptedException) {
                    failure.set(e)
                }
            }
        waiting.start()
        waiting.interrupt()
        waiting.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS))
        release.countDown()
        shared.join()
        assertFalse(started.get())
        assertTrue(failure.get() is InterruptedException)
    }

    @Test
    fun `a thread interrupted before it holds the lock starts no run`() {
        val started = AtomicBoolean()
        Thread.currentThread().interrupt()
        try {
            gate.concurrent { started.set(true) }
        } catch (_: InterruptedException) {
            // Expected: the run is skipped.
        }
        assertFalse(started.get())
        assertEquals(false, Thread.interrupted())
    }
}
