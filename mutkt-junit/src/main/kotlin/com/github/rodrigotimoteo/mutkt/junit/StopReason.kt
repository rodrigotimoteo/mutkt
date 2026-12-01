package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.TestExecutionStopped
import java.util.concurrent.atomic.AtomicReference

internal fun AtomicReference<String>.throwIfSet() {
    get()?.let { throw TestExecutionStopped(it) }
}

// The first reason wins: runs already in flight may end the same way.
internal fun AtomicReference<String>.stop(message: String): Nothing {
    compareAndSet(null, message)
    throw TestExecutionStopped(get())
}
