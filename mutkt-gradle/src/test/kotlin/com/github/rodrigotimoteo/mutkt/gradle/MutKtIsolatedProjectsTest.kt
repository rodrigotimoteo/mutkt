package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.gradle.MutKtTestDependenciesTest.Companion.CALC_TEST
import com.github.rodrigotimoteo.mutkt.gradle.MutKtTestDependenciesTest.Companion.DEPENDENCIES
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
        project.setUp(DEPENDENCIES, tests = mapOf("demo/CalcTest.java" to CALC_TEST))
        project.write("settings.gradle", "rootProject.name = 'sample'\ninclude 'lib'\n")
        // Gradle 8 only knows the "unsafe" name; 9.x accepts both (checked on 8.11.1, 8.14.3 and 9.9.2).
        val property =
            if (version.startsWith("8.")) "org.gradle.unsafe.isolated-projects" else "org.gradle.isolated-projects"
        project.write("gradle.properties", "org.gradle.jvmargs=-Xmx512m -XX:MaxMetaspaceSize=512m\n$property=true\n")
        project.write("lib/build.gradle", libBuild(project))
        project.write("lib/src/main/java/demo/Calc.java", TestKitProject.calc("a + b"))
        project.write("lib/src/test/java/demo/CalcTest.java", CALC_TEST)

        val result = project.build("mutkt")

        assertEquals(TaskOutcome.SUCCESS, result.task(":mutkt")?.outcome, result.output)
        assertEquals(TaskOutcome.SUCCESS, result.task(":lib:mutkt")?.outcome, result.output)
        listOf(":generateTestConfig", ":writeFixture", ":lib:generateTestConfig", ":lib:writeFixture").forEach {
            assertEquals(TaskOutcome.SUCCESS, result.task(it)?.outcome, result.output)
        }
        assertEquals(null, result.task(":test"), "mutkt must not run the test task\n${result.output}")
        assertEquals(null, result.task(":smokeTest"), "mutkt must not run a Test task\n${result.output}")
        assertEquals(null, result.task(":lib:test"), "mutkt must not run the test task\n${result.output}")
        assertEquals(null, result.task(":lib:smokeTest"), "mutkt must not run a Test task\n${result.output}")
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
                $DEPENDENCIES
            // A Test task named by path, and one nested in a list: neither may run before mutkt.
            tasks.named('test') { dependsOn ':lib:smokeTest', [['smokeTest']] }
            """.trimIndent()
    }
}
