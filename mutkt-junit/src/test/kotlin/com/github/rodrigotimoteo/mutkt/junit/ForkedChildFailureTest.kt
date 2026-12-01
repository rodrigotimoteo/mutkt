package com.github.rodrigotimoteo.mutkt.junit

import org.junit.jupiter.api.AfterEach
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

    private fun pool(): ForkedTestExecutor {
        val settings = forkSettingsFor(dir, "$LISTENER\n$CALC_TEST")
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
    }
}
