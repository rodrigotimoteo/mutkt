package com.github.rodrigotimoteo.mutkt.application

import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.TimeSource

/**
 * Runs [block]; every [every] while it runs, [onTick] gets the time since it started. A tick that throws ends the
 * ticking, and its error is thrown when [block] returns, so a broken callback is not silent.
 */
internal fun <T> withHeartbeat(
    every: Duration,
    onTick: (Duration) -> Unit,
    block: () -> T,
): T {
    val scheduler =
        Executors.newSingleThreadScheduledExecutor { Thread(it, "mutkt-heartbeat").apply { isDaemon = true } }
    val start = TimeSource.Monotonic.markNow()
    val period = every.inWholeMilliseconds
    val tick = Runnable { onTick(start.elapsedNow()) }
    val ticking = scheduler.scheduleWithFixedDelay(tick, period, period, TimeUnit.MILLISECONDS)
    try {
        val result = block()
        if (ticking.isDone) ticking.getOrRethrowCause()
        return result
    } finally {
        scheduler.shutdownNow()
    }
}
