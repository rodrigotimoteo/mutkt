package com.github.rodrigotimoteo.mutkt.junit

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class JUnitDiscoveryFailureTest {
    @Test
    fun `a test class that fails discovery raises TestDiscoveryFailed naming the class`() {
        val (project, classes) = splitClasses("$IMPORTS$CALC\n$BROKEN_DISCOVERY_TEST")
        val failure =
            assertThrows<TestDiscoveryFailed> {
                JUnitTestExecutor(project, classes, runtimeJars()).use { it.baseline(deadline) }
            }
        val message = failure.message.orEmpty()
        assertTrue(message.contains("CalcTest"), message)
        assertTrue(message.split("caused by").size > 2, message)
    }
}
