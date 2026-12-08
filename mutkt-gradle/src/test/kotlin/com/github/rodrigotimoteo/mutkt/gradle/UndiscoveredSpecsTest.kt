package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class UndiscoveredSpecsTest {
    @TempDir
    lateinit var dir: File

    private val shapes =
        TestClassShapes(
            emptyList(),
            mapOf("demo.CartSpec" to emptySet(), "demo.PriceSpec" to emptySet(), "demo.LegacyTest" to emptySet()),
            emptySet(),
            emptySet(),
            mapOf("demo.CartSpec" to "kotest", "demo.PriceSpec" to "kotest", "demo.LegacyTest" to "junit-vintage"),
        )

    @Test
    fun `one line names the classes of each engine that none of the selected engines discovers`() {
        val warning = task().undiscoveredSpecsWarning(shapes, listOf("junit-jupiter"), emptySet())

        assertEquals(
            "MutKt runs no test of 1 junit-vintage classes (demo.LegacyTest); 2 kotest classes " +
                "(demo.CartSpec, demo.PriceSpec) because engines selects junit-jupiter: " +
                "set engines = setOf(\"junit-jupiter\", \"junit-vintage\", \"kotest\")$HINT",
            warning,
        )
    }

    @Test
    fun `JUnit 4 classes left out next to Jupiter name both engines to set`() {
        val task = task().apply { excludeTests.add("demo.*Spec") }

        assertEquals(
            "MutKt runs no test of 1 junit-vintage classes (demo.LegacyTest) because engines selects " +
                "junit-jupiter: set engines = setOf(\"junit-jupiter\", \"junit-vintage\")$HINT",
            task.undiscoveredSpecsWarning(shapes, listOf("junit-jupiter"), emptySet()),
        )
    }

    @Test
    fun `selected engines, excluded classes and left-out classes are not named`() {
        val task = task().apply { excludeTests.add("demo.PriceSpec") }

        assertNull(task.undiscoveredSpecsWarning(shapes, listOf("kotest", "junit-vintage"), emptySet()))
        assertEquals(
            "MutKt runs no test of 1 junit-vintage classes (demo.LegacyTest) because engines selects kotest: " +
                "set engines = setOf(\"junit-vintage\", \"kotest\")$HINT",
            task.undiscoveredSpecsWarning(shapes, listOf("kotest"), setOf("demo.CartSpec")),
        )
    }

    private fun task(): MutKtTask {
        val project = ProjectBuilder.builder().withProjectDir(dir).build()
        project.pluginManager.apply("java")
        project.pluginManager.apply(MutKtPlugin::class.java)
        return project.tasks.getByName("mutkt") as MutKtTask
    }

    private companion object {
        const val HINT = ", with each engine on the test runtime classpath (MutKt can supply junit-vintage)"
    }
}
