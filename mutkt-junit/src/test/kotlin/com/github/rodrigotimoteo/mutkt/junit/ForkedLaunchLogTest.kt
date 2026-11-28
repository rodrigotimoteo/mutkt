package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.time.Duration.Companion.seconds

@Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ForkedLaunchLogTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `the first child's launch is logged once, with what to compare against the test task`() {
        val logged = mutableListOf<String>()
        val cwd = Files.createDirectory(dir.resolve("cwd"))
        val test = "class CalcTest { @Test fun adds() { assertEquals(5, Calc().add(2, 3)) } }"
        val settings =
            forkSettingsFor(dir, test).copy(
                jvmArgs = listOf("-Dmutkt.probe=secret", "-Xss2m"),
                environment = mapOf("MUTKT_LOG_VAR" to "v"),
                workingDir = cwd,
            )
        ForkedTestExecutor(settings) { logged += it }.use { pool ->
            assertEquals(Outcome.Survived, pool.baseline(60.seconds).outcome)
            assertEquals(Outcome.Survived, pool.run(mutantOf(), mutantBytes(CALC), 60.seconds))
        }
        val text = logged.single()
        val expected =
            listOf(
                "JVM argument: -Dmutkt.probe=…",
                "JVM argument: -Xss2m",
                "working directory: $cwd",
                "MUTKT_LOG_VAR",
                settings.javaExecutable.toString(),
                settings.projectClassDir.toString(),
                settings.testClassDir.toString(),
            ) + settings.classpath.map(Path::toString)
        expected.forEach { assertTrue(it in text, "$it in $text") }
        assertFalse("secret" in text, text)
    }
}
