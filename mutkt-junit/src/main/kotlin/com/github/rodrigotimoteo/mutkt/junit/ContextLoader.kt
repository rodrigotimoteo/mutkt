package com.github.rodrigotimoteo.mutkt.junit

// The launcher finds its engines through the context loader on every discover and execute, and a test may replace or
// clear it without restoring it: a forked child's system loader sees no engine, so the next test class would fail.
internal inline fun <T> withContextLoader(
    loader: ClassLoader,
    block: () -> T,
): T {
    val thread = Thread.currentThread()
    val previous = thread.contextClassLoader
    thread.contextClassLoader = loader
    try {
        return block()
    } finally {
        thread.contextClassLoader = previous
    }
}
