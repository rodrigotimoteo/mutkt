package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.application.TestNameFilter
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertThrows
import java.nio.file.Path
import org.gradle.api.tasks.testing.Test as GradleTest

/** The Test task's filter (includeTestsMatching, excludeTestsMatching, failOnNoMatchingTests) selects the tests. */
class MutKtTestFilterTest {
    private val project: Project =
        ProjectBuilder.builder().build().also {
            it.pluginManager.apply("java")
            it.pluginManager.apply(MutKtPlugin::class.java)
        }

    private val task get() = project.tasks.getByName("mutkt") as MutKtTask

    private fun filter(
        name: String,
        configure: GradleTest.() -> Unit,
    ) = project.tasks.named(name, GradleTest::class.java).configure(configure)

    private fun forkFilter(): TestNameFilter {
        val staged = Staged(Path.of("main"), emptyMap())
        return task.forkSettings(staged, staged, emptyList(), 1).testNameFilter
    }

    @Test
    fun `reads the filter of the Test task testTask names, set after the plugin`() {
        project.tasks.register("testH2", GradleTest::class.java)
        filter("test") { filter.excludeTestsMatching("*ScreenshotTest") }
        filter("testH2") {
            filter.includeTestsMatching("demo.*")
            filter.excludeTestsMatching("*ScreenshotTest.renders")
            filter.isFailOnNoMatchingTests = false
        }

        assertEquals(TestNameFilter(excludes = listOf("*ScreenshotTest")), forkFilter())
        assertEquals(true, task.testFailOnNoMatchingTests.get())

        project.extensions
            .getByType(MutKtExtension::class.java)
            .testTask
            .set("testH2")
        assertEquals(TestNameFilter(listOf("demo.*"), listOf("*ScreenshotTest.renders")), forkFilter())
        assertEquals(false, task.testFailOnNoMatchingTests.get())
    }

    @Test
    fun `include patterns that can match no test class fail unless the Test task allows it`() {
        val shapes = TestClassShapes(emptyList(), mapOf("demo.CalcTest" to emptySet()), emptySet(), emptySet())
        filter("test") { filter.includeTestsMatching("demo.Missing*") }

        val message = assertThrows<GradleException> { task.checkTestFilterMatches(shapes) }.message.orEmpty()
        assertTrue("[demo.Missing*]" in message && "failOnNoMatchingTests" in message, message)

        filter("test") { filter.isFailOnNoMatchingTests = false }
        assertDoesNotThrow { task.checkTestFilterMatches(shapes) }
        filter("test") {
            filter.isFailOnNoMatchingTests = true
            filter.includeTestsMatching("CalcTest.adds")
        }
        assertDoesNotThrow { task.checkTestFilterMatches(shapes) }
    }

    @Test
    fun `include patterns that name a nested test class match it`() {
        val inner = "demo.OuterTest\$Inner"
        val shapes = TestClassShapes(emptyList(), mapOf(inner to emptySet()), emptySet(), setOf(inner))
        filter("test") { filter.includeTestsMatching("OuterTest.adds") }

        assertDoesNotThrow { task.checkTestFilterMatches(shapes) }
    }
}
