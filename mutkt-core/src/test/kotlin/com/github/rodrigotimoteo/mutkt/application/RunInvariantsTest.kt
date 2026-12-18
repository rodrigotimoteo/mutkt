package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.application.port.TestId
import com.github.rodrigotimoteo.mutkt.domain.KillKind
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantId
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private val OPERATORS = setOf("arithmetic")

private fun site(
    className: String,
    ordinal: Int,
): Mutant {
    val op = OperatorId("arithmetic")
    val file = className.substringAfterLast('.') + ".kt"
    // Line n holds site n - 1.
    return Mutant(MutantId(op, className, "m", "()V", ordinal), op, className, "m", "()V", ordinal + 1, "d", file)
}

// What a mutant's tests do is a function of the mutant alone, so any two schedules must give the same report.
private fun behavior(mutant: Mutant): Outcome {
    val test = TestId("a.T${mutant.id.ordinal % 3}")
    return when (mutant.id.ordinal % 7) {
        0, 1 -> Outcome.Killed("${test.className}.t", KillKind.ASSERTION, test = test)
        2 -> Outcome.Survived
        3 -> Outcome.Timeout
        4 -> Outcome.NoTests
        5 -> Outcome.LoadError("bad")
        else -> Outcome.Killed("${test.className}.t", KillKind.EXCEPTION, "timed out", test)
    }
}

// INV-03 and INV-04 of docs/invariants.md.
class RunInvariantsTest {
    private val clock = FakeClock()

    @Test
    fun `one thread and many give the same results for kills, survivors, timeouts, errors and flaky kills`() {
        val mutants = (0 until 8).flatMap { c -> (0 until 15).map { site("a.C$c", it) } }
        val classes = mutants.map { it.className }.distinct().map(::classFile)

        fun run(threads: Int): MutationReport =
            RunMutationAnalysis(
                FakeClassSource(classes),
                FakeGenerator(mutants),
                FakeInstrumenter(),
                // a.T1 also fails on the original classes, so its kills are errors.
                FakeExecutor(
                    original = { tests ->
                        if (tests?.any { it.className == "a.T1" } ==
                            true
                        ) {
                            FLAKY
                        } else {
                            Outcome.Survived
                        }
                    },
                    behavior = ::behavior,
                ),
                RecordingWriter(),
                AnalysisConfig(ClassFilters(), TimeoutSetting(7.seconds), threads),
            ).run()

        val one = run(1)

        assertEquals(MutantStatus.entries.toSet(), one.results.map { it.status }.toSet())
        assertEquals(one, run(8))
    }

    // Every way of leaving a mutant out is on: a count missing from the sum would show.
    private fun runAll(mutants: List<Mutant>): MutationReport =
        RunMutationAnalysis(
            FakeClassSource(mutants.map { it.className }.distinct().map(::classFile)),
            FakeGenerator(mutants, knownOperators = OPERATORS),
            FakeInstrumenter(),
            FakeExecutor {
                clock.now += 1.minutes
                Outcome.Survived
            },
            RecordingWriter(),
            AnalysisConfig(
                ClassFilters(maxMutantsPerClass = 4),
                TimeoutSetting(7.seconds),
                1,
                // Lines 7 and 8 are outside the change.
                since = ChangeScope("main", lines = { _, _ -> listOf(1..6) }) { _, _ -> true },
                sampleRatio = 0.5,
                timeBudget = 3.minutes,
                exclusions = listOf(Exclusion(Glob("a.C1"), Glob("m"), null, 2..2, "why", 1)),
            ),
            sources = FakeSources(mapOf("a.C0" to listOf("a + b // mutkt:ignore"))),
            clock = clock,
        ).run()

    @Test
    fun `every discovered mutant is in a result or counted as left out, by the one reason that left it out`() {
        val mutants = (0 until 4).flatMap { c -> (0 until 8).map { site("a.C$c", it) } }
        val report = runAll(mutants)
        val left =
            listOf(
                report.outsideChangedLines,
                report.ignored.size,
                report.omitted,
                report.sample?.leftOut,
                report.budget?.notEvaluated,
            )

        assertTrue(left.all { (it ?: 0) > 0 } && report.results.isNotEmpty(), "$left, ${report.results.size}")
        assertEquals(mutants.size, report.results.size + left.sumOf { it ?: 0 })
        assertEquals(
            report.results.size,
            report.results
                .map { it.mutant.id }
                .toSet()
                .size,
        )
        assertTrue(report.results.all { it.mutant in mutants })
    }
}

private val FLAKY = Outcome.Killed("a.T1.t", KillKind.ASSERTION, test = TestId("a.T1"))
