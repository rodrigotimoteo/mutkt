package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.time.Duration.Companion.seconds

// jimfs and similar libraries register a handler class through java.protocol.handler.pkgs, which the JDK looks up
// through the system class loader; in a child that loader holds MutKt's jars only (ADR 0014).
@Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ForkedUrlHandlerTest {
    @TempDir
    lateinit var dir: Path

    private var executor: ForkedTestExecutor? = null

    @AfterEach
    fun closeExecutor() {
        executor?.close()
    }

    private fun urlTest(body: String): Outcome {
        val test = "class CalcTest { @Test fun adds() { $body; assertEquals(5, Calc().add(2, 3)) } }"
        val settings = forkSettingsFor(dir, test)
        writeClasses(settings.projectClassDir, HANDLER.map { ClassFile(it.key, it.value) })
        val pool = ForkedTestExecutor(settings).also { executor = it }
        return pool.run(mutantOf(), mutantBytes(CALC), 60.seconds)
    }

    @Test
    fun `a later run sees its own handler class, not the first run's`() {
        val test =
            "class CalcTest { @Test fun adds() { System.setProperty(\"java.protocol.handler.pkgs\", \"fake\"); " +
                "val seen = try { java.net.URI(\"proto:x\").toURL().openConnection(); \"\" } " +
                "catch (e: IllegalStateException) { e.message }; " +
                "assertEquals(System.identityHashCode(Calc::class.java.classLoader).toString(), seen) } }"
        val settings = forkSettingsFor(dir, test)
        writeClasses(settings.projectClassDir, LOADER_HANDLER.map { ClassFile(it.key, it.value) })
        val pool = ForkedTestExecutor(settings).also { executor = it }

        assertEquals(Outcome.Survived, pool.run(mutantOf(), mutantBytes(CALC), 60.seconds))
        assertEquals(Outcome.Survived, pool.run(mutantOf(), mutantBytes(CALC), 60.seconds))
    }

    @Test
    fun `a handler class named by java protocol handler pkgs is found for a URL`() {
        val outcome =
            urlTest(
                "System.setProperty(\"java.protocol.handler.pkgs\", \"fake\"); " +
                    "assertEquals(\"proto\", java.net.URI(\"proto:x\").toURL().protocol)",
            )
        assertEquals(Outcome.Survived, outcome)
    }

    private companion object {
        // Tells which class loader defined it.
        val LOADER_HANDLER =
            compileKotlin(
                """
                package fake.proto

                import java.net.URL
                import java.net.URLConnection
                import java.net.URLStreamHandler

                class Handler : URLStreamHandler() {
                    override fun openConnection(url: URL): URLConnection =
                        throw IllegalStateException(System.identityHashCode(javaClass.classLoader).toString())
                }
                """.trimIndent(),
            )
        val HANDLER =
            compileKotlin(
                """
                package fake.proto

                import java.net.URL
                import java.net.URLConnection
                import java.net.URLStreamHandler

                class Handler : URLStreamHandler() {
                    override fun openConnection(url: URL): URLConnection = throw UnsupportedOperationException()
                }
                """.trimIndent(),
            )
    }
}
