package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** The heap of the test JVMs in a real build: Gradle's default for test workers, or the task's own setting. */
@Tag("e2e")
@Tag("matrix")
@Timeout(240)
class MutKtTestHeapBuildTest {
    @TempDir
    lateinit var dir: File

    // The first run (the test task) records the heap; the second (mutkt's children) must see the same one.
    private val heapTest =
        """
        package demo;
        import java.nio.file.Files;
        import java.nio.file.Path;
        import org.junit.jupiter.api.Assertions;
        import org.junit.jupiter.api.Test;
        public class CalcTest {
            @Test void adds() throws Exception {
                Path seen = Path.of("build", "heap.txt");
                long heap = Runtime.getRuntime().maxMemory();
                if (Files.exists(seen)) Assertions.assertEquals(Long.parseLong(Files.readString(seen).trim()), heap);
                else Files.writeString(seen, Long.toString(heap));
                Assertions.assertEquals(5, new Calc().add(2, 3));
            }
        }
        """.trimIndent()

    @OnGradleVersions
    fun `the children get Gradle's default heap for test workers when the task sets none`(version: String) {
        assertSameHeapAsTestTask("", version)
        assertEquals(512L, recordedHeapMb())
    }

    @OnGradleVersions
    fun `the children get the heap the test task sets`(version: String) {
        assertSameHeapAsTestTask("tasks.named('test') { maxHeapSize = '256m'; minHeapSize = '64m' }", version)
        assertEquals(256L, recordedHeapMb())
    }

    @OnGradleVersions
    fun `a MaxHeapSize flag in jvmArgs does not change the children's heap`(version: String) {
        assertSameHeapAsTestTask("tasks.named('test') { jvmArgs '-XX:MaxHeapSize=2g' }", version)
        assertEquals(512L, recordedHeapMb())
    }

    private fun recordedHeapMb(): Long =
        dir
            .resolve("build/heap.txt")
            .readText()
            .trim()
            .toLong() / MB

    private fun assertSameHeapAsTestTask(
        dsl: String,
        version: String,
    ) {
        val project = TestKitProject(dir, version)
        project.setUp(dsl, tests = mapOf("demo/CalcTest.java" to heapTest))

        val recorded = project.build("test")
        assertEquals(TaskOutcome.SUCCESS, recorded.task(":test")?.outcome, recorded.output)
        val result = project.build()
        assertEquals(TaskOutcome.SUCCESS, result.task(":mutkt")?.outcome, result.output)
        TestKitProject.assertSummaryLines(project.report.readText(), "SURVIVED     0")
    }

    private companion object {
        const val MB = 1L shl 20
    }
}
