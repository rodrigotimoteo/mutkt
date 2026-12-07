package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** A `targetClasses` entry that selects no class is named in a warning, instead of a silent run with no mutants. */
@Tag("e2e")
@Timeout(120)
class MutKtTargetClassesTest {
    @TempDir
    lateinit var dir: File

    private val sources = mapOf("com/example/a/B.java" to B)
    private val tests = mapOf("com/example/a/BTest.java" to B_TEST)

    @Test
    fun `a single-star pattern over a nested package warns naming that pattern`() {
        val project = TestKitProject(dir)
        project.setUp("mutkt { targetClasses.add('com.example.*') }", sources, tests)

        val result = project.build()

        assertEquals(TaskOutcome.SUCCESS, result.task(":mutkt")?.outcome, result.output)
        assertTrue("targetClasses matched no class:" in result.output, result.output)
        assertTrue("com.example.* matched 0 classes; nearest packages: com.example.a" in result.output, result.output)
        assertTrue("`**`" in result.output, result.output)
    }

    @Test
    fun `an entry that matches nothing beside one that matches is a warning`() {
        val project = TestKitProject(dir)
        project.setUp("mutkt { targetClasses.addAll('com.example.**', 'com.exmaple.*') }", sources, tests)

        val result = project.build()

        assertEquals(TaskOutcome.SUCCESS, result.task(":mutkt")?.outcome, result.output)
        assertTrue("com.exmaple.* matched 0 classes" in result.output, result.output)
        assertTrue("Mutants: 0" !in project.report.readText(), project.report.readText())
        assertTrue(
            "targetClasses matched no class: com.exmaple.*" in project.report.readText(),
            project.report.readText(),
        )
        val json = project.report.resolveSibling("mutation-report.json").readText()
        assertTrue("\"unmatchedTargetClasses\": [\n      \"com.exmaple.*\"\n    ]" in json, json)
    }

    private companion object {
        const val B = "package com.example.a;\npublic class B { public int add(int a, int b) { return a + b; } }\n"

        val B_TEST =
            """
            package com.example.a;
            import org.junit.jupiter.api.Assertions;
            import org.junit.jupiter.api.Test;
            public class BTest {
                @Test void adds() { Assertions.assertEquals(5, new B().add(2, 3)); }
            }
            """.trimIndent()
    }
}
