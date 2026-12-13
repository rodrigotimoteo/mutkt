package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Duration.Companion.seconds

private val LIVE_INTERVAL = 15.seconds
private const val PERCENT = 100
private const val STEP_DIVISOR = 20

// Plain lines, no cursor control, so a CI log stays readable. [live] gets a line about every 15 s (also while no
// mutant finishes) or 5% of the mutants and a last one, even when the run ends early; [classDone] one when the last
// mutant of a class finishes. Called on one thread.
internal class RunProgress(
    private val nanoTime: () -> Long,
    private val live: (String) -> Unit,
    private val classDone: (String) -> Unit,
) {
    private val results = mutableListOf<MutantResult>()
    private val perClass = mutableMapOf<String, MutableList<MutantResult>>()
    private val expected = mutableMapOf<String, Int>()
    private var total = 0
    private var started = 0L
    private var lastLine = 0L
    private var lastDone = 0

    fun start(mutants: List<Mutant>) {
        total = mutants.size
        started = nanoTime()
        lastLine = started
        mutants.groupingBy { it.className }.eachCountTo(expected)
    }

    fun finished(result: MutantResult) {
        results += result
        val name = result.mutant.className
        val own = perClass.getOrPut(name) { mutableListOf() }.also { it += result }
        if (own.size == expected[name]) classDone(classLine(name, own))
        val now = nanoTime()
        val step = maxOf(1, total / STEP_DIVISOR)
        if (results.size == total || results.size - lastDone >= step || (now - lastLine).nanoseconds >= LIVE_INTERVAL) {
            lastLine = now
            lastDone = results.size
            live(liveLine((now - started).nanoseconds))
        }
    }

    // Long runs and confirmations finish no mutant for a while: the line is repeated, so the run reads as alive.
    fun waiting() {
        val now = nanoTime()
        if ((now - lastLine).nanoseconds < LIVE_INTERVAL) return
        lastLine = now
        live(liveLine((now - started).nanoseconds))
    }

    // A time budget ends the run before the last mutant, so the counts are given once more.
    fun end() {
        if (results.size < total) live(liveLine((nanoTime() - started).nanoseconds, stopped = true))
    }

    private fun liveLine(
        elapsed: Duration,
        stopped: Boolean = false,
    ): String {
        val done = results.size
        val counts = results.groupingBy { it.status }.eachCount()
        val statuses =
            (
                listOf(
                    "killed" to MutantStatus.KILLED,
                    "survived" to MutantStatus.SURVIVED,
                    "timeout" to MutantStatus.TIMEOUT,
                    "no coverage" to MutantStatus.NO_COVERAGE,
                ) + listOfNotNull(("error" to MutantStatus.ERROR).takeIf { it.second in counts })
            ).joinToString(" ") { (label, status) -> "$label ${counts[status] ?: 0}" }
        val left =
            when {
                done == total || done == 0 -> ""
                stopped -> ", time budget spent"
                else -> ", about ${(elapsed / done * (total - done)).approximate()} left"
            }
        return "MutKt: $done/$total mutants (${done * PERCENT / total}%) | $statuses | elapsed ${elapsed.exact()}$left"
    }

    private fun classLine(
        className: String,
        own: List<MutantResult>,
    ): String {
        val scored = own.count { it.status != MutantStatus.ERROR }
        val detected = own.count { it.status == MutantStatus.KILLED || it.status == MutantStatus.TIMEOUT }
        val score = if (scored == 0) "n/a" else "${(detected * PERCENT.toDouble() / scored).roundToInt()}%"
        val survived = own.count { it.status == MutantStatus.SURVIVED }
        val noun = if (own.size == 1) "mutant" else "mutants"
        return "${className.substringAfterLast('.')} ${own.size} $noun, $score ($survived survived)"
    }
}

private fun Duration.exact(): String =
    toComponents { hours, minutes, seconds, _ ->
        when {
            hours > 0 -> "${hours}h${two(minutes)}m"
            minutes > 0 -> "${minutes}m${two(seconds)}s"
            else -> "${seconds}s"
        }
    }

private fun two(n: Number): String = n.toString().padStart(2, '0')

// A forecast: whole minutes once it is a minute or more.
private fun Duration.approximate(): String =
    if (this < 1.minutes) {
        exact()
    } else {
        (this + 30.seconds)
            .inWholeMinutes.minutes
            .exact()
            .removeSuffix("00s")
    }
