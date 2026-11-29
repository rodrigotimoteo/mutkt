package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import kotlin.time.Duration.Companion.seconds

// Robolectric builds its sandbox from the context loader's URLs in order, and resources resolve first match.
@Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ForkedClasspathOrderTest {
    @TempDir
    lateinit var dir: Path

    private val test =
        """
        class OrderTest {
            @Test fun order() {
                val urls = (javaClass.classLoader as java.net.URLClassLoader).urLs.map { java.nio.file.Path.of(it.toURI()) }
                assertEquals(System.getProperty("expected"), urls.joinToString(java.io.File.pathSeparator))
            }
        }
        """.trimIndent()

    private val base by lazy { forkSettingsFor(dir, test) }

    private fun baseline(
        classpath: List<Path>,
        expected: List<Path>,
    ): Outcome {
        val settings =
            base.copy(
                classpath = classpath,
                jvmArgs = listOf("-Dexpected=" + expected.joinToString(File.pathSeparator)),
            )
        return ForkedTestExecutor(settings).use { it.baseline(60.seconds).outcome }
    }

    @Test
    fun `the loader searches the classpath in its order, with the class directories where they stand`() {
        val resources = Files.createDirectory(dir.resolve("resources"))
        val classpath = listOf(resources, base.testClassDir) + base.classpath + listOf(base.projectClassDir)
        assertEquals(Outcome.Survived, baseline(classpath, expected = classpath))
    }

    @Test
    fun `class directories missing from the classpath come first`() {
        val expected = listOf(base.projectClassDir, base.testClassDir) + base.classpath
        assertEquals(Outcome.Survived, baseline(base.classpath, expected))
    }
}
