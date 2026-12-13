package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.nio.file.Path
import kotlin.time.Duration.Companion.seconds

// Running out of memory is an ERROR however the child learns of it: never a kill, never a bare exit code.
@Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ForkedOutOfMemoryTest {
    @TempDir
    lateinit var dir: Path

    private var executor: ForkedTestExecutor? = null

    @AfterEach
    fun closeExecutor() {
        executor?.close()
    }

    private fun pool(
        test: String,
        jvmArgs: List<String> = emptyList(),
    ) = ForkedTestExecutor(forkSettingsFor(dir, test).copy(jvmArgs = jvmArgs)).also { executor = it }

    private fun ForkedTestExecutor.runMutant(bytes: ByteArray = mutantBytes(CALC)) = run(mutantOf(), bytes, 60.seconds)

    @ParameterizedTest
    @ValueSource(strings = ["-XX:+ExitOnOutOfMemoryError", "-XX:+CrashOnOutOfMemoryError"])
    fun `a build's flag that ends the JVM on out of memory does not change the result`(flag: String) {
        val test = "class CalcTest { @Test fun adds() { assertEquals(5, Calc().add(2, 3)) } }"
        val huge = mutantBytes("class Calc { fun add(a: Int, b: Int): Int = LongArray(Int.MAX_VALUE - 8).size }")

        assertEquals(OOM, pool(test, listOf(flag)).runMutant(huge))
    }

    @Test
    fun `a child that runs out of memory before the tests start is an error that says so`() {
        assertEquals(OOM, pool(halting("true")).runMutant())
    }

    @Test
    fun `a reused child that runs out of memory before the tests start is retried on a fresh child`() {
        // True from the second run in a JVM on: each run has its own class loader, and discovery asks more than once.
        val run = "System.identityHashCode(javaClass.classLoader)"
        val pool = pool(halting("System.getProperties().getOrPut(\"mutkt.run\") { $run } != $run"))
        assertEquals(Outcome.Survived, pool.runMutant())

        assertEquals(Outcome.Survived, pool.runMutant())
        assertEquals(2, pool.startedChildren)
    }

    @Test
    fun `a baseline that runs out of memory before the tests start says so`() {
        val error = assertThrows<IllegalStateException> { pool(halting("true")).baseline(60.seconds, null) }

        val first =
            error.message
                .orEmpty()
                .lineSequence()
                .first()
        assertTrue("the test JVM ran out of memory" in first, error.message)
    }

    // Jupiter creates the generator while it discovers the tests, before the child reports Started. 117 is the status
    // of a child too short of memory to say anything.
    private fun halting(condition: String) =
        "class Halt : DisplayNameGenerator.Standard() { init { if ($condition) Runtime.getRuntime().halt(117) } }\n" +
            "@DisplayNameGeneration(Halt::class) class CalcTest { @Test fun adds() {} }"

    private companion object {
        val OOM = Outcome.LoadError("the test JVM ran out of memory")
    }
}
