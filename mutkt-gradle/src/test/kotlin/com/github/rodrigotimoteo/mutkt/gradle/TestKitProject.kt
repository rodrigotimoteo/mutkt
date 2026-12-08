package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import org.junit.jupiter.api.Assertions.assertTrue
import java.io.File

/**
 * A throwaway Gradle build (Java plugin, Jupiter tests) that applies the plugin under test.
 * JUnit and the annotations come from this JVM's jars, so builds run offline.
 */
internal class TestKitProject(
    private val dir: File,
    gradleVersion: String = CURRENT_GRADLE,
) {
    private val version = gradleVersion.takeUnless { it == CURRENT_GRADLE }

    val report: File get() = dir.resolve("build/reports/mutkt/mutkt.txt")

    /** Writes the settings and build files, then `sources` under src/main/java and `tests` under src/test/java. */
    fun setUp(
        dsl: String = "",
        sources: Map<String, String> = mapOf("demo/Calc.java" to calc("a + b")),
        tests: Map<String, String> = mapOf("demo/CalcTest.java" to CALC_TEST),
    ) {
        // Default pin to the original six operators so operators added later do not change scenario counts;
        // a scenario that selects operators itself replaces it.
        val pin = if ("operators" in dsl) "" else "mutkt { operators.addAll(*$PINNED) }"
        write("settings.gradle", "rootProject.name = 'sample'\n")
        write("gradle.properties", "org.gradle.jvmargs=-Xmx512m -XX:MaxMetaspaceSize=512m\n")
        write(
            "build.gradle",
            """
            plugins {
                id 'java'
                id 'io.github.rodrigotimoteo.mutkt'
            }
            dependencies {
                compileOnly files(${jars(ANNOTATIONS_JAR)})
                testImplementation files(${jars(TEST_JARS)})
                testRuntimeOnly files(${jars(LAUNCHER_JAR)})
            }
            tasks.named('test') { useJUnitPlatform() }
            $pin
            $dsl
            """.trimIndent(),
        )
        sources.forEach { (path, text) -> write("src/main/java/$path", text) }
        tests.forEach { (path, text) -> write("src/test/java/$path", text) }
    }

    fun write(
        path: String,
        text: String,
    ) = dir.resolve(path).apply { parentFile.mkdirs() }.writeText(text)

    /** Whether the `test` task wrote a result for [testClass], that is, it ran its tests. */
    fun ranTests(testClass: String): Boolean = dir.resolve("build/test-results/test/TEST-$testClass.xml").isFile

    /** Runs [task] with [arguments]; [environment] adds variables to the build's environment. */
    fun build(
        task: String = "mutkt",
        configurationCache: Boolean = true,
        environment: Map<String, String> = emptyMap(),
        arguments: List<String> = emptyList(),
    ): BuildResult = runner(task, configurationCache, environment, arguments).build()

    fun buildAndFail(
        task: String = "mutkt",
        arguments: List<String> = emptyList(),
    ): BuildResult = runner(task, arguments = arguments).buildAndFail()

    private fun runner(
        task: String,
        configurationCache: Boolean = true,
        environment: Map<String, String> = emptyMap(),
        arguments: List<String> = emptyList(),
    ) = GradleRunner
        .create()
        .withProjectDir(dir)
        .withPluginClasspath()
        // File system watching lets a loaded daemon start the next build before the event for a just-rewritten
        // build.gradle arrives, so the configuration cache is reused stale; without it every build rehashes.
        // Deprecation warnings fail the build: the next major Gradle turns them into errors.
        .withArguments(
            task,
            if (configurationCache) "--configuration-cache" else "--no-configuration-cache",
            "--no-watch-fs",
            "--console=plain",
            "--offline",
            "--stacktrace",
            "--warning-mode=fail",
            *arguments.toTypedArray(),
        ).also { runner ->
            version?.let(runner::withGradleVersion)
            // TestKit replaces the whole environment, so the current one is kept.
            if (environment.isNotEmpty()) runner.withEnvironment(System.getenv() + environment)
        }

    /** The jars of this JVM's classpath whose file name matches [pattern], as quoted Groovy strings. */
    fun jars(pattern: Regex): String =
        System
            .getProperty("java.class.path")
            .split(File.pathSeparator)
            .map(::File)
            .filter { it.isFile && pattern.containsMatchIn(it.name) }
            .joinToString { "'${it.absolutePath}'" }

    companion object {
        const val CURRENT_GRADLE = "current"

        private const val PINNED =
            "['arithmetic', 'conditionals-boundary', 'negate-conditionals', " +
                "'return-vals', 'null-returns', 'empty-returns']"

        private val ANNOTATIONS_JAR = Regex("^mutkt-annotations")

        // Gradle 9 no longer adds the launcher to the test task, so it is declared as in a real Jupiter build.
        private val LAUNCHER_JAR = Regex("^junit-platform-launcher")
        private val TEST_JARS =
            Regex("^(junit-jupiter|junit-platform-(engine|commons)|opentest4j|apiguardian|kotlin-stdlib)")

        val CALC_TEST =
            """
            package demo;

            import org.junit.jupiter.api.Assertions;
            import org.junit.jupiter.api.Test;

            public class CalcTest {
                @Test
                void adds() {
                    Assertions.assertEquals(5, new Calc().add(2, 3));
                }
            }
            """.trimIndent()

        /** JUnit 4 and Hamcrest only: a `useJUnit()` build with no JUnit Platform engine. */
        val JUNIT4_JARS = Regex("^(junit-4|hamcrest-core)")

        const val GATE =
            "package demo;\npublic class Gate {\n    public boolean isAdult(int age) { return age >= 18; }\n}\n"

        // 30 and 10 miss the boundary at 18: the conditionals-boundary mutant survives, negate-conditionals is killed.
        val JUNIT4_GATE_TEST =
            """
            package demo;
            import org.junit.Assert;
            import org.junit.Test;
            public class GateTest {
                @Test public void adult() { Assert.assertTrue(new Gate().isAdult(30)); }
                @Test public void child() { Assert.assertFalse(new Gate().isAdult(10)); }
            }
            """.trimIndent()

        /** Asserts that each of [expected] is a line of [summary], ignoring surrounding spaces. */
        fun assertSummaryLines(
            summary: String,
            vararg expected: String,
        ) {
            val lines = summary.lines().map(String::trim)
            assertTrue(expected.all { it in lines }, "Missing one of ${expected.toList()} in:\n$summary")
        }

        fun calc(expression: String) =
            "package demo;\npublic class Calc {\n    public int add(int a, int b) { return $expression; }\n}\n"
    }
}
