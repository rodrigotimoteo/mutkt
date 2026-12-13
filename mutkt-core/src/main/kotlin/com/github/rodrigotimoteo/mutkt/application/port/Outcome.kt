package com.github.rodrigotimoteo.mutkt.application.port

import com.github.rodrigotimoteo.mutkt.domain.KillKind

/** Result of running the tests against one mutant; mapping it to a `MutantStatus` is the use case's job. */
public sealed interface Outcome {
    /** A test failed; [by] names the first failure observed: class and method, plus the invocation when known. */
    public data class Killed(
        val by: String,
        /** How that failure happened; a child process that died is an exception. */
        val kind: KillKind,
        /** The first failure's `toString()` on one line, capped; null when a child process died. */
        val cause: String? = null,
        /** The test class that failed; null when none is known, as when a child process died. */
        val test: TestId? = null,
        /** True when a `ClassNotFoundException` is in the failure's cause chain; a reused child reruns such a kill. */
        val missingClass: Boolean = false,
        /**
         * Set when the test class [by] failed discovery, not a test of it: `Discovering <class> failed: ...` with every
         * cause, cut when very long; the report shows it as the reason.
         */
        val discoveryFailure: String? = null,
    ) : Outcome

    public data object Survived : Outcome

    /**
     * No test failed, but a failed assumption cut some short, counted by test class in [tests]; [ran] is false when no
     * test started, which a mutant run also answers, with [tests] empty, when every selected test was skipped or
     * disabled.
     */
    public data class Aborted(
        val tests: Map<String, Int>,
        val ran: Boolean = true,
    ) : Outcome

    /** No test exercised the mutant. */
    public data object NoTests : Outcome

    /** The mutant could not be loaded or run. */
    public data class LoadError(
        val message: String,
    ) : Outcome

    public data object Timeout : Outcome
}
