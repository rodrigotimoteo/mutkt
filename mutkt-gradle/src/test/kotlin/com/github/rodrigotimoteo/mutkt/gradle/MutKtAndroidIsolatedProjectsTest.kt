package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** An Android build with isolated projects on: MutKt must not read the task graph of other projects. */
@Tag("agp")
class MutKtAndroidIsolatedProjectsTest {
    @TempDir
    lateinit var dir: File

    private val android get() = AndroidBuild(dir)

    @Test
    fun `mutkt runs in an Android library with isolated projects`() {
        android.setUp(AndroidBuild.REPOSITORIES)
        android.write(
            "gradle.properties",
            "android.onlyEnableUnitTestForTheTestedBuildType=false\n" +
                "org.gradle.unsafe.isolated-projects=true\norg.gradle.isolated-projects=true\n",
        )

        android.write("settings.gradle", "rootProject.name = 'sample'\ninclude 'other'\n")
        android.write("other/build.gradle", "tasks.register('ping')\n")
        val runner = android.runner("mutkt")

        // Another project's task in the graph is what isolated projects forbid MutKt to read.
        val result = runner.withArguments(runner.arguments + ":other:ping").build()

        assertNotNull(result.task(":other:ping"), result.output)
        assertEquals(TaskOutcome.SUCCESS, result.task(":mutkt")?.outcome, result.output)
    }
}
