package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** The Test task's environment in a real build with the configuration cache on. */
@Tag("e2e")
@Timeout(180)
class MutKtTestEnvironmentBuildTest {
    @TempDir
    lateinit var dir: File

    // Passes only when the variable the Test task sets reaches the test JVMs.
    private val envTest =
        """
        package demo;
        import org.junit.jupiter.api.Assertions;
        import org.junit.jupiter.api.Test;
        public class CalcTest {
            @Test void adds() {
                Assertions.assertEquals("on-task", System.getenv("MUTKT_ONLY_ON_TASK"));
                Assertions.assertEquals(5, new Calc().add(2, 3));
            }
        }
        """.trimIndent()

    @Test
    fun `the test task's variable reaches the tests, and an unrelated daemon variable keeps the cache entry`() {
        val project = TestKitProject(dir)
        project.setUp(
            "tasks.named('test') { environment 'MUTKT_ONLY_ON_TASK', 'on-task' }",
            tests = mapOf("demo/CalcTest.java" to envTest),
        )

        val first = project.build(environment = mapOf("MUTKT_UNRELATED" to "one"))
        assertEquals(TaskOutcome.SUCCESS, first.task(":mutkt")?.outcome, first.output)
        TestKitProject.assertSummaryLines(project.report.readText(), "SURVIVED     0")

        // A new shell changes variables the task never set (SHLVL, TERM_SESSION_ID); the stored entry must still apply.
        val second = project.build(environment = mapOf("MUTKT_UNRELATED" to "two"))
        assertTrue("Reusing configuration cache" in second.output, second.output)
    }
}
