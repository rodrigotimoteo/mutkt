package com.github.rodrigotimoteo.mutkt.application

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SamplingTest {
    private val mutants = (0 until 100).map { mutant(className = "a.C${it % 4}", ordinal = it) }

    private fun keptOf(
        first: Int,
        ratio: Double,
    ) = mutants
        .take(first)
        .sample(ratio)
        .kept
        .toSet()

    @Test
    fun `keeps the rounded up ratio of the mutants in their order`() {
        val (kept, leftOut) = mutants.sample(0.2)

        assertEquals(20, kept.size)
        assertEquals(80, leftOut)
        assertEquals(mutants.filter { it in kept }, kept)
        assertEquals(
            1,
            mutants
                .take(3)
                .sample(0.1)
                .kept.size,
        )
    }

    @Test
    fun `the same mutants give the same sample, whatever the order they come in`() {
        assertEquals(mutants.sample(0.3), mutants.sample(0.3))
        assertEquals(
            mutants.sample(0.3).kept.toSet(),
            mutants
                .reversed()
                .sample(0.3)
                .kept
                .toSet(),
        )
    }

    @Test
    fun `a mutant chosen from a larger sample stays when the sample grows`() {
        assertTrue(mutants.sample(0.5).kept.containsAll(mutants.sample(0.2).kept))
    }

    @Test
    fun `raising the ratio only adds mutants, for any number of mutants`() {
        val ratios = listOf(0.05, 0.1, 0.25, 0.5, 0.9)

        (1..100).forEach { n ->
            val kept = ratios.map { keptOf(n, it) }

            kept.zipWithNext().forEach { (lower, higher) -> assertTrue(higher.containsAll(lower), "n=$n") }
        }
    }

    // Documents the limit of the guarantee: the cut is by rank, so a new mutant can push a kept one out.
    @Test
    fun `adding a mutant at a fixed ratio can drop a mutant that was kept`() {
        val dropped =
            (1 until 100).filter { n ->
                !keptOf(n + 1, 0.5).containsAll(keptOf(n, 0.5))
            }

        assertTrue(dropped.isNotEmpty())
    }

    @Test
    fun `no ratio or the whole is no sample`() {
        assertEquals(Limited(mutants, 0), mutants.sample(null))
        assertSame(mutants, mutants.sample(1.0).kept)
    }

    @Test
    fun `round robin takes one mutant of each class in turn, classes by name`() {
        val list =
            listOf(
                mutant("b.B", ordinal = 0),
                mutant("a.A", ordinal = 1),
                mutant("a.A", ordinal = 2),
                mutant("a.A", ordinal = 3),
                mutant("b.B", ordinal = 4),
            )

        assertEquals(listOf(1, 0, 2, 4, 3), roundRobin(list))
    }
}
