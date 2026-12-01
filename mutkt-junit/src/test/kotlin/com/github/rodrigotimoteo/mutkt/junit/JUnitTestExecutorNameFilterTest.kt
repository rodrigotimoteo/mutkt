package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.ClassFilters
import com.github.rodrigotimoteo.mutkt.application.Glob
import com.github.rodrigotimoteo.mutkt.application.TestNameFilter
import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The Test task's filter: class patterns pick the test classes, method patterns the tests at discovery. */
class JUnitTestExecutorNameFilterTest {
    private val executors = mutableListOf<JUnitTestExecutor>()

    @AfterEach
    fun closeExecutors() = executors.forEach { it.close() }

    private fun executor(
        source: String,
        filter: TestNameFilter,
        classFilter: ClassFilters = ClassFilters(),
    ): JUnitTestExecutor {
        val (project, classes) = splitClasses("$IMPORTS$CALC\n$source")
        return JUnitTestExecutor(project, classes, runtimeJars(), testFilter = classFilter, testNameFilter = filter)
            .also { executors += it }
    }

    private fun JUnitTestExecutor.mutantRun() = run(mutantOf(), mutantBytes(), deadline)

    @Test
    fun `a test class the filter excludes never runs, so it cannot fail the baseline`() {
        val suite = "$ADDS\n$SCREENSHOT_TEST"

        assertKilledBy("ScreenshotTest.renders", executor(suite, TestNameFilter()).baseline(deadline).outcome)
        val filtered = executor(suite, TestNameFilter(excludes = listOf("ScreenshotTest")))
        assertEquals(Outcome.Survived, filtered.baseline(deadline).outcome)
        assertKilledBy("CalcTest.adds", filtered.mutantRun())
    }

    @Test
    fun `an excluded test method leaves the rest of its class to run`() {
        val suite =
            "class CalcTest { @Test fun adds() { assertEquals(5, Calc().add(2, 3)) }\n" +
                "@Test fun unrelated() { fail<Unit>(\"red\") } }"
        val executor = executor(suite, TestNameFilter(excludes = listOf("*CalcTest.unrelated")))

        assertEquals(Outcome.Survived, executor.baseline(deadline).outcome)
        assertKilledBy("CalcTest.adds", executor.mutantRun())
    }

    @Test
    fun `include patterns select classes and methods, and the test class globs narrow them further`() {
        val suite =
            "class ATest { @Test fun a() { assertEquals(5, Calc().add(2, 3)) }\n@Test fun other() {} }\n" +
                "class BTest { @Test fun b() { assertEquals(5, Calc().add(2, 3)) } }"

        assertEquals(Outcome.Survived, executor(suite, TestNameFilter(listOf("ATest.other"))).mutantRun())
        assertKilledBy("BTest.b", executor(suite, TestNameFilter(listOf("ATest.other", "BTest"))).mutantRun())
        val narrowed =
            executor(suite, TestNameFilter(listOf("ATest.other", "BTest")), ClassFilters(excludes = listOf(Glob("B*"))))
        assertEquals(Outcome.Survived, narrowed.mutantRun())
    }

    @Test
    fun `a nested test class follows the patterns of its enclosing class`() {
        val suite =
            "class OuterTest { @Nested inner class Inner { $ADDS_METHOD } }\nclass OtherTest { @Test fun other() {} }"

        assertTrue(executor(suite, TestNameFilter(listOf("OuterTest"))).mutantRun() is Outcome.Killed)
        assertTrue(executor(suite, TestNameFilter(listOf("OuterTest.adds"))).mutantRun() is Outcome.Killed)
        assertTrue(executor(suite, TestNameFilter(listOf("OuterTest\$Inner.adds"))).mutantRun() is Outcome.Killed)
        assertEquals(Outcome.NoTests, executor(suite, TestNameFilter(listOf("OuterTest.other"))).mutantRun())
        assertEquals(Outcome.Survived, executor(suite, TestNameFilter(excludes = listOf("OuterTest"))).mutantRun())
    }

    private companion object {
        const val ADDS_METHOD = "@Test fun adds() { assertEquals(5, Calc().add(2, 3)) }"
        const val ADDS = "class CalcTest { $ADDS_METHOD }"
    }
}
