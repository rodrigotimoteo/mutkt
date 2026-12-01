package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.time.Duration.Companion.seconds

// Tests that read project classes and resources through the system class loader (ASM's ClassReader(String) does) must
// find them in a forked child, as under the test task, where the project is on the system classpath.
@Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ForkedSystemResourceTest {
    @TempDir
    lateinit var dir: Path

    private var executor: ForkedTestExecutor? = null

    @AfterEach
    fun closeExecutor() {
        executor?.close()
    }

    private val expected get() = dir.resolve("expected")

    // The service file names a project class the system loader cannot load, so a JDK lookup through it
    // (FileSystemProvider.installedProviders) would fail if it saw the file. ForkSettings.class is also on MutKt's
    // classpath: the project's copy wins, as on the test task's system classpath.
    private val test =
        """
        class CalcTest {
            @Test fun resources() {
                val expected = java.nio.file.Files.readAllBytes(java.nio.file.Path.of(System.getProperty("expected")))
                assertArrayEquals(expected, ClassLoader.getSystemResourceAsStream("Calc.class")!!.use { it.readBytes() })
                assertEquals(1, ClassLoader.getSystemResources("Calc.class").toList().size)
                assertEquals("data", ClassLoader.getSystemResource("data.txt")!!.readText())
                assertEquals("project", ClassLoader.getSystemResource("$SHADOWED")!!.readText())
                assertNull(ClassLoader.getSystemResource("META-INF/services/java.lang.Runnable"))
                val system = ClassLoader.getSystemClassLoader()
                assertEquals(0, java.util.ServiceLoader.load(Runnable::class.java, system).count())
                assertThrows<ClassNotFoundException> { system.loadClass("Calc") }
            }
        }
        """.trimIndent()

    private fun pool(
        jvmArgs: List<String> = emptyList(),
        source: String = test,
    ): ForkedTestExecutor {
        val settings = forkSettingsFor(dir, source).copy(jvmArgs = listOf("-Dexpected=$expected") + jvmArgs)
        val classes = settings.projectClassDir
        Files.writeString(classes.resolve("data.txt"), "data")
        Files.createDirectories(classes.resolve(SHADOWED).parent)
        Files.writeString(classes.resolve(SHADOWED), "project")
        val services = Files.createDirectories(classes.resolve("META-INF/services"))
        Files.writeString(services.resolve("java.lang.Runnable"), "Calc\n")
        return ForkedTestExecutor(settings).also { executor = it }
    }

    private fun ForkedTestExecutor.runReading(bytes: ByteArray): Outcome {
        Files.write(expected, bytes)
        return run(mutantOf(), bytes, 60.seconds)
    }

    @Test
    fun `the system loader reads the project's classes and resources`() {
        assertEquals(Outcome.Survived, pool().runReading(mutantBytes(CALC)))
    }

    @Test
    fun `the system loader reads the mutant's bytes`() {
        assertEquals(Outcome.Survived, pool().runReading(mutantBytes()))
    }

    @Test
    fun `a reused child reads each run's mutant, not an earlier one`() {
        val pool = pool()
        assertEquals(Outcome.Survived, pool.runReading(mutantBytes()))
        assertEquals(Outcome.Survived, pool.runReading(mutantBytes(CALC.replace("a + b", "a * b"))))
        assertEquals(1, pool.startedChildren)
    }

    // MockK and Byte Buddy attach their agent at run time: the JVM then adds its jar through the system loader.
    @Test
    fun `an agent attached at run time loads`() {
        val source = "object Agent { @JvmStatic fun agentmain(a: String?) { System.setProperty(\"agent\", \"on\") } }"
        val agent = writeJar(dir.resolve("agent.jar"), compileKotlin(source), mapOf("Agent-Class" to "Agent"))
        val attach =
            """
            class CalcTest {
                @Test fun attaches() {
                    val type = ClassLoader.getSystemClassLoader().loadClass("com.sun.tools.attach.VirtualMachine")
                    val vm = type.getMethod("attach", String::class.java).invoke(null, ProcessHandle.current().pid().toString())
                    try { type.getMethod("loadAgent", String::class.java).invoke(vm, "$agent") } finally { type.getMethod("detach").invoke(vm) }
                    assertEquals("on", System.getProperty("agent"))
                }
            }
            """.trimIndent()
        val pool = pool(listOf("-Djdk.attach.allowAttachSelf=true"), attach)
        assertEquals(Outcome.Survived, pool.runReading(mutantBytes(CALC)))
    }

    private companion object {
        const val SHADOWED = "com/github/rodrigotimoteo/mutkt/junit/ForkSettings.class"
    }
}
