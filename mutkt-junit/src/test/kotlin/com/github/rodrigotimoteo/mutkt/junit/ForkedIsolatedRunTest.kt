package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.application.port.TestId
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.condition.DisabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.time.Duration.Companion.seconds

private val LONG = 60.seconds

private const val CLAIMED = "calc.claimed"

// Calc frees a JVM-wide claim, as a client closes a server on a fixed port; the mutant skips it, so the claim outlives
// the run in its child JVM.
private const val RELEASING =
    "class Calc { fun add(a: Int, b: Int) = a + b\nfun release() { System.clearProperty(\"$CLAIMED\") } }"
private const val SKIPPING = "class Calc { fun add(a: Int, b: Int) = a + b\nfun release() {} }"

private const val CLAIM_TEST =
    "class ClaimTest {\n" +
        "@BeforeEach fun claim() { assertNull(System.getProperty(\"$CLAIMED\"), \"claimed by an earlier run\")\n" +
        "System.setProperty(\"$CLAIMED\", \"yes\") }\n" +
        "@AfterEach fun free() = Calc().release()\n" +
        "@Test fun releases() { Calc().release(); assertNull(System.getProperty(\"$CLAIMED\")) } }"

private const val ONCE_TEST =
    "class ClaimTest {\n" +
        "@Test fun claimsOnce() { assertNull(System.getProperty(\"$CLAIMED\"), \"claimed by an earlier run\")\n" +
        "System.setProperty(\"$CLAIMED\", \"yes\") } }"

@Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ForkedIsolatedRunTest {
    @TempDir
    lateinit var dir: Path

    private var executor: ForkedTestExecutor? = null

    @AfterEach
    fun closeExecutor() {
        executor?.close()
    }

    private val tests = listOf(TestId("ClaimTest"))

    @Test
    fun `an isolated run takes a new child, so what a mutant left in its JVM does not fail the original classes`() {
        val settings = forkSettingsFor(dir, CLAIM_TEST, calc = RELEASING).copy(jvmArgs = INTERPRETED)
        val pool = ForkedTestExecutor(settings).also { executor = it }
        val original = mutantBytes(RELEASING)
        assertKilledBy("ClaimTest.releases", pool.run(mutantOf(), mutantBytes(SKIPPING), LONG, tests))
        assertEquals(Outcome.Survived, pool.runIsolated(mutantOf(), original, LONG, tests))
        // The new child replaced the idle one.
        assertEquals(2, pool.startedChildren)
        assertEquals(1, pool.liveProcesses.size)

        assertKilledBy("ClaimTest.releases", pool.run(mutantOf(), mutantBytes(SKIPPING), LONG, tests))
        val reused = pool.run(mutantOf(), original, LONG, tests)
        assertEquals("claimed by an earlier run", (reused as? Outcome.Killed)?.cause?.substringAfter(": ")?.take(25))
    }

    @Test
    fun `an isolated run without a test list runs every test class on a new child`() {
        val pool = ForkedTestExecutor(forkSettingsFor(dir, CLAIM_TEST, calc = RELEASING)).also { executor = it }
        assertKilledBy("ClaimTest.releases", pool.run(mutantOf(), mutantBytes(SKIPPING), LONG, tests))
        assertEquals(Outcome.Survived, pool.runIsolated(mutantOf(), mutantBytes(RELEASING), LONG, null))
        assertEquals(2, pool.startedChildren)
    }

    @Test
    fun `each baseline takes a new child, so a test that passes once per JVM passes the second one too`() {
        val pool = ForkedTestExecutor(forkSettingsFor(dir, ONCE_TEST)).also { executor = it }
        assertEquals(Outcome.Survived, pool.baseline(LONG).outcome)
        assertEquals(Outcome.Survived, pool.baseline(LONG).outcome)
        assertEquals(2, pool.startedChildren)
        assertEquals(1, pool.liveProcesses.size)
    }

    // The launcher is a /bin/sh script.
    @Test
    @DisabledOnOs(OS.WINDOWS)
    fun `an isolated run whose new child cannot start fails as a rerun that cannot run, not as a stopped executor`() {
        // A launcher the test removes once the mutant ran, so only the isolated run's new child fails to start.
        val java = dir.resolve("java")
        val real = Path.of(System.getProperty("java.home"), "bin", "java")
        Files.writeString(java, "#!/bin/sh\nexec '$real' \"$@\"\n")
        assertTrue(java.toFile().setExecutable(true))
        val settings = forkSettingsFor(dir, CLAIM_TEST, calc = RELEASING).copy(javaExecutable = java)
        val pool = ForkedTestExecutor(settings).also { executor = it }
        assertKilledBy("ClaimTest.releases", pool.run(mutantOf(), mutantBytes(SKIPPING), LONG, tests))
        Files.delete(java)

        // Not TestExecutionStopped: KillConfirmation keeps the kill when a rerun throws anything else.
        val error =
            assertThrows<IllegalStateException> { pool.runIsolated(mutantOf(), mutantBytes(RELEASING), LONG, tests) }
        assertTrue("Cannot start forked test JVM" in error.message.orEmpty(), error.message)
    }
}
