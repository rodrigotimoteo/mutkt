package com.github.rodrigotimoteo.mutkt.application.port

import com.github.rodrigotimoteo.mutkt.domain.Mutant
import kotlin.time.Duration

/** Runs the project's tests against a mutant; throws [TestExecutionStopped] when it cannot continue. */
public interface TestExecutor {
    /**
     * Runs the tests in [tests], class by class in that order (all when null), with [bytes] replacing the mutant's
     * class.
     * [deadline] is a timeout measured from the start of test execution, not class loading.
     */
    public fun run(
        mutant: Mutant,
        bytes: ByteArray,
        deadline: Duration,
        tests: List<TestId>? = null,
    ): Outcome

    /**
     * Like [run], isolated as far as this executor can from what earlier runs left behind (a running thread, a bound
     * port, a JVM-wide setting): one that forks test JVMs uses a new JVM; one that runs tests in its own JVM gives only
     * a new class loader, so JVM-wide state is still shared.
     */
    public fun runIsolated(
        mutant: Mutant,
        bytes: ByteArray,
        deadline: Duration,
        tests: List<TestId>?,
    ): Outcome

    /**
     * [run], or [runIsolated] when [isolated], with the time of its steps. An executor that does not measure them
     * answers zero [TimedOutcome.elapsed] and [RunSteps.NONE].
     */
    public fun runTimed(
        mutant: Mutant,
        bytes: ByteArray,
        deadline: Duration,
        tests: List<TestId>?,
        isolated: Boolean = false,
    ): TimedOutcome =
        TimedOutcome(
            if (isolated) runIsolated(mutant, bytes, deadline, tests) else run(mutant, bytes, deadline, tests),
            Duration.ZERO,
        )

    /**
     * Runs all tests against the original classes, in the same environment as [run]; [deadline] as there.
     * Anything but [Outcome.Survived] or [Outcome.NoTests] means the suite is not green; tests a failed assumption cut
     * short are counted in [Baseline.aborted], not in the outcome.
     * With [instrumented] its classes replace the originals and [Baseline.coverage] tells which probes each test class
     * reached; it is null when this executor cannot read them.
     */
    public fun baseline(
        deadline: Duration,
        instrumented: Instrumented? = null,
    ): Baseline
}
