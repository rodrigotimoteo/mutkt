package com.github.rodrigotimoteo.mutkt.gradle

import groovy.json.JsonSlurper
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** `mutkt-exclusions.txt` as a task input on a real build, with the configuration cache on. */
@Tag("e2e")
@Timeout(240)
class MutKtExclusionsTest {
    @TempDir
    lateinit var dir: File

    private fun ignored(): Map<String, String?> {
        val report = JsonSlurper().parse(dir.resolve("build/reports/mutkt/mutation-report.json")) as Map<*, *>
        return (report["files"] as Map<*, *>)
            .values
            .flatMap { (it as Map<*, *>)["mutants"] as List<*> }
            .map { it as Map<*, *> }
            .filter { it["status"] == "Ignored" }
            .associate { "${it["mutatorName"]}" to it["statusReason"] as String? }
    }

    @Test
    fun `adding or editing the file reruns the task and a malformed row fails with its line`() {
        val project = TestKitProject(dir)
        project.setUp("mutkt { operators.addAll('arithmetic', 'return-vals') }")

        assertEquals(TaskOutcome.SUCCESS, project.build().task(":mutkt")?.outcome)
        assertEquals(emptyMap<String, String?>(), ignored())
        assertEquals(TaskOutcome.UP_TO_DATE, project.build().task(":mutkt")?.outcome)

        project.write("mutkt-exclusions.txt", "# why\ndemo.Calc | add | arithmetic | * | equivalent\n")
        val added = project.build()
        assertEquals(TaskOutcome.SUCCESS, added.task(":mutkt")?.outcome, added.output)
        assertEquals(mapOf("arithmetic" to "equivalent"), ignored())
        assertEquals(TaskOutcome.UP_TO_DATE, project.build().task(":mutkt")?.outcome)
        assertTrue("\nIgnored by exclusion file: 1\n" in project.report.readText(), project.report.readText())

        project.write("mutkt-exclusions.txt", "demo.Calc | add | arithmetic | * | other reason\n")
        val edited = project.build()
        assertEquals(TaskOutcome.SUCCESS, edited.task(":mutkt")?.outcome, edited.output)
        assertEquals(mapOf("arithmetic" to "other reason"), ignored())

        project.write("mutkt-exclusions.txt", "demo.Calc | add | arithmetic | * | other reason\ndemo.Calc | add\n")
        val bad = project.buildAndFail()
        assertTrue("mutkt-exclusions.txt:2 needs 5 fields" in bad.output, bad.output)
    }
}
