package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.time.Duration.Companion.seconds

// A test cut short by a failed assumption is no kill, but it checked nothing, so the run counts it by test class.
private const val ONE_GATED =
    "class CalcTest { @Test fun gated() { Assumptions.assumeTrue(false) }\n" +
        "@Test fun adds() { assertEquals(5, Calc().add(2, 3)) } }"

// The mutant (a - b) makes the assumption false, so no test starts.
private const val ALL_GATED =
    "class CalcTest { companion object { " +
        "@BeforeAll @JvmStatic fun gate() { Assumptions.assumeTrue(Calc().add(2, 3) == 5) } }\n" +
        "@Test fun one() {} @Test fun two() {} }"

// Both tests run before the assumption fails, so only the class itself was cut short.
private const val GATED_AFTER =
    "class CalcTest { companion object { " +
        "@AfterAll @JvmStatic fun gate() { Assumptions.assumeTrue(false) } }\n" +
        "@Test fun one() {} @Test fun two() {} }"

@Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class JUnitTestExecutorAbortTest {
    @TempDir
    lateinit var dir: Path

    private val executors = mutableListOf<AutoCloseable>()

    @AfterEach
    fun closeExecutors() = executors.forEach { it.close() }

    private fun executor(tests: String) = executorFor("$IMPORTS$CALC\n$tests").also { executors += it }

    @Test
    fun `a passing run names the tests a failed assumption cut short`() {
        val outcome = executor(ONE_GATED).run(mutantOf(), mutantBytes(CALC), deadline)

        assertEquals(Outcome.Aborted(mapOf("CalcTest" to 1)), outcome)
    }

    @Test
    fun `a failing test still kills when another was cut short`() {
        assertKilledBy("CalcTest.adds", executor(ONE_GATED).run(mutantOf(), mutantBytes(), deadline))
    }

    @Test
    fun `a class assumption the mutant fails counts its tests though none started`() {
        val outcome = executor(ALL_GATED).run(mutantOf(), mutantBytes(), deadline)

        assertEquals(Outcome.Aborted(mapOf("CalcTest" to 2), ran = false), outcome)
    }

    @Test
    fun `a container cut short after its tests ran does not count them as skipped`() {
        val outcome = executor(GATED_AFTER).run(mutantOf(), mutantBytes(CALC), deadline)

        assertEquals(Outcome.Aborted(mapOf("CalcTest" to 1)), outcome)
    }

    @Test
    fun `the baseline stays green and counts the tests cut short apart`() {
        val baseline = executor(ONE_GATED).baseline(deadline)

        assertEquals(Outcome.Survived to mapOf("CalcTest" to 1), baseline.outcome to baseline.aborted)
    }

    @Test
    fun `a forked test JVM reports them for the baseline and for a mutant`() {
        val pool = ForkedTestExecutor(forkSettingsFor(dir, ONE_GATED)).also { executors += it }

        assertEquals(mapOf("CalcTest" to 1), pool.baseline(60.seconds).aborted)
        assertEquals(
            Outcome.Aborted(mapOf("CalcTest" to 1)),
            pool.run(mutantOf(), mutantBytes(CALC), 60.seconds),
        )
    }
}
