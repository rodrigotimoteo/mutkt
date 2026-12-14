package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.gradle.TestKitProject.Companion.CALC_TEST
import com.github.rodrigotimoteo.mutkt.gradle.TestKitProject.Companion.GATE
import com.github.rodrigotimoteo.mutkt.gradle.TestKitProject.Companion.JUNIT4_GATE_TEST
import com.github.rodrigotimoteo.mutkt.gradle.TestKitProject.Companion.JUNIT4_JARS
import com.github.rodrigotimoteo.mutkt.gradle.TestKitProject.Companion.assertSummaryLines
import com.github.rodrigotimoteo.mutkt.gradle.TestKitProject.Companion.calc
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** A Jupiter and vintage build: which engines MutKt runs, whatever the Test task selects. */
@Tag("e2e")
@Tag("matrix")
@Timeout(120)
class MutKtTestTaskEnginesTest {
    @TempDir
    lateinit var dir: File

    @OnGradleVersions
    fun `unset engines runs every engine on the classpath`(version: String) {
        val project = project(version, testEngines = "")

        project.build()

        assertSummaryLines(project.report.readText(), *BOTH_ENGINES)
    }

    @OnGradleVersions
    fun `the Test task's excludeEngines is ignored and the engines setting leaves the engine out`(version: String) {
        val project = project(version, testEngines = "excludeEngines 'junit-vintage'")

        project.build(arguments = listOf("test"))

        assertTrue(project.ranTests("demo.CalcTest"))
        assertFalse(project.ranTests("demo.GateTest"))
        assertSummaryLines(project.report.readText(), *BOTH_ENGINES)

        File(dir, "build.gradle").appendText("\nmutkt { engines = ['junit-jupiter'] }\n")
        val result = project.build()

        assertSummaryLines(project.report.readText(), "Mutants: 3", "KILLED       1", "NO_COVERAGE  2")
        assertTrue("because engines selects junit-jupiter" in result.output, result.output)
    }

    // CalcTest is Jupiter and GateTest is JUnit 4, so the Gate mutants show whether vintage ran.
    private fun project(
        version: String,
        testEngines: String,
    ): TestKitProject {
        val project = TestKitProject(dir, version)
        project.setUp(
            dsl =
                """
                dependencies {
                    testImplementation files(${project.jars(JUNIT4_JARS)})
                    testRuntimeOnly files(${project.jars(VINTAGE_JAR)})
                }
                tasks.named('test') { useJUnitPlatform { $testEngines } }
                mutkt { operators = ['arithmetic', 'conditionals-boundary', 'negate-conditionals'] }
                """.trimIndent(),
            sources = mapOf("demo/Calc.java" to calc("a + b"), "demo/Gate.java" to GATE),
            tests = mapOf("demo/CalcTest.java" to CALC_TEST, "demo/GateTest.java" to JUNIT4_GATE_TEST),
        )
        return project
    }

    private companion object {
        val VINTAGE_JAR = Regex("^junit-vintage-engine")
        val BOTH_ENGINES = arrayOf("Mutants: 3", "KILLED       2", "SURVIVED     1")
    }
}
