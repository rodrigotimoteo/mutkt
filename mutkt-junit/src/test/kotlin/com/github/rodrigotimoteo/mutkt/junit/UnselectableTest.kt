package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.testing.IsolatedClasses
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.platform.launcher.core.LauncherFactory

private const val ADDS = "[engine:junit-jupiter]/[class:ATest]/[method:adds()]"

class UnselectableTest {
    private fun unselectable(vararg ids: String): List<String> {
        val fixture = coverageFixture("class ATest { @Test fun adds() { assertEquals(5, Calc().add(2, 3)) } }")
        val loader = IsolatedClasses(fixture.tests.associate { it.name to it.bytes }).type("ATest").classLoader
        return unselectable(LauncherFactory.create(), ids.toList(), emptyList(), loader)
    }

    @Test
    fun `an id that selects its test is kept`() = assertEquals(emptyList<String>(), unselectable(ADDS))

    @Test
    fun `an id that selects nothing is unselectable`() {
        val missing = "[engine:junit-jupiter]/[class:ATest]/[method:gone()]"
        assertEquals(listOf(missing), unselectable(ADDS, missing))
    }

    // A parameterized class's invocation is registered while it runs, whatever the method's name holds.
    @Test
    fun `an id through a class template invocation is unselectable`() {
        val ids =
            listOf(
                "[engine:junit-jupiter]/[class-template:ATest]/[class-template-invocation:#1]/[method:adds()]",
                "[engine:junit-jupiter]/[class-template:ATest]/[class-template-invocation:#2]/[method:adds # one()]",
            )
        assertEquals(ids, unselectable(*ids.toTypedArray()))
    }
}
