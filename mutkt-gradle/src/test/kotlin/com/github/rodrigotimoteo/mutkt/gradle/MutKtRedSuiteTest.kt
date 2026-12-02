package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** A failing test unrelated to the mutants must not count as a kill for every one of them. */
@Tag("e2e")
@Tag("matrix")
@Timeout(120)
class MutKtRedSuiteTest {
    @TempDir
    lateinit var dir: File

    private val sources = mapOf("demo/Calc.java" to CALC)
    private val tests = mapOf("demo/CalcTest.java" to RED_TEST)

    @OnGradleVersions
    fun `a red suite fails the task naming the first failing test and publishes no score`(version: String) {
        val project = TestKitProject(dir, version)
        project.setUp("mutkt { failBelowScore = 100 }", sources, tests)

        val result = project.buildAndFail()

        assertEquals(TaskOutcome.FAILED, result.task(":mutkt")?.outcome, result.output)
        assertTrue("demo.CalcTest.unrelated" in result.output, result.output)
        assertTrue("no mutant was scored" in result.output, result.output)
        assertFalse("Score:" in result.output, result.output)
        assertFalse(project.report.exists(), "no report may be written for a red suite")
        val traces = project.report.resolveSibling("baseline-failures.txt")
        // The temp directory's path differs by symlink (/var, /private/var) from the one Gradle prints.
        assertTrue(
            Regex("Stack traces: \\S+/build/reports/mutkt/baseline-failures.txt").containsMatchIn(result.output),
            result.output,
        )
        val text = traces.readText()
        assertTrue(
            text.startsWith("demo.CalcTest.unrelated\norg.opentest4j.AssertionFailedError: environment problem"),
            text,
        )
        assertTrue("\tat demo.CalcTest.unrelated(CalcTest.java:" in text, text)
    }

    @OnGradleVersions
    fun `a red suite after a green run leaves none of the previous reports, and a green one no old traces`(
        version: String,
    ) {
        val project = TestKitProject(dir, version)
        project.setUp("mutkt { excludeTags.add('flaky') }", sources, tests)
        project.build()
        val names =
            listOf(
                "mutkt.txt",
                "mutation-report.json",
                "mutation-report.html",
                "mutation-report.sarif",
                "mutation-report.md",
            )
        val reports = names.map(project.report::resolveSibling)
        assertTrue(reports.all(File::isFile), "the green run writes every report")

        project.setUp("", sources, tests)
        val result = project.buildAndFail()

        assertTrue("no mutant was scored" in result.output, result.output)
        assertEquals(emptyList<File>(), reports.filter(File::exists))

        project.setUp("mutkt { excludeTags.add('flaky') }", sources, tests)
        project.build()
        assertFalse(project.report.resolveSibling("baseline-failures.txt").exists(), "a green run drops old traces")
    }

    @OnGradleVersions
    fun `the same assertion excluded by tag leaves a green suite with a kill and a survivor`(version: String) {
        val project = TestKitProject(dir, version)
        project.setUp("mutkt { excludeTags.add('flaky') }", sources, tests)

        val result = project.build()

        assertEquals(TaskOutcome.SUCCESS, result.task(":mutkt")?.outcome, result.output)
        val summary = project.report.readText()
        assertTrue(summary.lines().any { it.trim() == "KILLED       3" }, summary)
        assertTrue(summary.lines().any { it.trim() == "SURVIVED     1" }, summary)
    }

    @OnGradleVersions
    fun `a failing test class left out by excludeTests passes the baseline and is counted`(version: String) {
        val project = TestKitProject(dir, version)
        val screenshot = mapOf("demo/ScreenshotTest.java" to SCREENSHOT_TEST)
        project.setUp(
            "mutkt { excludeTests.add('**.Screenshot*') }",
            sources,
            mapOf("demo/CalcTest.java" to GREEN_TEST) + screenshot,
        )

        val result = project.build()

        assertEquals(TaskOutcome.SUCCESS, result.task(":mutkt")?.outcome, result.output)
        val summary = project.report.readText()
        assertTrue("Test classes excluded by includeTests/excludeTests: 1" in summary, summary)
        assertTrue(summary.lines().any { it.trim() == "KILLED       3" }, summary)
    }

    @OnGradleVersions
    fun `a class and a method the Test task's filter excludes do not fail the baseline`(version: String) {
        val project = TestKitProject(dir, version)
        val filter = "excludeTestsMatching 'demo.ScreenshotTest'; excludeTestsMatching '*CalcTest.unrelated'"
        project.setUp(
            "tasks.named('test') { filter { $filter } }",
            sources,
            tests + mapOf("demo/ScreenshotTest.java" to SCREENSHOT_TEST),
        )

        val result = project.build()

        assertEquals(TaskOutcome.SUCCESS, result.task(":mutkt")?.outcome, result.output)
        val summary = project.report.readText()
        assertTrue(summary.lines().any { it.trim() == "KILLED       3" }, summary)
        assertTrue(summary.lines().any { it.trim() == "SURVIVED     1" }, summary)
        // The patterns are stored in the configuration cache entry and read from it.
        val again = project.build()
        assertTrue("Reusing configuration cache" in again.output, again.output)
        assertEquals(TaskOutcome.UP_TO_DATE, again.task(":mutkt")?.outcome, again.output)
    }

    @OnGradleVersions
    fun `a failing class the Test task's exclude patterns leave out does not fail the baseline`(version: String) {
        val project = TestKitProject(dir, version)
        val integration = SCREENSHOT_TEST.replace("ScreenshotTest", "ScreenshotIntegrationTest")
        project.setUp(
            "tasks.named('test') { exclude '**/*IntegrationTest*' }",
            sources,
            mapOf("demo/CalcTest.java" to GREEN_TEST, "demo/ScreenshotIntegrationTest.java" to integration),
        )

        val result = project.build()

        assertEquals(TaskOutcome.SUCCESS, result.task(":mutkt")?.outcome, result.output)
        val summary = project.report.readText()
        assertTrue(summary.lines().any { it.trim() == "KILLED       3" }, summary)
        assertTrue(summary.lines().any { it.trim() == "SURVIVED     1" }, summary)
        // The patterns are stored in the configuration cache entry and read from it.
        val again = project.build()
        assertTrue("Reusing configuration cache" in again.output, again.output)
        assertEquals(TaskOutcome.UP_TO_DATE, again.task(":mutkt")?.outcome, again.output)
    }

    private companion object {
        val CALC =
            """
            package demo;
            public class Calc {
                public int add(int a, int b) { return a + b; }
                public boolean isPositive(int n) { return n > 0; }
            }
            """.trimIndent()

        // isPositive is asserted only far from the boundary, so its boundary mutant survives.
        val RED_TEST =
            """
            package demo;
            import org.junit.jupiter.api.Assertions;
            import org.junit.jupiter.api.Tag;
            import org.junit.jupiter.api.Test;
            public class CalcTest {
                @Test void adds() { Assertions.assertEquals(5, new Calc().add(2, 3)); }
                @Test void positive() { Assertions.assertTrue(new Calc().isPositive(5)); }
                @Tag("flaky") @Test void unrelated() { Assertions.fail("environment problem"); }
            }
            """.trimIndent()

        val GREEN_TEST = RED_TEST.lines().filterNot { "flaky" in it }.joinToString("\n")

        // Fails on any host, as screenshot tests do outside their container.
        val SCREENSHOT_TEST =
            """
            package demo;
            import org.junit.jupiter.api.Assertions;
            import org.junit.jupiter.api.Test;
            public class ScreenshotTest {
                @Test void renders() { Assertions.fail("needs the container"); }
            }
            """.trimIndent()
    }
}
