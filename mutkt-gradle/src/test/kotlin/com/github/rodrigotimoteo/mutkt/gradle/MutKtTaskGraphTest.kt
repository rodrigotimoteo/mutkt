package com.github.rodrigotimoteo.mutkt.gradle

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * Why a plugin that wires resources only when a Test task is in the task graph (some Android libraries do) builds
 * different ones under `mutkt` than under the unit-test task: mutkt leaves every Test task out of the graph.
 */
@Tag("e2e")
@Timeout(180)
class MutKtTaskGraphTest {
    @TempDir
    lateinit var dir: File

    @Test
    fun `mutkt alone has no Test task in the task graph, with the Test task requested it has`() {
        val project = TestKitProject(dir)
        project.setUp()
        project.write(
            "build.gradle",
            dir.resolve("build.gradle").readText() +
                """

                gradle.taskGraph.whenReady { g -> println 'GRAPH_HAS_TEST=' + g.allTasks.any { it instanceof Test } }
                tasks.register('both') { dependsOn 'test', 'mutkt' }
                """.trimIndent(),
        )

        val alone = project.build(configurationCache = false)
        val together = project.build("both", configurationCache = false)

        assertTrue("GRAPH_HAS_TEST=false" in alone.output, alone.output)
        assertTrue("GRAPH_HAS_TEST=true" in together.output, together.output)
    }
}
