package com.github.rodrigotimoteo.mutkt.junit

internal fun removeShutdownHook(hook: Thread) {
    try {
        Runtime.getRuntime().removeShutdownHook(hook)
    } catch (_: IllegalStateException) {
        // The JVM is already shutting down, so the hook runs anyway.
    }
}
