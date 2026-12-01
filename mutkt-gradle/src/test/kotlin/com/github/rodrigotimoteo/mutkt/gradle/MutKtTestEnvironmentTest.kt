package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.api.Project
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import java.nio.file.Path
import org.gradle.api.tasks.testing.Test as GradleTest

/** The Test task's environment reaches the test JVMs: the entries it sets or changes, on top of the daemon's. */
class MutKtTestEnvironmentTest {
    private val project: Project =
        ProjectBuilder.builder().build().also {
            it.pluginManager.apply("java")
            it.pluginManager.apply(MutKtPlugin::class.java)
        }

    private val task get() = project.tasks.getByName("mutkt") as MutKtTask

    private fun forkEnvironment(): Map<String, String> {
        val staged = Staged(Path.of("main"), emptyMap())
        return task.forkSettings(staged, staged, emptyList(), 1, emptySet()).environment
    }

    @Test
    fun `the entries the test task sets or changes are forwarded, the daemon's own are not repeated`() {
        val inherited = System.getenv().keys.first()
        project.tasks.named("test", GradleTest::class.java).configure {
            it.environment("MUTKT_ONLY_ON_TASK", "secret")
            // A non-string value reaches the JVM as its string, as the test task passes it.
            it.environment("MUTKT_NUMBER", 42)
            it.environment(inherited, System.getenv(inherited) + "-changed")
        }

        assertEquals(
            mapOf(
                "MUTKT_ONLY_ON_TASK" to "secret",
                "MUTKT_NUMBER" to "42",
                inherited to System.getenv(inherited) + "-changed",
            ),
            forkEnvironment(),
        )
    }

    @Test
    fun `an untouched test task forwards nothing`() {
        assertEquals(emptyMap<String, String>(), forkEnvironment())
    }

    @Test
    fun `the environment of the Test task that testTask names is read`() {
        project.tasks.register("dbTest", GradleTest::class.java) { it.environment("DB_URL", "jdbc:h2:mem:") }
        val extension = project.extensions.getByType(MutKtExtension::class.java)
        extension.testTask.set("dbTest")

        assertEquals(mapOf("DB_URL" to "jdbc:h2:mem:"), forkEnvironment())
    }

    // Like the test task's own environment: not an input, so its values (secrets, often) are never fingerprinted.
    @Test
    fun `the environment is not a task input`() {
        project.tasks.named("test", GradleTest::class.java).configure { it.environment("MUTKT_ONLY_ON_TASK", "secret") }

        val inputs = task.inputs.properties
        assertFalse(inputs.values.any { "secret" in "$it" }, inputs.toString())
    }
}
