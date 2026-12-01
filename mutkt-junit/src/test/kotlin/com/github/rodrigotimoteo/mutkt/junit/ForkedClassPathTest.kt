package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.time.Duration.Companion.seconds

// A test that starts a JVM on java.class.path (a shutdown-hook or CLI end-to-end test) must find the project's classes
// there, as under the test task, and run the same classes as the test itself: the mutant during a mutant run.
@Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ForkedClassPathTest {
    @TempDir
    lateinit var dir: Path

    private var executor: ForkedTestExecutor? = null

    @AfterEach
    fun closeExecutor() {
        executor?.close()
    }

    // CalcMain is a test class, so the spawned JVM needs both class directories and the stdlib jar.
    private val test =
        """
        object CalcMain { @JvmStatic fun main(args: Array<String>) { println(Calc().add(2, 3)) } }

        class CalcTest {
            @Test fun spawns() {
                val java = java.nio.file.Path.of(System.getProperty("java.home"), "bin", "java").toString()
                val process =
                    ProcessBuilder(java, "-cp", System.getProperty("java.class.path"), "CalcMain")
                        .redirectErrorStream(true)
                        .start()
                val output = process.inputStream.bufferedReader().readText().trim()
                assertEquals(0, process.waitFor(), output)
                assertEquals("5", output)
                // The property changes, not the system class loader.
                assertThrows<ClassNotFoundException> { ClassLoader.getSystemClassLoader().loadClass("Calc") }
            }
        }
        """.trimIndent()

    private fun pool() = ForkedTestExecutor(forkSettingsFor(dir, test)).also { executor = it }

    @Test
    fun `a JVM started on java dot class dot path runs the project's classes`() {
        val pool = pool()
        assertEquals(Outcome.Survived, pool.baseline(60.seconds).outcome)
        assertEquals(Outcome.Survived, pool.run(mutantOf(), mutantBytes(CALC), 60.seconds))
    }

    @Test
    fun `a JVM started during a mutant run runs the mutant, and the next run the original again`() {
        val pool = pool()
        assertKilledBy("CalcTest.spawns", pool.run(mutantOf(), mutantBytes(), 60.seconds))
        assertEquals(Outcome.Survived, pool.run(mutantOf(), mutantBytes(CALC), 60.seconds))
        assertEquals(1, pool.startedChildren)
    }
}
