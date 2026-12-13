package com.github.rodrigotimoteo.mutkt.domain

/**
 * A mutant and what happened to it. [detail] is a short cause, set for ERROR when one is known, for TIMEOUT, where
 * it names the deadline and where it came from, and for a KILLED whose test class failed discovery, where it is the
 * diagnostic; [killedBy] names the first failing test or container observed, and
 * only a KILLED mutant has one. [coveredBy] names the test classes that reached the mutant, in the order they ran: null
 * when it ran the whole suite, empty when no test reached it. [killKind] says how the killing test failed; only a
 * KILLED mutant has one. [reused] when the status was taken from the last run's history instead of running the tests.
 * [aborted] counts, by test class, the tests a failed assumption cut short that could have changed a SURVIVED status,
 * or a NO_COVERAGE one whose tests never started or whose coverage is unknown.
 */
public data class MutantResult(
    val mutant: Mutant,
    val status: MutantStatus,
    val detail: String? = null,
    val killedBy: String? = null,
    val coveredBy: List<String>? = null,
    val killKind: KillKind? = null,
    val reused: Boolean = false,
    val aborted: Map<String, Int> = emptyMap(),
) {
    init {
        require(killedBy == null || status == MutantStatus.KILLED) { "killedBy is only set for KILLED, not $status" }
        require(killKind == null || status == MutantStatus.KILLED) { "killKind is only set for KILLED, not $status" }
    }
}
