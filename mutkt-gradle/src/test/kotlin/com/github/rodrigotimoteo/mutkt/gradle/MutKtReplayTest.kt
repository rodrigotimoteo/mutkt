package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.gradle.TestKitProject.Companion.assertSummaryLines
import groovy.json.JsonSlurper
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** `-Pmutkt.mutants` on a real build, with the configuration cache on. */
@Tag("e2e")
@Timeout(180)
class MutKtReplayTest {
    @TempDir
    lateinit var dir: File

    // Two boundaries on one line of one overload and a third in the other: no weak assertion checks an edge.
    private val range =
        """
        package demo;
        public class Range {
            public boolean inside(int x) { return x >= 0 && x <= 10; }
            public boolean inside(int x, int max) { return x <= max; }
        }
        """.trimIndent()

    private val upper = "conditionals-boundary:demo.Range#inside(I)Z:1"
    private val other = "conditionals-boundary:demo.Range#inside(II)Z:0"

    private fun rangeTest(extra: String = "") =
        """
        package demo;
        import org.junit.jupiter.api.Assertions;
        import org.junit.jupiter.api.Test;
        class RangeTest {
            @Test void inside() {
                Range range = new Range();
                Assertions.assertTrue(range.inside(5));
                Assertions.assertFalse(range.inside(-3));
                Assertions.assertFalse(range.inside(20));
                Assertions.assertTrue(range.inside(1, 5));
                Assertions.assertFalse(range.inside(9, 5));
                $extra
            }
        }
        """.trimIndent()

    private fun statuses(): Map<String, String> {
        val report = JsonSlurper().parse(dir.resolve("build/reports/mutkt/mutation-report.json")) as Map<*, *>
        return (report["files"] as Map<*, *>)
            .values
            .flatMap { (it as Map<*, *>)["mutants"] as List<*> }
            .map { it as Map<*, *> }
            .associate { "${it["id"]}" to "${it["status"]}" }
    }

    private fun replay(vararg ids: String) = listOf("-Pmutkt.mutants=${ids.joinToString(",")}")

    @Test
    fun `a replay is not warned about unreached mutants, a full run is`() {
        val project = TestKitProject(dir)
        val unrelated = "package demo;\nclass IdleTest { @org.junit.jupiter.api.Test void idle() { } }"
        project.setUp("", mapOf("demo/Range.java" to range), mapOf("demo/IdleTest.java" to unrelated))

        val full = project.build(arguments = listOf("--warn"))
        assertTrue("No test reached any of the 6 mutants" in full.output, full.output)
        val replayed = project.build(arguments = replay(upper) + "--warn")
        assertTrue("No test reached" !in replayed.output, replayed.output)
    }

    @Test
    fun `a survivor's id replays only that mutant, which a stronger test kills`() {
        val project = TestKitProject(dir)
        val dsl = "mutkt { failBelowScore = 100; samplePercent = 99; maxMutantsPerClass = 1 }"
        project.setUp("", mapOf("demo/Range.java" to range), mapOf("demo/RangeTest.java" to rangeTest()))
        project.build()
        assertEquals("Survived", statuses()[upper], "${statuses()}")
        assertEquals("Survived", statuses()[other], "${statuses()}")

        // The gate, the sample and the cap belong to a full run: none of them applies to a replay.
        project.setUp(dsl, mapOf("demo/Range.java" to range), mapOf("demo/RangeTest.java" to rangeTest()))
        // `--warn` hides lifecycle lines, so the notice shows only as a warning.
        val actions = mapOf("GITHUB_ACTIONS" to "true")
        val weak = project.build(environment = actions, arguments = replay(upper) + "--warn")
        assertEquals(mapOf(upper to "Survived"), statuses(), weak.output)
        assertTrue("MutKt replays 1 mutant" in weak.output, weak.output)
        assertTrue("the gates failBelowScore and failOnNewSurvivors are not applied" in weak.output, weak.output)
        assertTrue("::warning" !in weak.output, weak.output)

        project.write("src/test/java/demo/RangeTest.java", rangeTest("Assertions.assertTrue(range.inside(10));"))
        val strong = project.build(arguments = replay(upper))
        assertEquals(mapOf(upper to "Killed"), statuses(), strong.output)
        assertSummaryLines(project.report.readText(), "Mutants: 1")

        val both = project.build(arguments = replay(upper, other))
        assertEquals(mapOf(upper to "Killed", other to "Survived"), statuses(), both.output)
    }

    @Test
    fun `an unknown id and a baseline update fail with one message`() {
        val project = TestKitProject(dir)
        project.setUp("", mapOf("demo/Range.java" to range), mapOf("demo/RangeTest.java" to rangeTest()))
        val gone = "conditionals-boundary:demo.Range#inside(I)Z:7"

        val unknown = project.buildAndFail(arguments = replay(upper, gone))
        assertTrue("No such mutant: $gone." in unknown.output, unknown.output)

        val update = project.buildAndFail("mutktUpdateBaseline", replay(upper))
        assertTrue("mutkt.mutants cannot be used with mutktUpdateBaseline" in update.output, update.output)
        assertTrue(!dir.resolve("mutkt-baseline.json").exists(), update.output)
    }
}
