package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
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
        val base = forkSettingsFor(dir, test)
        val settings =
            base.copy(
                classpath = base.classpath + listOf(base.testClassDir),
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
        // The order the tests' loader searches: the main classes first (not on the classpath), the test classes last.
        val entries = text.lines().filter { "test classpath:" in it }
        assertEquals("  test classpath: ${settings.projectClassDir} (main classes)", entries.first())
        assertEquals("  test classpath: ${settings.testClassDir} (test classes)", entries.last())
        assertFalse("secret" in text, text)
        assertFalse("Robolectric" in text, text)
    }

    @Test
    fun `with Robolectric on the classpath the launch log adds its system properties and properties files`() {
        val logged = mutableListOf<String>()
        val robolectric = writeJar(dir.resolve("robolectric.jar"), sandboxManager)
        val resources = properties(dir.resolve("resources"), "robolectric.properties" to "sdk=33\nqualifiers=en")
        properties(resources, "com/example/robolectric.properties" to "sdk=34")
        // Shadowed by the first directory's file, as Robolectric's resource lookup takes the first match.
        val shadowed = properties(dir.resolve("other"), "robolectric.properties" to "sdk=21")
        val base = forkSettingsFor(dir, "class CalcTest { @Test fun adds() { assertEquals(5, Calc().add(2, 3)) } }")
        val settings =
            base.copy(
                classpath = base.classpath + listOf(robolectric, resources, shadowed),
                jvmArgs =
                    listOf(
                        "-Drobolectric.offline=true",
                        "-Drobolectric.dependency.dir=/deps",
                        "-Dmutkt.x=secret",
                    ),
            )
        ForkedTestExecutor(
            settings,
        ) { logged += it }.use { assertEquals(Outcome.Survived, it.baseline(60.seconds).outcome) }
        val lines = logged.single().lines()
        val robolectricLines = lines.dropWhile { !it.startsWith("  Robolectric") }
        assertEquals(
            listOf(
                "  Robolectric system property: robolectric.dependency.dir=/deps",
                "  Robolectric system property: robolectric.offline=true",
                "  Robolectric properties file: ${resources.resolve("robolectric.properties")}",
                "    sdk=33",
                "    qualifiers=en",
                "  Robolectric properties file: ${resources.resolve("com/example/robolectric.properties")}",
                "    sdk=34",
            ),
            robolectricLines,
        )
        assertFalse("secret" in lines.joinToString(), lines.joinToString("\n"))
    }

    @Test
    fun `the Robolectric settings say when nothing is set`() {
        assertEquals(
            "\n  Robolectric system property: none\n  Robolectric properties file: none on the test classpath",
            describeRobolectric(listOf("-Dother=1"), listOf(dir, dir.resolve("missing.jar"))),
        )
    }

    private fun properties(
        root: Path,
        file: Pair<String, String>,
    ): Path {
        root.resolve(file.first).apply { parent.createDirectories() }.writeText(file.second)
        return root
    }

    private companion object {
        val sandboxManager = compileKotlin("package org.robolectric.internal\n\nclass SandboxManager")
    }
}
