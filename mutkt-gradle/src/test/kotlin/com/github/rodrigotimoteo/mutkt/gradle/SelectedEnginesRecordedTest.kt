package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.application.AnalysisConfig
import com.github.rodrigotimoteo.mutkt.application.ClassFilters
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.time.Duration.Companion.minutes

/** Unset `engines` is empty, so what a run records must be the engines it selected. */
class SelectedEnginesRecordedTest {
    @TempDir
    lateinit var dir: File

    @Test
    fun `the history key and the report name the detected engines`() {
        val task = task()
        val none = Staged(dir.toPath(), emptyMap())
        val config = AnalysisConfig(ClassFilters(), TimeoutSetting(1.minutes, isDefault = true), parallelism = 1)

        val history = task.historyReuse(none, none, testClassShapes(emptyList()), emptyList(), config)

        assertEquals(setOf("kotest"), history.fingerprint.engines)
        assertEquals(listOf("kotest"), task.runInfo().engines)
    }

    private fun task(): MutKtTask {
        val project = ProjectBuilder.builder().withProjectDir(dir.resolve("project")).build()
        project.pluginManager.apply("java")
        project.pluginManager.apply(MutKtPlugin::class.java)
        val engine = dir.resolve("engine").also { it.resolve("META-INF/services").mkdirs() }
        engine
            .resolve("META-INF/services/org.junit.platform.engine.TestEngine")
            .writeText("io.kotest.runner.junit.platform.KotestJunitPlatformTestEngine\n")
        return (project.tasks.getByName("mutkt") as MutKtTask).apply { testRuntimeClasspath.setFrom(engine) }
    }
}
