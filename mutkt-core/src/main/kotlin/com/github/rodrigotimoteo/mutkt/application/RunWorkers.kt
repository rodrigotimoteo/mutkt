package com.github.rodrigotimoteo.mutkt.application

import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.ExecutorService
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

private const val SHUTDOWN_WAIT_SECONDS = 5L

private const val WAIT_NOTICE_SECONDS = 1L

internal fun <T> ExecutorCompletionService<T>.next(onWait: () -> Unit): T {
    while (true) {
        poll(WAIT_NOTICE_SECONDS, TimeUnit.SECONDS)?.let { return it.getOrRethrowCause() }
        onWait()
    }
}

// Workers must not outlive run(); the interrupt flag is restored so the caller still sees it.
internal fun ExecutorService.stopAndAwait() {
    shutdownNow()
    try {
        awaitTermination(SHUTDOWN_WAIT_SECONDS, TimeUnit.SECONDS)
    } catch (e: InterruptedException) {
        Thread.currentThread().interrupt()
    }
}

internal fun <T> Future<T>.getOrRethrowCause(): T =
    try {
        get()
    } catch (e: ExecutionException) {
        throw e.cause ?: e
    }
