package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.junit.fork.ForkReply

private const val LIMIT = 5

internal const val ALWAYS_DIRTY = "children are always dirty here, running each mutant on a fresh JVM"

/**
 * Counts the first attempts on reused children that came back dirty. After [LIMIT] in a row, if their mean run took at
 * least as long as the mean start of a child, [exhausted] turns true for good and runs started from then on use a fresh
 * child each. A kill then costs one start plus one run instead of two of each, which pays only when kills are at most
 * half the runs; a run shorter than a start would make a fresh child per run slower.
 */
internal class DirtyStreak(
    private val startCost: (Long) -> Long = { it },
) {
    private var streak = 0
    private var streakMillis = 0L
    private var starts = 0
    private var startMillis = 0L

    @Volatile
    var exhausted = false
        private set

    /** Records the cold start of a child; [startCost] lets a test pin it. */
    @Synchronized
    fun started(millis: Long) {
        starts++
        startMillis += startCost(millis)
    }

    /** Records one first attempt; true for the one call that switches. A clean one starts the count again. */
    @Synchronized
    fun record(first: ForkReply.Result): Boolean {
        if (!first.dirty) {
            streak = 0
            streakMillis = 0
        } else {
            streak++
            streakMillis += first.elapsedMillis
        }
        val switch = first.dirty && streak >= LIMIT && streakMillis * starts >= startMillis * streak && !exhausted
        exhausted = exhausted || switch
        return switch
    }
}
