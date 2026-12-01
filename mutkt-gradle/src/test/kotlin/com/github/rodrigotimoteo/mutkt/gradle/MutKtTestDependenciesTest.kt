package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.gradle.TestKitProject.Companion.assertSummaryLines
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** How `mutkt` relates to the Test task it reads: what that task's configuration adds and the tasks it depends on. */
@Tag("e2e")
@Tag("matrix")
@Timeout(180)
class MutKtTestDependenciesTest {
    @TempDir
    lateinit var dir: File

    // The shape of a convention plugin that adds the JUnit engine to every Test task's project.
    @OnGradleVersions
    fun `dependencies added while the Test task is configured do not fail mutkt`(version: String) {
        val project = TestKitProject(dir, version)
        val engine = project.jars(Regex("^junit-jupiter-engine"))
        project.setUp("tasks.withType(Test).configureEach { dependencies.add('testImplementation', files($engine)) }")

        val result = project.build()
        assertEquals(TaskOutcome.SUCCESS, result.task(":mutkt")?.outcome, result.output)
        assertEquals(null, result.task(":test"), "mutkt must not run the test task\n${result.output}")
        assertSummaryLines(project.report.readText(), "SURVIVED     0")
        val plain = project.build(configurationCache = false)
        assertEquals(TaskOutcome.UP_TO_DATE, plain.task(":mutkt")?.outcome, plain.output)
    }

    @OnGradleVersions
    fun `the tasks the Test task depends on run before mutkt, the Test tasks among them do not`(version: String) {
        val project = TestKitProject(dir, version)
        project.setUp(DEPENDENCIES, tests = mapOf("demo/CalcTest.java" to CALC_TEST))

        val result = project.build()
        assertEquals(TaskOutcome.SUCCESS, result.task(":mutkt")?.outcome, result.output)
        assertEquals(TaskOutcome.SUCCESS, result.task(":generateTestConfig")?.outcome, result.output)
        assertEquals(TaskOutcome.SUCCESS, result.task(":writeFixture")?.outcome, result.output)
        assertEquals(null, result.task(":test"), "mutkt must not run the test task\n${result.output}")
        assertEquals(null, result.task(":smokeTest"), "mutkt must not run a Test task\n${result.output}")
        assertSummaryLines(project.report.readText(), "SURVIVED     0")
        val again = project.build()
        assertEquals(TaskOutcome.UP_TO_DATE, again.task(":mutkt")?.outcome, again.output)
    }

    internal companion object {
        // One task the test task depends on and one that produces one of its inputs; smokeTest is a Test task.
        val DEPENDENCIES =
            """
            def config = layout.buildDirectory.dir('test-config')
            def generateTestConfig = tasks.register('generateTestConfig') {
                outputs.dir(config)
                doLast { config.get().file('config.properties').asFile.text = 'greeting=hello' }
            }
            def fixture = layout.buildDirectory.file('fixture.txt')
            def writeFixture = tasks.register('writeFixture') {
                outputs.file(fixture)
                doLast { fixture.get().asFile.text = 'fixture' }
            }
            def smokeTest = tasks.register('smokeTest', Test) {
                testClassesDirs = sourceSets.test.output.classesDirs
                classpath = sourceSets.test.runtimeClasspath
                useJUnitPlatform()
                systemProperty 'skip', 'yes'
            }
            tasks.named('test') {
                dependsOn generateTestConfig, 'smokeTest'
                classpath += files(config)
                inputs.files(writeFixture)
                systemProperty 'fixture', fixture.get().asFile.absolutePath
            }
            """.trimIndent()

        val CALC_TEST =
            """
            package demo;
            import java.nio.file.Files;
            import java.nio.file.Paths;
            import java.util.Properties;
            import org.junit.jupiter.api.Assertions;
            import org.junit.jupiter.api.Assumptions;
            import org.junit.jupiter.api.Test;
            public class CalcTest {
                @Test void adds() throws Exception {
                    Assumptions.assumeTrue(System.getProperty("skip") == null);
                    Properties config = new Properties();
                    config.load(getClass().getResourceAsStream("/config.properties"));
                    Assertions.assertEquals("hello", config.getProperty("greeting"));
                    Assertions.assertEquals("fixture", Files.readString(Paths.get(System.getProperty("fixture"))));
                    Assertions.assertEquals(5, new Calc().add(2, 3));
                }
            }
            """.trimIndent()
    }
}
