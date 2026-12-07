package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.api.GradleException
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** Android unit tests run on JUnit 4 without any Platform engine unless the build says otherwise. */
class AndroidEnginesTest {
    @TempDir
    lateinit var dir: File

    @Test
    fun `unset engines on an Android classpath with only JUnit 4 select the vintage engine`() {
        assertEquals(listOf("junit-vintage"), task("junit-4.13.2.jar").selectedEngines())
    }

    @Test
    fun `the Jupiter API without an engine still names the artifact to add`() {
        val task = task("junit-4.13.2.jar", "junit-jupiter-api-5.11.0.jar")

        val error = assertThrows<GradleException> { task.selectedEngines() }

        assertTrue("junit-jupiter-engine" in error.message.orEmpty(), error.message)
    }

    // Only the names matter: a jar that does not exist registers no engine.
    private fun task(vararg jars: String): MutKtTask =
        ProjectBuilder
            .builder()
            .withProjectDir(dir)
            .build()
            .tasks
            .register("mutkt", MutKtAndroidTask::class.java)
            .get()
            .apply { testRuntimeClasspath.setFrom(jars.map(dir::resolve)) }
}
