package com.github.rodrigotimoteo.mutkt.junit

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class JUnitDiscoveryFailureTest {
    private val source =
        IMPORTS + CALC + "\n" +
            "abstract class Broken(x: Int) : org.junit.jupiter.api.DisplayNameGenerator\n" +
            "@DisplayNameGeneration(Broken::class) class CalcTest {\n" +
            "    @Test fun adds() { assertEquals(5, Calc().add(2, 3)) }\n" +
            "}"

    @Test
    fun `a test class that fails discovery raises TestDiscoveryFailed naming the class`() {
        val (project, classes) = splitClasses(source)
        val failure =
            assertThrows<TestDiscoveryFailed> {
                JUnitTestExecutor(project, classes, runtimeJars()).use { it.baseline(deadline) }
            }
        val message = failure.message.orEmpty()
        assertTrue(message.contains("CalcTest"), message)
        assertTrue(message.split("caused by").size > 2, message)
    }
}
