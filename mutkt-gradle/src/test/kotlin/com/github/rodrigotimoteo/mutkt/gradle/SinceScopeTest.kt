package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.api.GradleException
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class SinceScopeTest {
    private fun task(scope: String? = null): MutKtTask {
        val project = ProjectBuilder.builder().build()
        project.pluginManager.apply("java")
        project.pluginManager.apply(MutKtPlugin::class.java)
        return (project.tasks.getByName("mutkt") as MutKtTask).also { it.sinceScope.set(scope) }
    }

    @Test
    fun `an unset sinceScope selects lines and classes is the opt-out`() {
        assertTrue(task().sinceByLines())
        assertTrue(task("lines").sinceByLines())
        assertFalse(task("classes").sinceByLines())
    }

    @Test
    fun `an unknown sinceScope fails naming the two values`() {
        val failure = assertThrows<GradleException> { task("line").sinceByLines() }

        assertEquals("sinceScope must be 'lines' or 'classes', not 'line'", failure.message)
    }

    @Test
    fun `sinceScope without since fails and without either nothing is scoped`() {
        val failure = assertThrows<GradleException> { task("classes").sinceChanges() }

        assertEquals("sinceScope needs since: set it to a git ref", failure.message)
        assertNull(task().sinceChanges())
    }
}
