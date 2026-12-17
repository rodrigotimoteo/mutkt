package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.junit.fork.ChildProcess
import java.util.concurrent.ConcurrentLinkedDeque

// Null when no live child is idle; a child goes idle only after a run, so a pooled one has served before.
internal fun ConcurrentLinkedDeque<ChildProcess>.pollLive(onDead: (ChildProcess) -> Unit): ChildProcess? {
    while (true) {
        val candidate = poll() ?: return null
        if (candidate.isAlive) return candidate
        onDead(candidate)
    }
}

internal fun ConcurrentLinkedDeque<ChildProcess>.pollAll(): Sequence<ChildProcess> = generateSequence { poll() }
