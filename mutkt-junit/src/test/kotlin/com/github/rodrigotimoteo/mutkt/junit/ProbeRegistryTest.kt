package com.github.rodrigotimoteo.mutkt.junit

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

private const val ROUNDS = 200_000

class ProbeRegistryTest {
    @Test
    fun `an entry that another thread sets while the probes are drained is not lost`() {
        val name = "race.Target"
        val probes = probes(name, 1)
        val asked = AtomicInteger()
        val written = AtomicInteger()
        val writer =
            thread {
                for (round in 1..ROUNDS) {
                    while (asked.get() < round) Thread.onSpinWait()
                    probes[0] = true
                    written.set(round)
                }
            }
        var seen = 0
        for (round in 1..ROUNDS) {
            asked.set(round)
            var reached = false
            while (written.get() < round) reached = drainProbes(name).reached || reached
            if (drainProbes(name).reached || reached) seen++
        }
        writer.join()

        assertEquals(ROUNDS, seen)
    }
}
