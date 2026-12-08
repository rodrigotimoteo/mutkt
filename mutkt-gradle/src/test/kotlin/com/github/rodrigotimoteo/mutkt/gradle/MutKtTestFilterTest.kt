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
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import org.gradle.api.tasks.testing.Test as GradleTest

/**
 * The Test task's filter (includeTestsMatching, excludeTestsMatching, failOnNoMatchingTests) and its include and
 * exclude class-file patterns select the tests.
 */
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
        task.engines.set(setOf("junit-jupiter"))
        return task.forkSettings(staged, staged, emptyList(), 1, emptySet()).testNameFilter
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

        val message =
            assertThrows<GradleException> { task.checkTestFilterMatches(shapes, emptySet()) }.message.orEmpty()
        assertTrue("[demo.Missing*]" in message && "failOnNoMatchingTests" in message, message)

        filter("test") { filter.isFailOnNoMatchingTests = false }
        assertDoesNotThrow { task.checkTestFilterMatches(shapes, emptySet()) }
        filter("test") {
            filter.isFailOnNoMatchingTests = true
            filter.includeTestsMatching("CalcTest.adds")
        }
        assertDoesNotThrow { task.checkTestFilterMatches(shapes, emptySet()) }
        // A class the Test task's class-file patterns leave out is never a candidate for its filter.
        assertThrows<GradleException> { task.checkTestFilterMatches(shapes, setOf("demo.CalcTest")) }
    }

    @Test
    fun `include patterns that name a nested test class match it`() {
        val inner = "demo.OuterTest\$Inner"
        val shapes = TestClassShapes(emptyList(), mapOf(inner to emptySet()), emptySet(), setOf(inner))
        filter("test") { filter.includeTestsMatching("OuterTest.adds") }

        assertDoesNotThrow { task.checkTestFilterMatches(shapes, emptySet()) }
    }

    @Test
    fun `the Test task's include and exclude class-file patterns leave test classes out of the runs`(
        @TempDir dir: Path,
    ) {
        val names = listOf("demo/CalcTest", "demo/CalcIntegrationTest", "demo/CalcIntegrationTest\$Inner", "other/Help")
        names.forEach { Files.createDirectories(dir.resolve(it).parent) }
        names.forEach { Files.write(dir.resolve("$it.class"), byteArrayOf()) }
        assertEquals(emptySet<String>(), task.testClassesLeftOut(dir))

        filter("test") {
            include("demo/**")
            exclude("**/*IntegrationTest*")
        }
        val leftOut = task.testClassesLeftOut(dir)

        assertEquals(setOf("demo.CalcIntegrationTest", "demo.CalcIntegrationTest\$Inner", "other.Help"), leftOut)
        val staged = Staged(dir, emptyMap())
        task.engines.set(setOf("junit-jupiter"))
        val settings = task.forkSettings(staged, staged, emptyList(), 1, leftOut)
        assertEquals(leftOut, settings.excludeTests.toSet())
        assertEquals(setOf("demo/**"), task.testClassIncludes.get())
    }
}
