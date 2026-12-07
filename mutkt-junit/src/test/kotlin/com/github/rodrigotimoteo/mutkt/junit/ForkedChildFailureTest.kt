package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.time.Duration.Companion.seconds

// A throwable that escapes the child's run (here a launcher session listener's, once the tests ran) is MutKt's
// failure, not the mutant's: it ends the child with exit code 3, which must not read as a kill.
@Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ForkedChildFailureTest {
    @TempDir
    lateinit var dir: Path

    private var executor: ForkedTestExecutor? = null

    @AfterEach
    fun closeExecutor() {
        executor?.close()
    }

    private fun pool(calcTest: String = CALC_TEST): ForkedTestExecutor {
        val settings = forkSettingsFor(dir, "$LISTENER\n$calcTest")
        val services = settings.testClassDir.resolve("META-INF/services")
        Files.createDirectories(services)
        Files.writeString(services.resolve("org.junit.platform.launcher.LauncherSessionListener"), "FailsOnClose\n")
        return ForkedTestExecutor(settings).also { executor = it }
    }

    @Test
    fun `a failure escaping a mutant's run is an error that names it, not a kill`() {
        val error = assertThrows<IllegalStateException> { pool().run(mutantOf(), mutantBytes(), 60.seconds) }
        assertFirstLineNames(error, "Forked test JVM failed (exit code 3) while running a mutant: $SUMMARY")
    }

    @Test
    fun `a failure escaping the baseline names it`() {
        val error = assertThrows<IllegalStateException> { pool().baseline(60.seconds, null) }
        assertFirstLineNames(error, "Forked test JVM failed (exit code 3) while running the baseline: $SUMMARY")
    }

    @Test
    fun `a reused child's failure is retried once on a fresh child`() {
        val pool = pool(ARMED_BY_MUTANT)
        assertEquals(Outcome.Survived, pool.run(mutantOf(), mutantBytes(CALC), 60.seconds))

        val error = assertThrows<IllegalStateException> { pool.run(mutantOf(), mutantBytes(), 60.seconds) }
        assertFirstLineNames(error, "Forked test JVM failed (exit code 3) while running a mutant: $SUMMARY")
        assertEquals(2, pool.startedChildren)
    }

    // Without a Failed frame, exit code 3 is the mutant's own exit.
    @Test
    fun `a mutant's System exit with code 3 is still a kill`() {
        val exit = mutantBytes("class Calc { fun add(a: Int, b: Int): Int { System.exit(3); return 0 } }")
        assertKilledBy("JVM exit 3", pool(PLAIN_CALC_TEST).run(mutantOf(), exit, 60.seconds))
    }

    // A child too short of memory to send its OutOfMemory frame ends with this code alone.
    @Test
    fun `a child that exits with the out of memory status is an error, not a kill`() {
        val body = "Runtime.getRuntime().halt(117); return 0"
        val halt = mutantBytes("class Calc { fun add(a: Int, b: Int): Int { $body } }")
        val outcome = pool(PLAIN_CALC_TEST).run(mutantOf(), halt, 60.seconds)
        assertEquals(Outcome.LoadError("the test JVM ran out of memory"), outcome)
    }

    // The first line, before the output tail, is what an ERROR's statusReason shows.
    private fun assertFirstLineNames(
        error: IllegalStateException,
        expected: String,
    ) {
        val message = error.message.orEmpty()
        assertTrue(message.lineSequence().first().startsWith("$expected. Last output:"), message)
    }

    private companion object {
        const val SUMMARY = "IllegalStateException: session listener failed"
        const val LISTENER =
            "class FailsOnClose : org.junit.platform.launcher.LauncherSessionListener { " +
                "override fun launcherSessionClosed(session: org.junit.platform.launcher.LauncherSession) { " +
                "if (armed) throw IllegalStateException(\"session listener failed\") } " +
                "companion object { @JvmStatic var armed = false } }"
        const val CALC_TEST =
            "class CalcTest { @Test fun adds() { FailsOnClose.armed = true; assertEquals(5, Calc().add(2, 3)) } }"
        const val ARMED_BY_MUTANT =
            "class CalcTest { @Test fun adds() { " +
                "FailsOnClose.armed = Calc().add(2, 3) != 5; assertEquals(5, Calc().add(2, 3)) } }"
        const val PLAIN_CALC_TEST = "class CalcTest { @Test fun adds() { assertEquals(5, Calc().add(2, 3)) } }"
    }
}
