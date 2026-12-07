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
        task.engines.set(setOf("junit-jupiter"))
        return task.forkSettings(staged, staged, emptyList(), 1, emptySet()).environment
    }

    @Test
    fun `only what the task sets or changes is kept, each value as a string`() {
        val daemon = mapOf("PATH" to "/bin", "HOME" to "/home/a")
        val environment = mapOf("PATH" to "/bin", "HOME" to "/elsewhere", "ON_TASK" to "secret", "NUMBER" to 42)

        assertEquals(
            mapOf("HOME" to "/elsewhere", "ON_TASK" to "secret", "NUMBER" to "42"),
            taskEnvironment(environment, daemon::get),
        )
    }

    // A configuration-cache entry stores this map; a variable the task did not touch must not be in it, or a later
    // daemon's own value would be overridden by the one the entry was stored with.
    @Test
    fun `a variable the task left alone is not stored, so a later daemon's value stands`() {
        val configuring = mapOf("TOKEN" to "old-daemon", "MODE" to "a")
        val stored = taskEnvironment(configuring + ("ON_TASK" to "x"), configuring::get)

        assertEquals(mapOf("ON_TASK" to "x"), stored)
    }

    @Test
    fun `the stored entries are forwarded as they are`() {
        // Equal to the daemon's value now, as after a reuse under another daemon: still forwarded, the task set it.
        val name = System.getenv().keys.first()
        val stored = mapOf("MUTKT_STORED" to "v", name to System.getenv(name))
        task.testEnvironment.set(stored)

        assertEquals(stored, forkEnvironment())
    }

    @Test
    fun `the test task's own entries reach the fork settings`() {
        project.tasks.named("test", GradleTest::class.java).configure { it.environment("MUTKT_ONLY_ON_TASK", "v") }

        assertEquals(mapOf("MUTKT_ONLY_ON_TASK" to "v"), forkEnvironment())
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
