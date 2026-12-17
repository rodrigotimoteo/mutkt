package com.github.rodrigotimoteo.mutkt.junit.fork

import com.github.rodrigotimoteo.mutkt.application.port.Coverage
import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.application.port.RunSteps
import com.github.rodrigotimoteo.mutkt.application.port.TestId
import com.github.rodrigotimoteo.mutkt.application.port.TimedOutcome
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import java.nio.file.Path

internal const val PROTOCOL_VERSION: Int = 22

internal sealed interface ForkRequest {
    /**
     * Run the tests in [tests], in order (all when null), with [bytes] replacing the mutant's class; the
     * deadline is relative to the start of execution.
     */
    data class Run(
        val mutant: Mutant,
        val bytes: ByteArray,
        val timeoutMillis: Long,
        val tests: List<TestId>? = null,
    ) : ForkRequest {
        init {
            require(timeoutMillis > 0) { "Timeout must be positive: $timeoutMillis" }
        }

        override fun equals(other: Any?): Boolean =
            other is Run &&
                mutant == other.mutant &&
                timeoutMillis == other.timeoutMillis &&
                tests == other.tests &&
                bytes.contentEquals(other.bytes)

        override fun hashCode(): Int =
            31 * (31 * (31 * mutant.hashCode() + bytes.contentHashCode()) + timeoutMillis.hashCode()) +
                tests.hashCode()
    }

    /**
     * Run all tests against the original classes, the timeout as in [Run]; with [probed], against its classes in their
     * place, answering with their coverage.
     */
    data class Baseline(
        val timeoutMillis: Long,
        val probed: ProbedClasses? = null,
    ) : ForkRequest {
        init {
            require(timeoutMillis > 0) { "Timeout must be positive: $timeoutMillis" }
        }
    }

    data object Shutdown : ForkRequest
}

internal sealed interface ForkReply {
    /** Sent first by the child: the token of its startup file, so the parent knows the connection is its child's. */
    data class Hello(
        val token: String,
    ) : ForkReply

    /** Sent once by the child when it is ready for requests. */
    data class Ready(
        val protocolVersion: Int = PROTOCOL_VERSION,
    ) : ForkReply {
        /** Fails fast when the child speaks another protocol version. */
        fun requireCompatible() {
            if (protocolVersion != PROTOCOL_VERSION) {
                throw ForkProtocolException("Child speaks protocol $protocolVersion, expected $PROTOCOL_VERSION")
            }
        }
    }

    /** Sent last by a child that ends on a throwable of its own (exit code 3); [summary] names it on one line. */
    data class Failed(
        val summary: String,
    ) : ForkReply

    /** Sent last by a child that ends on an [OutOfMemoryError]: the heap's limit says nothing about the tests. */
    data object OutOfMemory : ForkReply

    /** Sent once per run when the tests begin: classes are loaded and linked and the tests discovered. */
    data object Started : ForkReply

    /**
     * A run's outcome and how long its tests ran, in milliseconds since Started; [retire]: do not reuse the child.
     * A baseline on probed classes carries their [coverage]; a baseline carries the first failure of each failing test
     * class in [failures], and their stack traces by test class in [traces], which travel only with failures; [skipped]
     * names the launcher extensions a baseline and the JDBC drivers a run could not load; a baseline counts the tests
     * a failed assumption cut short, by test class, in [aborted] (a run carries them in its outcome); [dirty]: an
     * earlier run's class loader was still reachable when this run began; [steps] where a run spent its time (the child
     * sends all but the start of the child, which the parent adds).
     */
    data class Result(
        val outcome: Outcome,
        val elapsedMillis: Long,
        val retire: Boolean = false,
        val coverage: Coverage? = null,
        val failures: List<Outcome.Killed> = emptyList(),
        val traces: Map<String, String> = emptyMap(),
        val skipped: List<String> = emptyList(),
        val aborted: Map<String, Int> = emptyMap(),
        val dirty: Boolean = false,
        val steps: RunSteps = RunSteps.NONE,
    ) : ForkReply
}

/** Class files with probes under [dir] (a class directory layout; a frame could not hold a large project's). */
internal data class ProbedClasses(
    val dir: Path,
)

/**
 * True when a reused child may have failed this way from what earlier runs left behind: a leak, a class that cannot be
 * found because a JVM-wide cache holds an earlier run's closed loader, a failed discovery, or any kill while an earlier
 * run's classes were still reachable ([ForkReply.Result.dirty]). A mutant can cause all but the leak too, so a fresh
 * child decides. A survivor stands. A timeout is not retried here: the use case reruns every TIMEOUT on a new child,
 * longer.
 */
internal fun ForkReply.Result.mayBeLeftover(): Boolean =
    (outcome is Outcome.Killed && (dirty || outcome.missingClass || outcome.discoveryFailure != null)) ||
        outcome == Outcome.LoadError(OUT_OF_MEMORY)

/** False when the child is not worth reusing: it timed out, or it is reused and its result is rerun on a fresh one. */
internal fun ForkReply.Result.keepsChild(reused: Boolean): Boolean =
    outcome != Outcome.Timeout && !(reused && mayBeLeftover())

/** The reply to a mutant run that took [this]. */
internal fun TimedOutcome.toReply(
    skipped: List<String>,
    dirty: Boolean,
    retire: Boolean,
) = ForkReply.Result(outcome, elapsed.inWholeMilliseconds, retire, skipped = skipped, dirty = dirty, steps = steps)
