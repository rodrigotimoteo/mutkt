package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.gradle.KmpBuild.Companion.JUPITER_JARS
import com.github.rodrigotimoteo.mutkt.gradle.TestKitProject.Companion.assertSummaryLines
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** Kotlin Multiplatform builds on real KGP; run by `kmpTest`, which needs the network. */
@Tag("kmp")
class MutKtKmpTest {
    @TempDir
    lateinit var dir: File

    private val kmp get() = KmpBuild(dir)

    @Test
    fun `mutates the JVM target's classes, common ones included, with its tests and reuses the configuration cache`() {
        kmp.setUp(JVM_ONLY, runDsl("jvmTest"))
        // Calc is JVM-only and killed; Gate is common code and its boundary mutant survives.
        kmp.write("src/jvmMain/kotlin/demo/Calc.kt", CALC)
        kmp.write("src/commonMain/kotlin/demo/Gate.kt", GATE)
        kmp.write("src/jvmTest/kotlin/demo/CalcTest.kt", CALC_TEST)
        kmp.write("src/jvmTest/kotlin/demo/GateTest.kt", GATE_TEST)

        val first = kmp.runner("mutkt").build()
        val second = kmp.runner("mutkt").build()

        assertEquals(TaskOutcome.SUCCESS, first.task(":mutkt")?.outcome, first.output)
        assertEquals(null, first.task(":jvmTest"), "mutkt must not run the tests\n${first.output}")
        val report = dir.resolve("build/reports/mutkt/mutkt.txt").readText()
        assertSummaryLines(report, "Mutants: 2", "KILLED       1", "SURVIVED     1")
        val json = dir.resolve("build/reports/mutkt/mutation-report.json").readText()
        assertTrue("\"demo/Calc.kt\"" in json && "\"demo/Gate.kt\"" in json, json)
        assertTrue("fun isAdult" in json, "the survivor's source comes from commonMain\n$json")
        assertEquals(TaskOutcome.UP_TO_DATE, second.task(":mutkt")?.outcome, second.output)
        assertTrue("Reusing configuration cache" in second.output, second.output)
    }

    @Test
    fun `target picks one of several JVM targets and its Test task`() {
        kmp.setUp(TWO_JVM_TARGETS, runDsl("desktopTest") + "\nmutkt { target = 'desktop' }")
        kmp.write("src/desktopMain/kotlin/demo/Calc.kt", CALC)
        kmp.write("src/desktopTest/kotlin/demo/CalcTest.kt", CALC_TEST)

        val result = kmp.runner("mutkt", "-x", SAME_TYPE_CHECK).build()

        assertEquals(TaskOutcome.SUCCESS, result.task(":mutkt")?.outcome, result.output)
        assertSummaryLines(dir.resolve("build/reports/mutkt/mutkt.txt").readText(), "Mutants: 1", "KILLED       1")
    }

    @Test
    fun `several JVM targets without a target fail naming them`() {
        kmp.setUp(TWO_JVM_TARGETS)

        val output = kmp.runner().buildAndFail().output

        assertTrue("MutKt found several JVM targets (desktop, jvm): set mutkt { target = '<name>' }" in output, output)
    }

    @Test
    fun `a build without a JVM target fails naming its targets`() {
        kmp.setUp("js { nodejs() }")

        val output = kmp.runner().buildAndFail().output

        assertTrue("MutKt needs a JVM target in the Kotlin Multiplatform plugin" in output, output)
        assertTrue("this project's targets: js" in output, output)
    }

    @Test
    fun `KGP in a child scope of MutKt fails with where to declare it`() {
        kmp.write("settings.gradle", "rootProject.name = 'sample'\ninclude 'lib'\n")
        kmp.write("build.gradle", "buildscript { dependencies { ${mutktPluginClasspath()} } }\n")
        kmp.write("lib/build.gradle", kmp.build(classpath = kmp.kgpClasspath(), kotlin = JVM_ONLY))

        val output = kmp.runner().buildAndFail().output

        assertTrue("MutKt cannot load the Kotlin Gradle plugin's classes" in output, output)
    }

    private companion object {
        const val JVM_ONLY = "jvm()"

        const val TWO_JVM_TARGETS = "jvm()\n    jvm('desktop')"

        // KGP rejects a second target of the same type in this check, which the scenario leaves out.
        const val SAME_TYPE_CHECK = "checkKotlinGradlePluginConfigurationErrors"

        // Jupiter from this JVM's jars; the arithmetic mutant in Calc is killed, the boundary one in Gate survives.
        fun runDsl(testSourceSet: String) =
            """
            kotlin { sourceSets { $testSourceSet { dependencies { implementation files($JUPITER_JARS) } } } }
            tasks.withType(Test) { useJUnitPlatform() }
            mutkt { operators = ['arithmetic', 'conditionals-boundary'] }
            """.trimIndent()

        const val CALC = "package demo\n\nclass Calc {\n    fun add(a: Int, b: Int): Int = a + b\n}\n"

        const val GATE = "package demo\n\nclass Gate {\n    fun isAdult(age: Int): Boolean = age >= 18\n}\n"

        // 30 and 10 miss the boundary at 18.
        val GATE_TEST =
            """
            package demo

            import org.junit.jupiter.api.Assertions.assertFalse
            import org.junit.jupiter.api.Assertions.assertTrue
            import org.junit.jupiter.api.Test

            class GateTest {
                @Test
                fun adult() = assertTrue(Gate().isAdult(30))

                @Test
                fun child() = assertFalse(Gate().isAdult(10))
            }
            """.trimIndent()

        val CALC_TEST =
            """
            package demo

            import org.junit.jupiter.api.Assertions.assertEquals
            import org.junit.jupiter.api.Test

            class CalcTest {
                @Test
                fun add() = assertEquals(5, Calc().add(2, 3))
            }
            """.trimIndent()
    }
}
