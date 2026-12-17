package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.junit.fork.ChildProcess
import kotlin.concurrent.thread

internal fun removeShutdownHook(hook: Thread) {
    try {
        Runtime.getRuntime().removeShutdownHook(hook)
    } catch (_: IllegalStateException) {
        // The JVM is already shutting down, so the hook runs anyway.
    }
}

// A daemon that exits mid-run (a cancelled build) closes no executor. Each child's watchdog ends that child, but
// not the processes its tests forked; this kills the whole trees, then deletes the staging directory.
internal fun killOnShutdown(
    children: Collection<ChildProcess>,
    forkDir: Lazy<ForkDir>,
): Thread =
    thread(start = false, name = "mutkt-fork-shutdown") {
        children.forEach(ChildProcess::kill)
        forkDir.deleteIfCreated()
    }.also(Runtime.getRuntime()::addShutdownHook)
