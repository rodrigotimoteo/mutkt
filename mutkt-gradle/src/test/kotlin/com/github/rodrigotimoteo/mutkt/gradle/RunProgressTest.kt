package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantId
import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus.ERROR
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus.KILLED
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus.NO_COVERAGE
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus.SURVIVED
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus.TIMEOUT
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class RunProgressTest {
    private var now = Duration.ZERO
    private val live = mutableListOf<String>()
    private val classes = mutableListOf<String>()
    private val progress = RunProgress({ now.inWholeNanoseconds }, live::add, classes::add)

    private fun mutant(
        className: String,
        ordinal: Int,
    ): Mutant {
        val op = OperatorId("arithmetic")
        return Mutant(MutantId(op, className, "m", "()V", ordinal), op, className, "m", "()V", 1, "d")
    }

    private fun start(vararg perClass: Pair<String, Int>): List<Mutant> =
        perClass.flatMap { (name, n) -> (0 until n).map { mutant(name, it) } }.also(progress::start)

    private fun finish(
        mutant: Mutant,
        status: MutantStatus,
        after: Duration = Duration.ZERO,
    ) {
        now += after
        progress.finished(MutantResult(mutant, status))
    }

    @Test
    fun `a line every five percent counts the statuses and forecasts the time left`() {
        val mutants = start("a.A" to 40)
        finish(mutants[0], KILLED, 6.seconds)
        assertEquals(emptyList<String>(), live)
        finish(mutants[1], SURVIVED, 6.seconds)
        assertEquals(
            listOf(
                "MutKt: 2/40 mutants (5%) | killed 1 survived 1 timeout 0 no coverage 0 | elapsed 12s, about 4m left",
            ),
            live,
        )
    }

    @Test
    fun `a line when fifteen seconds passed since the last one, with error only when there is one`() {
        val mutants = start("a.A" to 400)
        finish(mutants[0], ERROR, 14.seconds)
        assertEquals(emptyList<String>(), live)
        finish(mutants[1], TIMEOUT, 2.seconds)
        finish(mutants[2], NO_COVERAGE)
        assertEquals(
            listOf(
                "MutKt: 2/400 mutants (0%) | killed 0 survived 0 timeout 1 no coverage 0 error 1 | " +
                    "elapsed 16s, about 53m left",
            ),
            live,
        )
    }

    @Test
    fun `while no mutant finishes the line repeats every fifteen seconds, with no forecast before the first`() {
        start("a.A" to 4)
        now += 14.seconds
        progress.waiting()
        now += 1.seconds
        progress.waiting()
        progress.waiting()
        assertEquals(
            listOf("MutKt: 0/4 mutants (0%) | killed 0 survived 0 timeout 0 no coverage 0 | elapsed 15s"),
            live,
        )
    }

    @Test
    fun `the last line has no forecast and long times read in hours and minutes`() {
        val mutants = start("a.A" to 2)
        finish(mutants[0], KILLED, 1.minutes)
        finish(mutants[1], KILLED, 62.minutes)
        assertEquals(
            "MutKt: 2/2 mutants (100%) | killed 2 survived 0 timeout 0 no coverage 0 | elapsed 1h03m",
            live.last(),
        )
    }

    @Test
    fun `a run stopped early ends with the final counts and no forecast`() {
        val mutants = start("a.A" to 40)
        finish(mutants[0], KILLED, 6.seconds)
        now += 1.minutes

        progress.end()

        assertEquals(
            listOf(
                "MutKt: 1/40 mutants (2%) | killed 1 survived 0 timeout 0 no coverage 0 | " +
                    "elapsed 1m06s, time budget spent",
            ),
            live,
        )
    }

    @Test
    fun `the end of a complete run or of one without mutants adds no line`() {
        progress.end()
        val mutants = start("a.A" to 1)
        finish(mutants[0], KILLED)

        progress.end()

        assertEquals(1, live.size)
    }

    @Test
    fun `a class line comes when its last mutant finishes, scored without errors`() {
        val mutants = start("a.A" to 4, "a.b.B" to 1)
        val (a, b) = mutants.partition { it.className == "a.A" }
        finish(a[0], KILLED)
        finish(a[1], SURVIVED)
        finish(b[0], ERROR)
        assertEquals(listOf("B 1 mutant, n/a (0 survived)"), classes)
        finish(a[2], TIMEOUT)
        finish(a[3], SURVIVED)
        assertEquals(listOf("B 1 mutant, n/a (0 survived)", "A 4 mutants, 50% (2 survived)"), classes)
    }
}
