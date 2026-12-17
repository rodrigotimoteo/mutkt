package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.domain.SinceMode
import org.gradle.api.GradleException
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class SinceModeTest {
    private fun task(
        mode: String? = null,
        since: String? = null,
    ): MutKtTask {
        val project = ProjectBuilder.builder().build()
        project.pluginManager.apply("java")
        project.pluginManager.apply(MutKtPlugin::class.java)
        return (project.tasks.getByName("mutkt") as MutKtTask).also {
            it.sinceMode.set(mode)
            it.since.set(since)
        }
    }

    @Test
    fun `an unset sinceMode selects the changed sources and tests and both are the opt-ins`() {
        assertEquals(SinceMode.CHANGES, task().sinceSelection())
        assertEquals(SinceMode.CHANGES, task("changes").sinceSelection())
        assertEquals(SinceMode.TESTS, task("tests").sinceSelection())
        assertEquals(SinceMode.BOTH, task("both").sinceSelection())
    }

    @Test
    fun `an unknown sinceMode fails naming the three values`() {
        val failure = assertThrows<GradleException> { task("test", "HEAD").sinceChanges() }

        assertEquals("sinceMode must be 'changes', 'tests' or 'both', not 'test'", failure.message)
    }

    @Test
    fun `sinceMode without since fails and without either nothing is scoped`() {
        val failure = assertThrows<GradleException> { task("tests").sinceChanges() }

        assertEquals("sinceMode needs since: set it to a git ref", failure.message)
        assertNull(task().sinceChanges())
    }
}
