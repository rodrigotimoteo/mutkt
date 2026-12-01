package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.gradle.TestKitProject.Companion.assertSummaryLines
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** `testTask` reads another Test task's settings, here a system property that only `testH2` sets. */
@Tag("e2e")
@Timeout(180)
class MutKtTestTaskTest {
    @TempDir
    lateinit var dir: File

    @Test
    fun `the baseline is green only with the Test task that sets what the tests need, and a wrong name fails`() {
        val project = TestKitProject(dir)
        project.setUp(TEST_H2, tests = mapOf("demo/CalcTest.java" to CALC_TEST))

        val plain = project.buildAndFail()
        assertTrue("demo.CalcTest" in plain.output && "no mutant was scored" in plain.output, plain.output)
        assertEquals(null, plain.task(":testH2"), "mutkt must not run a Test task `test` depends on\n${plain.output}")

        project.setUp("$TEST_H2\nmutkt { testTask = 'testH2' }", tests = mapOf("demo/CalcTest.java" to CALC_TEST))
        val chosen = project.build()
        assertEquals(TaskOutcome.SUCCESS, chosen.task(":mutkt")?.outcome, chosen.output)
        assertEquals(null, chosen.task(":testH2"), "mutkt must not run the test task\n${chosen.output}")
        assertSummaryLines(project.report.readText(), "SURVIVED     0")

        project.setUp("$TEST_H2\nmutkt { testTask = 'testH3' }", tests = mapOf("demo/CalcTest.java" to CALC_TEST))
        val wrong = project.buildAndFail().output
        assertTrue("MutKt cannot find testTask 'testH3' in project ':'; its Test tasks: test, testH2" in wrong, wrong)
    }

    private companion object {
        // The `test` task only runs the per-database task, as a build with one Test task per database does.
        val TEST_H2 =
            """
            def testH2 = tasks.register('testH2', Test) {
                testClassesDirs = sourceSets.test.output.classesDirs
                classpath = sourceSets.test.runtimeClasspath
                useJUnitPlatform()
                systemProperty 'db', 'h2'
            }
            tasks.named('test') { dependsOn testH2 }
            """.trimIndent()

        val CALC_TEST =
            """
            package demo;
            import org.junit.jupiter.api.Assertions;
            import org.junit.jupiter.api.Test;
            public class CalcTest {
                @Test void adds() {
                    Assertions.assertEquals("h2", System.getProperty("db"));
                    Assertions.assertEquals(5, new Calc().add(2, 3));
                }
            }
            """.trimIndent()
    }
}
