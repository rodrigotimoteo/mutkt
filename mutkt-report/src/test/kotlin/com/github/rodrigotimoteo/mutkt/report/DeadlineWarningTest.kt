package com.github.rodrigotimoteo.mutkt.report

import com.github.rodrigotimoteo.mutkt.domain.DeadlineCap
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class DeadlineWarningTest {
    private val configured = DeadlineCap(60.seconds, 20.seconds, 84.seconds)
    private val default = DeadlineCap(10.minutes, 150.seconds, 604.seconds, isDefault = true)

    @Test
    fun `a configured timeoutMs is named with its value`() =
        assertEquals(
            "Per-mutant deadline capped at timeoutMs (60.0s); the tests took 20.0s, " +
                "so slow mutants may end in TIMEOUT: set timeoutMs to at least 84000",
            deadlineWarning(configured),
        )

    @Test
    fun `a default timeoutMs is named by the bound the run used, not as the setting`() =
        assertEquals(
            "Per-mutant deadline capped at 600.0s, the most a default timeoutMs allows; the tests took 150.0s, " +
                "so slow mutants may end in TIMEOUT: set timeoutMs to at least 604000",
            deadlineWarning(default),
        )

    @Test
    fun `the failure of a run where no mutant ran names the bound, the tests and the value that fits`() {
        assertEquals(
            "timeoutMs (60.0s) is shorter than the tests (about 20.0s), so no mutant ran: " +
                "set timeoutMs to at least 84000, see the report",
            cappedFailure(configured),
        )
        assertEquals(
            "The most a default timeoutMs allows (600.0s) is shorter than the tests (about 150.0s), " +
                "so no mutant ran: set timeoutMs to at least 604000, see the report",
            cappedFailure(default),
        )
    }
}
