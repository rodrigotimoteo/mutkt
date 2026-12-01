package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.application.port.TestId
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.time.Duration.Companion.seconds

@Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ForkedCoverageTest {
    @TempDir
    lateinit var dir: Path

    private var executor: ForkedTestExecutor? = null

    @AfterEach
    fun closeExecutor() {
        executor?.close()
    }

    private val fixture =
        coverageFixture(
            "class ATest { @Test fun adds() { assertEquals(5, Calc().add(2, 3)) } }\n" +
                "class CTest { @Test fun subtracts() { assertEquals(1, Calc().sub(3, 2)) } }",
        )

    private fun executor(
        extraClasspath: List<Path> = emptyList(),
        classes: CoverageFixture = fixture,
    ): ForkedTestExecutor {
        val settings =
            forkSettingsFor(dir, "").copy(
                projectClassDir = writeClasses(dir.resolve("project"), classes.project),
                testClassDir = writeClasses(dir.resolve("tests"), classes.tests),
                classpath = runtimeJars() + extraClasspath,
            )
        return ForkedTestExecutor(settings).also { executor = it }
    }

    @Test
    fun `the forked baseline runs on the instrumented classes and returns their coverage`() {
        val baseline = executor().baseline(LONG, fixture.instrumented)
        assertEquals(Outcome.Survived, baseline.outcome)
        val hits = baseline.coverage!!.tests.map { it.test to it.hits }
        val expected =
            listOf(
                TestId("ATest") to setOf(),
                method("ATest", "adds") to setOf(ADD),
                TestId("CTest") to setOf(),
                method("CTest", "subtracts") to setOf(SUB),
            )
        assertEquals(expected, hits)
    }

    @Test
    fun `a red forked baseline on the probed classes brings back the coverage of the classes that passed`() {
        val red =
            coverageFixture(
                "class ATest { @Test fun adds() { assertEquals(5, Calc().add(2, 3)) } }\n" +
                    "class BTest { @Test fun fails() { Calc().sub(3, 2); fail<Unit>(\"slow\") } }",
            )
        val baseline = executor(classes = red).baseline(LONG, red.instrumented)
        assertEquals(listOf(TestId("BTest")), baseline.failures.map { it.test })
        val hits = baseline.coverage!!.tests.associate { it.test to it.hits }
        assertEquals(setOf(ADD), hits[method("ATest", "adds")])
        assertEquals(setOf(SUB), hits[method("BTest", "fails")])
    }

    @Test
    fun `a forked baseline that exits its JVM names the probed classes`() {
        val exiting = coverageFixture("class ATest { @Test fun exits() { System.exit(7) } }")
        val pool = executor(classes = exiting)
        val error = assertThrows<IllegalStateException> { pool.baseline(LONG, exiting.instrumented) }
        val message = error.message.orEmpty()
        assertTrue(message.startsWith("the test JVM exited with code 7 on the probed classes"), message)
    }

    @Test
    fun `a forked run executes only the given test classes, in order`() {
        val pool = executor()
        val run = { tests: List<String> -> pool.run(mutantOf(), bothWrong, LONG, tests.map(::TestId)) }
        assertKilledBy("CTest.subtracts", run(listOf("CTest", "ATest")))
        assertKilledBy("ATest.adds", run(listOf("ATest", "CTest")))
        assertEquals(Outcome.NoTests, run(emptyList()))
    }

    @Test
    fun `a forked run executes only the given test methods`() {
        val run = executor().run(mutantOf(), bothWrong, LONG, listOf(method("CTest", "subtracts")))
        assertKilledBy("CTest.subtracts", run)
    }

    @Test
    fun `with Robolectric on the classpath the baseline reads the probes of sandbox copies`() {
        val robolectric = mapOf("org.robolectric.internal.SandboxManager" to compileKotlin("class X").getValue("X"))
        val jar = writeJar(Files.createDirectories(dir.resolve("jars")).resolve("robolectric.jar"), robolectric)
        val sandboxed = coverageFixture(SANDBOX_TEST)
        val baseline = executor(listOf(jar), sandboxed).baseline(LONG, sandboxed.instrumented)
        assertEquals(Outcome.Survived, baseline.outcome)
        val expected = listOf(TestId("ATest") to setOf(), method("ATest", "adds") to setOf(ADD))
        assertEquals(expected, baseline.coverage!!.tests.map { it.test to it.hits })
    }

    private companion object {
        val LONG = 60.seconds

        val bothWrong = mutantBytes("class Calc { fun add(a: Int, b: Int) = a - b\nfun sub(a: Int, b: Int) = a + b }")
    }
}
