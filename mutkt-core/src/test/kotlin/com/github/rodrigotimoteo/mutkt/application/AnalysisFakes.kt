package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.Baseline
import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.application.port.ClassSource
import com.github.rodrigotimoteo.mutkt.application.port.Coverage
import com.github.rodrigotimoteo.mutkt.application.port.CoverageInstrumenter
import com.github.rodrigotimoteo.mutkt.application.port.History
import com.github.rodrigotimoteo.mutkt.application.port.Instrumented
import com.github.rodrigotimoteo.mutkt.application.port.MutantGenerator
import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.application.port.Probe
import com.github.rodrigotimoteo.mutkt.application.port.ReportWriter
import com.github.rodrigotimoteo.mutkt.application.port.ResultHistory
import com.github.rodrigotimoteo.mutkt.application.port.RunSteps
import com.github.rodrigotimoteo.mutkt.application.port.SourceLookup
import com.github.rodrigotimoteo.mutkt.application.port.TestExecutor
import com.github.rodrigotimoteo.mutkt.application.port.TestId
import com.github.rodrigotimoteo.mutkt.application.port.TimedOutcome
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantId
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import java.util.Collections
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private val OPERATOR = OperatorId("op")

internal fun mutant(
    className: String = "a.Foo",
    method: String = "m",
    ordinal: Int = 0,
) = Mutant(MutantId(OPERATOR, className, method, "()V", ordinal), OPERATOR, className, method, "()V", 1, "d")

internal fun classFile(name: String) = ClassFile(name, name.toByteArray())

// The reason of a kill whose test also fails on the original classes.
internal fun untrustedKill(test: String) =
    "$test killed the mutant but also fails on the original classes when run alone, so the kill is not trusted"

/** A clock that moves only when a test sets [now], or a port's [onCall] hook advances it. */
internal class FakeClock : TimeSource {
    @Volatile
    var now = Duration.ZERO

    override fun markNow(): TimeMark =
        object : TimeMark {
            private val at = now

            override fun elapsedNow() = now - at
        }
}

internal class FakeClassSource(
    private val classes: List<ClassFile>,
    private val onCall: () -> Unit = {},
) : ClassSource {
    override fun classes() = classes.also { onCall() }
}

@Suppress("LongParameterList")
internal class FakeGenerator(
    private val mutants: List<Mutant>,
    private val failing: Set<Mutant> = emptySet(),
    private val failure: Throwable = IllegalStateException("cannot materialize"),
    private val unplaced: Set<String> = emptySet(),
    private val skipped: Map<String, Int> = emptyMap(),
    private val onDiscover: () -> Unit = {},
    override val knownOperators: Set<String> = emptySet(),
    override val enabledOperators: Set<String> = knownOperators,
) : MutantGenerator {
    val counted = ConcurrentLinkedQueue<Set<String>>()

    val discovered = ConcurrentLinkedQueue<List<String>>()
    val known = ConcurrentLinkedQueue<List<String>>()

    override fun discover(
        classes: List<ClassFile>,
        targets: List<ClassFile>,
    ): List<Mutant> {
        onDiscover()
        known += classes.map { it.name }
        discovered += targets.map { it.name }
        return mutants.filter { m -> targets.any { it.name == m.className } }
    }

    override fun skippedIn(classNames: Set<String>): Map<String, Int> {
        counted += classNames
        return skipped
    }

    override fun materialize(mutant: Mutant): ByteArray {
        if (mutant in failing) throw failure
        return mutant.id.toString().toByteArray()
    }

    override fun sourceFile(target: ClassFile): String? =
        if (target.name in unplaced) null else target.name.substringAfterLast('.') + ".kt"
}

/** The lines of one source file per class, whatever the file name. */
internal class FakeSources(
    private val lines: Map<String, List<String>>,
) : SourceLookup {
    override fun lineText(
        className: String,
        sourceFile: String?,
        line: Int,
    ) = lines[className]?.getOrNull(line - 1)

    override fun sourceText(
        className: String,
        sourceFile: String?,
    ) = lines[className]?.joinToString("\n")

    override fun relativePath(
        className: String,
        sourceFile: String?,
    ): String? = null
}

/** Returns [probes] and the [probed] classes, and records what it was asked to instrument. */
internal class FakeInstrumenter(
    private val probes: Map<MutantId, Probe> = emptyMap(),
    private val unprobed: Set<String> = emptySet(),
    private val probed: List<String> = emptyList(),
    private val runOnce: Set<MutantId> = emptySet(),
    private val onInstrument: () -> Unit = {},
) : CoverageInstrumenter {
    val calls = ConcurrentLinkedQueue<Pair<List<String>, List<Mutant>>>()
    val made = ConcurrentLinkedQueue<Instrumented>()

    override fun instrument(
        classes: List<ClassFile>,
        mutants: List<Mutant>,
    ): Instrumented {
        onInstrument()
        calls += classes.map { it.name } to mutants
        return Instrumented(probed.map(::classFile), probes, unprobed, runOnce).also { made += it }
    }
}

// The default baseline time is longer than any configured timeout, so mutants get the timeout unless a test sets it.
// A baseline on instrumented classes answers [instrumentedBaseline] (else [baseline]) with [coverage]. A run that gets
// the original bytes of the mutant's class (see [classFile]) answers [original]. The instrumented baseline's failures
// are [probedFailures], else its outcome when that is a kill, with [probedTraces].
@Suppress("LongParameterList")
internal class FakeExecutor(
    private val baseline: () -> Outcome = { Outcome.Survived },
    private val baselineElapsed: Duration = 1.seconds,
    private val coverage: Coverage? = null,
    private val instrumentedBaseline: () -> Outcome = baseline,
    private val original: (List<TestId>?) -> Outcome = { Outcome.Survived },
    private val probedFailures: List<Outcome.Killed> = emptyList(),
    private val probedTraces: Map<String, String> = emptyMap(),
    private val baselineAborted: Map<String, Int> = emptyMap(),
    private val steps: (Mutant) -> RunSteps = { RunSteps.NONE },
    private val isolatedSteps: RunSteps? = null,
    private val behavior: (Mutant) -> Outcome = { Outcome.Survived },
) : TestExecutor {
    val baselines = ConcurrentLinkedQueue<Duration>()
    val baselineInputs: MutableList<Instrumented?> = Collections.synchronizedList(mutableListOf())
    val threads = ConcurrentLinkedQueue<Thread>()
    val received = ConcurrentLinkedQueue<Triple<Mutant, String, Duration>>()
    val selections = ConcurrentLinkedQueue<Pair<Mutant, List<TestId>?>>()
    val isolated = ConcurrentLinkedQueue<Pair<Mutant, List<TestId>?>>()

    override fun run(
        mutant: Mutant,
        bytes: ByteArray,
        deadline: Duration,
        tests: List<TestId>?,
    ): Outcome {
        threads += Thread.currentThread()
        received += Triple(mutant, String(bytes), deadline)
        selections += mutant to tests
        return if (String(bytes) == mutant.className) original(tests) else behavior(mutant)
    }

    override fun runIsolated(
        mutant: Mutant,
        bytes: ByteArray,
        deadline: Duration,
        tests: List<TestId>?,
    ): Outcome {
        isolated += mutant to tests
        return run(mutant, bytes, deadline, tests)
    }

    override fun runTimed(
        mutant: Mutant,
        bytes: ByteArray,
        deadline: Duration,
        tests: List<TestId>?,
        isolated: Boolean,
    ): TimedOutcome {
        val outcome = if (isolated) runIsolated(mutant, bytes, deadline, tests) else run(mutant, bytes, deadline, tests)
        return TimedOutcome(outcome, Duration.ZERO, if (isolated) isolatedSteps ?: steps(mutant) else steps(mutant))
    }

    override fun baseline(
        deadline: Duration,
        instrumented: Instrumented?,
    ): Baseline {
        baselines += deadline
        baselineInputs += instrumented
        if (instrumented == null) return Baseline(baseline(), baselineElapsed)
        val outcome = instrumentedBaseline()
        val failures = probedFailures.ifEmpty { listOfNotNull(outcome as? Outcome.Killed) }
        return Baseline(outcome, baselineElapsed, coverage, failures, probedTraces, baselineAborted)
    }
}

/** Reads the last history written, else [stored]. */
internal class MemoryHistory(
    private val stored: History? = null,
) : ResultHistory {
    val written = ConcurrentLinkedQueue<History>()

    override fun read(): History? = written.lastOrNull() ?: stored

    override fun write(history: History) {
        written += history
    }
}

internal class RecordingWriter(
    private val onWrite: () -> Unit = {},
) : ReportWriter {
    val written = ConcurrentLinkedQueue<MutationReport>()

    override fun write(report: MutationReport) {
        onWrite()
        written += report
    }
}
