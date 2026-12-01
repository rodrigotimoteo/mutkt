package com.github.rodrigotimoteo.mutkt.application

import java.util.concurrent.locks.Lock
import java.util.concurrent.locks.ReentrantReadWriteLock

/**
 * Lets mutant runs overlap but runs a kill confirmation alone. Sibling test JVMs share state outside their JVM (a fixed
 * path, a port), so a test that clashes with them fails on its confirmation too and would read as flaky. The lock is
 * fair: once a confirmation waits, no new mutant run starts, so the active ones drain. A thread must not hold
 * [concurrent] when it asks for [alone]. A thread interrupted while it waits, or once it holds the lock, starts no run
 * and throws [InterruptedException]: the pool is shutting down.
 */
internal class RunGate {
    private val lock = ReentrantReadWriteLock(true)

    fun <T> concurrent(run: () -> T): T = lock.readLock().hold(run)

    fun <T> alone(run: () -> T): T = lock.writeLock().hold(run)
}

private fun <T> Lock.hold(run: () -> T): T {
    lockInterruptibly()
    try {
        if (Thread.interrupted()) throw InterruptedException()
        return run()
    } finally {
        unlock()
    }
}
