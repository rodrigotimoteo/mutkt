package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.gradle.TestKitProject.Companion.CALC_TEST
import com.github.rodrigotimoteo.mutkt.gradle.TestKitProject.Companion.GATE
import com.github.rodrigotimoteo.mutkt.gradle.TestKitProject.Companion.calc
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** `since` on a real build in a temporary git repository, with the configuration cache on. */
@Tag("e2e")
@Timeout(180)
class MutKtSinceTest {
    @TempDir
    lateinit var dir: File

    private val gateTest =
        """
        package demo;
        import org.junit.jupiter.api.Assertions;
        import org.junit.jupiter.api.Test;
        public class GateTest {
            @Test void adult() { Assertions.assertTrue(new Gate().isAdult(30)); }
        }
        """.trimIndent()

    private fun git(vararg args: String) {
        val process =
            ProcessBuilder("git", "-c", "user.name=t", "-c", "user.email=t@example.com", *args)
                .directory(dir)
                .redirectErrorStream(true)
                .start()
        val output = process.inputStream.readBytes().toString(Charsets.UTF_8)
        assertEquals(0, process.waitFor(), output)
    }

    private fun project(dsl: String): TestKitProject {
        val project = TestKitProject(dir)
        project.setUp(
            dsl,
            mapOf("demo/Calc.java" to calc("a + b"), "demo/Gate.java" to GATE),
            mapOf("demo/CalcTest.java" to CALC_TEST, "demo/GateTest.java" to gateTest),
        )
        project.write(".gitignore", "build/\n.gradle/\n")
        git("init", "-q", "-b", "main")
        git("add", ".")
        git("commit", "-q", "-m", "base")
        return project
    }

    @Test
    fun `only the class changed since the ref is mutated, with uncommitted changes included`() {
        val project = project("mutkt { since = 'HEAD' }")
        project.write("src/main/java/demo/Calc.java", calc("b + a"))

        project.build()

        val report = project.report.readText()
        assertTrue("demo.Calc" in report, report)
        assertFalse("demo.Gate" in report, report)
        assertTrue("Classes not changed since HEAD: 1" in report, report)
    }

    @Test
    fun `the gradle property sets the ref and a run that changed nothing mutates nothing`() {
        val project = project("")
        project.write("gradle.properties", "mutkt.since=HEAD\n")

        project.build()

        val report = project.report.readText()
        assertTrue("Mutants: 0" in report && "Classes not changed since HEAD: 2" in report, report)
    }

    @Test
    fun `a branch's own commits count against its merge base with the ref`() {
        val project = project("mutkt { since = 'main' }")
        git("checkout", "-q", "-b", "feature")
        project.write("src/main/java/demo/Gate.java", GATE.replace("18", "21"))
        git("commit", "-q", "-am", "feature")

        project.build()

        val report = project.report.readText()
        assertTrue("demo.Gate" in report && "demo.Calc" !in report, report)
    }

    @Test
    fun `an unknown ref fails with one clear message`() {
        val project = project("mutkt { since = 'no-such-ref' }")

        val result = project.buildAndFail()

        assertTrue("since = 'no-such-ref' is not a commit of this repository" in result.output, result.output)
    }

    @Test
    fun `a project outside a git repository fails with one clear message`() {
        val project = TestKitProject(dir)
        project.setUp("mutkt { since = 'HEAD' }")
        // A temporary directory can sit inside a repository, which would make this a different failure.
        project.write(".git/HEAD", "not a repository")

        val result = project.buildAndFail()

        assertTrue("needs the project to be in a git repository" in result.output, result.output)
    }

    private val twoMethods =
        "package demo;\npublic class Calc {\n    public int add(int a, int b) { return a + b; }\n" +
            "    public int sub(int a, int b) { return a - b; }\n}\n"

    // Commits a Calc with two methods on their own lines, then changes the line of `sub` only.
    private fun changeSub(dsl: String): TestKitProject {
        val project = project(dsl)
        project.write("src/main/java/demo/Calc.java", twoMethods)
        git("commit", "-q", "-am", "two methods")
        project.write("src/main/java/demo/Calc.java", twoMethods.replace("a - b", "b - a"))
        return project
    }

    private fun leftOut(report: String) = Regex("""Left out by since \(lines\): (\d+)""").find(report)!!.groupValues[1]

    private fun mutants(report: String) = Regex("""Mutants: (\d+)""").find(report)!!.groupValues[1].toInt()

    @Test
    fun `by default only the mutants on the changed lines run`() {
        val project = changeSub("mutkt { since = 'HEAD' }")

        project.build()

        val report = project.report.readText()
        assertEquals("2 2", "${mutants(report)} ${leftOut(report)}", report)
    }

    @Test
    fun `sinceScope classes mutates every mutant of a changed class`() {
        val project = changeSub("mutkt { since = 'HEAD'; sinceScope = 'classes' }")

        project.build()

        val report = project.report.readText()
        assertFalse("since (lines)" in report, report)
        assertEquals(4, mutants(report), report)
    }

    @Test
    fun `an unknown sinceScope fails with the two values`() {
        val project = project("mutkt { since = 'HEAD'; sinceScope = 'files' }")

        val result = project.buildAndFail()

        assertTrue("sinceScope must be 'lines' or 'classes', not 'files'" in result.output, result.output)
    }

    // Only a test file changes: the code it covers is mutated, the code it does not reach is not.
    private fun changeGateTest(dsl: String): TestKitProject {
        val project = project(dsl)
        project.write("src/test/java/demo/GateTest.java", gateTest.replace("30", "40"))
        return project
    }

    @Test
    fun `sinceMode tests mutates the code a changed test covers and nothing else`() {
        val project = changeGateTest("mutkt { since = 'HEAD'; sinceMode = 'tests' }")

        project.build()

        val report = project.report.readText()
        assertTrue("demo.Gate" in report && "demo.Calc" !in report, report)
        assertTrue(Regex("""Left out by since \(tests\): \d+""").containsMatchIn(report), report)
        assertFalse("Classes not changed" in report, report)
    }

    @Test
    fun `sinceMode both adds the changed sources to the code the changed tests cover`() {
        val project = changeGateTest("mutkt { since = 'HEAD'; sinceMode = 'both' }")
        project.write("src/main/java/demo/Calc.java", calc("b + a"))

        project.build()

        val report = project.report.readText()
        assertTrue("demo.Gate" in report && "demo.Calc" in report, report)
    }

    @Test
    fun `an unknown sinceMode fails with the three values`() {
        val project = project("mutkt { since = 'HEAD'; sinceMode = 'test' }")

        val result = project.buildAndFail()

        assertTrue("sinceMode must be 'changes', 'tests' or 'both', not 'test'" in result.output, result.output)
    }
}
