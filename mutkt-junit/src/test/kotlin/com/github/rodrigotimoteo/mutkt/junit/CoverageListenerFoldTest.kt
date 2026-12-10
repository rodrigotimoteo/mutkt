package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.Probe
import com.github.rodrigotimoteo.mutkt.application.port.TestId
import com.github.rodrigotimoteo.mutkt.testing.IsolatedClasses
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.platform.engine.discovery.DiscoverySelectors.selectClass
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder.request
import org.junit.platform.launcher.core.LauncherFactory

private const val TESTS =
    "class ATest {\n" +
        "@Test fun adds() { assertEquals(5, Calc().add(2, 3)) }\n" +
        "@Test fun subtracts() { assertEquals(1, Calc().sub(3, 2)) }\n" +
        "}"

class CoverageListenerFoldTest {
    private fun recorded(unselectable: (List<String>) -> List<String>): List<Pair<TestId, Set<Probe>>> {
        val fixture = coverageFixture(TESTS)
        val classes = (fixture.tests + fixture.instrumented.classes).associate { it.name to it.bytes }
        val launcher = LauncherFactory.create()
        val plan = launcher.discover(request().selectors(selectClass(IsolatedClasses(classes).type("ATest"))).build())
        val listener = CoverageListener(ProbeReader(listOf("Calc"))).apply { testClass = "ATest" }
        launcher.execute(plan, listener)
        listener.keepSelectable(unselectable)
        return listener.coverage().tests.map { it.test to it.hits }
    }

    @Test
    fun `a method no id selects is folded into its class with its probes`() {
        val asked = mutableListOf<String>()
        val tests =
            recorded {
                asked += it
                listOf(method("ATest", "subtracts").method!!)
            }
        assertEquals(listOf(method("ATest", "adds").method, method("ATest", "subtracts").method), asked)
        assertEquals(listOf(TestId("ATest") to setOf(SUB), method("ATest", "adds") to setOf(ADD)), tests)
    }

    @Test
    fun `methods every id selects stay apart`() {
        assertEquals(
            listOf(
                TestId("ATest") to setOf(),
                method("ATest", "adds") to setOf(ADD),
                method("ATest", "subtracts") to setOf(SUB),
            ),
            recorded { emptyList() },
        )
    }
}
