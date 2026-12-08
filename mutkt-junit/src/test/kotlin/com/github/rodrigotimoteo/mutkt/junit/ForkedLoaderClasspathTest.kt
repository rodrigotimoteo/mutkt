package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.time.Duration.Companion.seconds

// Annotation processor test libraries (Google compile-testing, room-compiler-processing-testing) take their compile
// classpath from the test's loader: each loader up to the system or platform one must be a URLClassLoader.
@Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ForkedLoaderClasspathTest {
    @TempDir
    lateinit var dir: Path

    private var executor: ForkedTestExecutor? = null

    @AfterEach
    fun closeExecutor() {
        executor?.close()
    }

    @Test
    fun `the classpath read from the test's class loader chain holds the project and its dependencies`() {
        val pool = ForkedTestExecutor(forkSettingsFor(dir, WALKS)).also { executor = it }

        assertEquals(Outcome.Survived, pool.baseline(60.seconds).outcome)
    }

    private companion object {
        val WALKS =
            """
            class CalcTest {
                @Test fun walks() {
                    val ends = listOf(ClassLoader.getSystemClassLoader(), ClassLoader.getPlatformClassLoader())
                    val files = mutableListOf<java.io.File>()
                    var loader: ClassLoader = javaClass.classLoader
                    while (loader !in ends) {
                        val urls = loader as? java.net.URLClassLoader ?: fail("not a URLClassLoader: " + loader)
                        files += urls.urLs.map { java.io.File(it.toURI()) }
                        loader = urls.parent
                    }
                    listOf("Calc.class", "CalcTest.class").forEach { name ->
                        assertTrue(files.any { java.io.File(it, name).isFile }, name + " not in " + files)
                    }
                    val jupiter = java.io.File(Test::class.java.protectionDomain.codeSource.location.toURI())
                    assertTrue(jupiter in files, "no Jupiter in " + files)
                }
            }
            """.trimIndent()
    }
}
