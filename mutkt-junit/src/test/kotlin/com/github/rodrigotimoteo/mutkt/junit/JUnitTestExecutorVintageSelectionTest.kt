package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private const val PASSING =
    "class CalcTest { @org.junit.Test fun adds() { org.junit.Assert.assertEquals(5, Calc().add(2, 3)) } }"

// Missing is compiled and then left off the class path, as a hidden Android framework class is.
private const val MISSING = "class Missing"

class JUnitTestExecutorVintageSelectionTest {
    private val executors = mutableListOf<JUnitTestExecutor>()

    @AfterEach
    fun closeExecutors() = executors.forEach { it.close() }

    private fun baseline(
        tests: String,
        skipped: (String) -> Unit = {},
    ): Outcome {
        val (project, testClasses) = splitClasses("$CALC\n$MISSING\n$tests")
        val present = testClasses.filterNot { it.name == "Missing" }
        val executor = JUnitTestExecutor(project, present, runtimeJars(), listOf("junit-vintage"))
        executors += executor
        return executor.baseline(deadline, null, skipped) {}.outcome
    }

    @Test
    fun `a class without tests whose methods cannot be listed is not selected`() {
        val shadows =
            "open class ShadowBase { fun source(missing: Missing) {} }\n" +
                "class Outer { class Shadow : ShadowBase() }"
        val skipped = mutableListOf<String>()
        assertEquals(Outcome.Survived, baseline("$PASSING\n$shadows", skipped::add))
        assertEquals(1, skipped.size, "$skipped")
        assertTrue(skipped.single().endsWith(": Outer\$Shadow, ShadowBase"), "$skipped")
    }

    @Test
    fun `a class with only a static suite method is not skipped`() {
        val suite =
            "class AllTests { fun source(missing: Missing) {}\n" +
                "companion object { @JvmStatic fun suite(): junit.framework.Test = junit.framework.TestSuite() } }"
        assertThrows(Exception::class.java) { baseline("$PASSING\n$suite") }
    }

    @Test
    fun `a TestCase subclass is not skipped`() {
        val old = "class OldTest : junit.framework.TestCase() { fun testAdds() {}; fun source(missing: Missing) {} }"
        assertThrows(Exception::class.java) { baseline("$PASSING\n$old") }
    }

    @Test
    fun `an inherited RunWith keeps its class selected`() {
        val tests =
            "@org.junit.runner.RunWith(org.junit.runners.JUnit4::class) open class BaseTest\n" +
                "class SubTest : BaseTest() { fun source(missing: Missing) {} }"
        assertThrows(Exception::class.java) { baseline("$PASSING\n$tests") }
    }

    @Test
    fun `a test class whose methods cannot be listed still fails the discovery`() {
        val broken = "class BrokenTest { @org.junit.Test fun adds() {} fun source(missing: Missing) {} }"
        assertThrows(Exception::class.java) { baseline("$PASSING\n$broken") }
    }

    @Test
    fun `an inherited test keeps its class selected`() {
        val tests =
            "open class BaseTest { @org.junit.Test fun fails() { org.junit.Assert.fail() } }\n" +
                "class CalcTest : BaseTest()"
        assertEquals("Killed", baseline(tests).javaClass.simpleName)
    }
}
