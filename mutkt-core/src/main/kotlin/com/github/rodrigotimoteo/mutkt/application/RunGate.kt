package com.github.rodrigotimoteo.mutkt.application

import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write

/**
 * Lets mutant runs overlap but runs a kill confirmation alone. Sibling test JVMs share state outside their JVM (a fixed
 * path, a port), so a test that clashes with them fails on its confirmation too and would read as flaky. The lock is
 * fair: once a confirmation waits, no new mutant run starts, so the active ones drain. A thread must not hold
 * [concurrent] when it asks for [alone].
 */
internal class RunGate {
    private val lock = ReentrantReadWriteLock(true)

    fun <T> concurrent(run: () -> T): T = lock.read(run)

    fun <T> alone(run: () -> T): T = lock.write(run)
}
