package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** A build with isolated projects on: the plugin must not read another project's, or its own tasks', state eagerly. */
@Tag("e2e")
@Tag("matrix")
@Timeout(240)
class MutKtIsolatedProjectsTest {
    @TempDir
    lateinit var dir: File

    @OnGradleVersions
    fun `mutkt runs in every project of a build with isolated projects, after the tasks its Test task depends on`(
        version: String,
    ) {
        val project = TestKitProject(dir, version)
        project.setUp(GENERATE, tests = mapOf("demo/CalcTest.java" to CALC_TEST))
        project.write("settings.gradle", "rootProject.name = 'sample'\ninclude 'lib'\n")
        // The property is "unsafe" up to Gradle 8; the one that does not apply is ignored.
        project.write(
            "gradle.properties",
            "org.gradle.jvmargs=-Xmx512m -XX:MaxMetaspaceSize=512m\n" +
                "org.gradle.unsafe.isolated-projects=true\norg.gradle.isolated-projects=true\n",
        )
        project.write("lib/build.gradle", libBuild(project))
        project.write("lib/src/main/java/demo/Calc.java", TestKitProject.calc("a + b"))
        project.write("lib/src/test/java/demo/CalcTest.java", CALC_TEST)

        val result = project.build("mutkt")

        assertEquals(TaskOutcome.SUCCESS, result.task(":mutkt")?.outcome, result.output)
        assertEquals(TaskOutcome.SUCCESS, result.task(":lib:mutkt")?.outcome, result.output)
        assertEquals(TaskOutcome.SUCCESS, result.task(":generateTestConfig")?.outcome, result.output)
        assertEquals(TaskOutcome.SUCCESS, result.task(":lib:generateTestConfig")?.outcome, result.output)
        assertEquals(null, result.task(":test"), "mutkt must not run the test task\n${result.output}")
        assertEquals(null, result.task(":smokeTest"), "mutkt must not run a Test task\n${result.output}")
        assertEquals(null, result.task(":lib:test"), "mutkt must not run the test task\n${result.output}")
        TestKitProject.assertSummaryLines(project.report.readText(), "SURVIVED     0")
        assertEquals(TaskOutcome.UP_TO_DATE, project.build("mutkt").task(":lib:mutkt")?.outcome)
    }

    private fun libBuild(project: TestKitProject): String {
        val annotations = project.jars(Regex("^mutkt-annotations"))
        val junit =
            project.jars(
                Regex("^(junit-jupiter|junit-platform-(engine|commons)|opentest4j|apiguardian|kotlin-stdlib)"),
            )
        val launcher = project.jars(Regex("^junit-platform-launcher"))
        return """
            plugins {
                id 'java'
                id 'io.github.rodrigotimoteo.mutkt'
            }
            dependencies {
                compileOnly files($annotations)
                testImplementation files($junit)
                testRuntimeOnly files($launcher)
            }
            tasks.named('test') { useJUnitPlatform() }
            $GENERATE
            """.trimIndent()
    }

    private companion object {
        // A task the Test task depends on only by dependsOn, and a Test task among its dependencies.
        const val GENERATE =
            """
            def config = layout.buildDirectory.dir('test-config')
            def generateTestConfig = tasks.register('generateTestConfig') {
                outputs.dir(config)
                doLast { config.get().file('config.properties').asFile.text = 'greeting=hello' }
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
            }
            """

        val CALC_TEST =
            """
            package demo;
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
                    Assertions.assertEquals(5, new Calc().add(2, 3));
                }
            }
            """.trimIndent()
    }
}
