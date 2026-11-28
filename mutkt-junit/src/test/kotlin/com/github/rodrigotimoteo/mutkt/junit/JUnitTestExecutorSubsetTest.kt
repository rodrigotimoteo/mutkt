package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.ClassFilters
import com.github.rodrigotimoteo.mutkt.application.Glob
import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.application.port.TestId
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class JUnitTestExecutorSubsetTest {
    private val executor =
        executorFor(
            "$IMPORTS$CALC\n" +
                "class ATest { @Test fun a() { fail<Unit>(\"a\") } }\n" +
                "class BTest { @Test fun b() { assertEquals(5, Calc().add(2, 3)) } }\n" +
                "class CTest { @Test fun c() { fail<Unit>(\"c\") } }\n" +
                "class MTest { @Test fun passes() {}\n@Test fun fails() { fail<Unit>(\"m\") } }",
        )

    @AfterEach
    fun closeExecutor() = executor.close()

    private fun run(vararg tests: String) = executor.run(mutantOf(), mutantBytes(CALC), deadline, tests.map(::TestId))

    @Test
    fun `runs only the given test classes`() {
        assertEquals(Outcome.Survived, run("BTest"))
    }

    @Test
    fun `runs the given test classes in the given order`() {
        assertKilledBy("CTest.c", run("BTest", "CTest", "ATest"))
        assertKilledBy("ATest.a", run("ATest", "CTest"))
    }

    @Test
    fun `runs only the given test methods of a class`() {
        val run = { tests: List<TestId> -> executor.run(mutantOf(), mutantBytes(CALC), deadline, tests) }
        assertEquals(Outcome.Survived, run(listOf(method("MTest", "passes"))))
        assertKilledBy("MTest.fails", run(listOf(method("MTest", "passes"), method("MTest", "fails"))))
        assertKilledBy("MTest.fails", run(listOf(TestId("MTest"), method("MTest", "passes"))))
    }

    @Test
    fun `a mutant never runs a test class the filter leaves out, so the kill it would make is lost`() {
        val source =
            "$IMPORTS$CALC\nclass ATest { @Test fun a() {} }\n" +
                "class BTest { @Test fun b() { assertEquals(5, Calc().add(2, 3)) } }"
        val (project, classes) = splitClasses(source)

        fun run(filter: ClassFilters) =
            JUnitTestExecutor(project, classes, runtimeJars(), testFilter = filter).use {
                it.run(mutantOf(), mutantBytes(), deadline)
            }

        assertKilledBy("BTest.b", run(ClassFilters()))
        assertEquals(Outcome.Survived, run(ClassFilters(excludes = listOf(Glob("B*")))))
        assertEquals(Outcome.Survived, run(ClassFilters(includes = listOf(Glob("ATest")))))
    }

    @Test
    fun `no test classes means no tests`() {
        assertEquals(Outcome.NoTests, run())
    }

    @Test
    fun `an unknown test class is rejected`() {
        val error = assertThrows<IllegalArgumentException> { run("DTest") }
        assertEquals("No test class DTest", error.message)
    }
}
