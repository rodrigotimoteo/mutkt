package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** The system properties a Test task gets from `systemProperty`, a jvmArgumentProvider and a `doFirst`. */
@Tag("e2e")
@Tag("matrix")
@Timeout(240)
class MutKtTestSystemPropertiesBuildTest {
    @TempDir
    lateinit var dir: File

    private fun propertiesTest(vararg assertions: String) =
        """
        package demo;
        import org.junit.jupiter.api.Assertions;
        import org.junit.jupiter.api.Test;
        public class CalcTest {
            @Test void adds() {
                ${assertions.joinToString(" ")}
                Assertions.assertEquals(5, new Calc().add(2, 3));
            }
        }
        """.trimIndent()

    private fun property(
        name: String,
        value: String,
    ) = "Assertions.assertEquals(\"$value\", System.getProperty(\"$name\"));"

    @OnGradleVersions
    fun `properties from systemProperty and a jvmArgumentProvider reach the tests`(version: String) {
        val project = TestKitProject(dir, version)
        project.setUp(
            """
            tasks.named('test') {
                systemProperty 'roborazzi.plain', 'plain'
                jvmArgumentProviders.add({ ['-Droborazzi.provided=provided'] } as CommandLineArgumentProvider)
            }
            """.trimIndent(),
            tests =
                mapOf(
                    "demo/CalcTest.java" to
                        propertiesTest(
                            property("roborazzi.plain", "plain"),
                            property("roborazzi.provided", "provided"),
                        ),
                ),
        )

        val result = project.build()
        assertEquals(TaskOutcome.SUCCESS, result.task(":mutkt")?.outcome, result.output)
        TestKitProject.assertSummaryLines(project.report.readText(), "SURVIVED     0")
    }

    // A doFirst changes the task only when it runs, which mutkt leaves out of the graph: the limit docs/faq.md names.
    @OnGradleVersions
    fun `a property a doFirst of the test task sets is not forwarded`(version: String) {
        val project = TestKitProject(dir, version)
        project.setUp(
            "tasks.named('test') { doFirst { systemProperty 'roborazzi.first', 'first' } }",
            tests = mapOf("demo/CalcTest.java" to propertiesTest(property("roborazzi.first", "first"))),
        )

        val recorded = project.build("test")
        assertEquals(TaskOutcome.SUCCESS, recorded.task(":test")?.outcome, recorded.output)
        val result = project.buildAndFail()
        assertTrue("expected: <first> but was: <null>" in result.output, result.output)
    }
}
