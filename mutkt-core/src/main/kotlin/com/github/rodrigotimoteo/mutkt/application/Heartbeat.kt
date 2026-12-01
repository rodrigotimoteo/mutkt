package com.github.rodrigotimoteo.mutkt.application

import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.TimeSource

/** Runs [block]; every [every] while it runs, [onTick] gets the time since it started. */
internal fun <T> withHeartbeat(
    every: Duration,
    onTick: (Duration) -> Unit,
    block: () -> T,
): T {
    val scheduler =
        Executors.newSingleThreadScheduledExecutor { Thread(it, "mutkt-heartbeat").apply { isDaemon = true } }
    val start = TimeSource.Monotonic.markNow()
    val period = every.inWholeMilliseconds
    scheduler.scheduleWithFixedDelay({ onTick(start.elapsedNow()) }, period, period, TimeUnit.MILLISECONDS)
    try {
        return block()
    } finally {
        scheduler.shutdownNow()
    }
}
