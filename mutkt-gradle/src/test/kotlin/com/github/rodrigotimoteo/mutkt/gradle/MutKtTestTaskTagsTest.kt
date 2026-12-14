package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.gradle.TestKitProject.Companion.GATE
import com.github.rodrigotimoteo.mutkt.gradle.TestKitProject.Companion.JUNIT4_GATE_TEST
import com.github.rodrigotimoteo.mutkt.gradle.TestKitProject.Companion.JUNIT4_JARS
import com.github.rodrigotimoteo.mutkt.gradle.TestKitProject.Companion.assertSummaryLines
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** The tags of the Test task's `useJUnitPlatform { }` narrow the tests the mutants run, as they narrow the task's. */
@Tag("e2e")
@Timeout(180)
class MutKtTestTaskTagsTest {
    @TempDir
    lateinit var dir: File

    @Test
    fun `the Test task's excludeTags leaves out the tests that kill the mutants`() {
        val summary = run("excludeTags 'slow'")

        assertSummaryLines(summary, "SURVIVED     2", "NO_COVERAGE  2")
    }

    @Test
    fun `the Test task's includeTags runs only the tests with the tag`() {
        val summary = run("includeTags 'fast'")

        assertSummaryLines(summary, "SURVIVED     2", "NO_COVERAGE  2")
    }

    @Test
    fun `the tags of the mutkt block add to the Test task's`() {
        val summary = run("excludeTags 'other'", "mutkt { excludeTags.add('slow') }")

        assertSummaryLines(summary, "SURVIVED     2", "NO_COVERAGE  2")
    }

    @Test
    fun `include tags in the Test task and in the mutkt block that no test has together run no test`() {
        val project = setUp("includeTags 'fast'", "mutkt { includeTags.add('slow') }", TAGGED_TEST)

        val output = project.buildAndFail().output

        assertTrue("includeTags = [(slow) & (fast)]" in output, output)
    }

    @Test
    fun `include tags in the Test task and in the mutkt block run only the tests with both`() {
        val project = setUp("includeTags 'fast'", "mutkt { includeTags.add('unit') }", BOTH_TAGS_TEST)
        project.build()

        // Only runs() carries both tags; asserting tests with either tag alone would kill the add mutants.
        assertSummaryLines(project.report.readText(), "SURVIVED     2", "NO_COVERAGE  2")
    }

    @Test
    fun `a JUnit 4 Test task has no tags to add to the mutkt block's`() {
        val project = TestKitProject(dir)
        project.setUp(
            sources = mapOf("demo/Gate.java" to GATE),
            tests = mapOf("demo/GateTest.java" to JUNIT4_GATE_TEST),
        )
        project.write(
            "build.gradle",
            """
            plugins {
                id 'java'
                id 'io.github.rodrigotimoteo.mutkt'
            }
            dependencies { testImplementation files(${project.jars(JUNIT4_JARS)}) }
            tasks.named('test') { useJUnit() }
            mutkt {
                engines = ['junit-vintage']
                operators = ['conditionals-boundary', 'negate-conditionals']
            }
            """.trimIndent(),
        )
        project.build()

        assertSummaryLines(project.report.readText(), "Mutants: 2", "KILLED       1", "SURVIVED     1")
    }

    private fun run(
        platform: String,
        extra: String = "",
    ): String {
        val project = setUp(platform, extra, TAGGED_TEST)
        project.build()
        return project.report.readText()
    }

    private fun setUp(
        platform: String,
        extra: String,
        test: String,
    ) = TestKitProject(dir).also {
        it.setUp(
            "tasks.named('test') { useJUnitPlatform { $platform } }\n$extra",
            mapOf("demo/Calc.java" to CALC),
            mapOf("demo/CalcTest.java" to test),
        )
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

        val BOTH_TAGS_TEST =
            """
            package demo;
            import org.junit.jupiter.api.Assertions;
            import org.junit.jupiter.api.Tag;
            import org.junit.jupiter.api.Test;
            public class CalcTest {
                @Tag("fast") @Tag("unit") @Test void runs() { new Calc().add(2, 3); }
                @Tag("fast") @Test void asserts() { Assertions.assertEquals(5, new Calc().add(2, 3)); }
                @Tag("unit") @Test void positive() { Assertions.assertTrue(new Calc().isPositive(1)); }
            }
            """.trimIndent()

        // Only the untagged and the slow test assert, so each tag filter decides which mutants are caught.
        val TAGGED_TEST =
            """
            package demo;
            import org.junit.jupiter.api.Assertions;
            import org.junit.jupiter.api.Tag;
            import org.junit.jupiter.api.Test;
            public class CalcTest {
                @Tag("fast") @Test void runs() { new Calc().add(2, 3); }
                @Tag("slow") @Test void asserts() {
                    Assertions.assertEquals(5, new Calc().add(2, 3));
                    Assertions.assertTrue(new Calc().isPositive(1));
                    Assertions.assertFalse(new Calc().isPositive(0));
                }
            }
            """.trimIndent()
    }
}
