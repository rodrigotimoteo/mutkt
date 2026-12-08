package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.time.Duration.Companion.seconds

// Gradle takes the system loader's parent for the platform loader, and a TestKit build in debug mode runs in the test
// JVM: in a forked child that loader holds MutKt's classpath, whose kotlin-stdlib then serves the build's classes.
@Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ForkedSystemParentTest {
    @TempDir
    lateinit var dir: Path

    private val test =
        """
        object Reflecting : java.util.function.Supplier<Int> {
            override fun get() = Reflecting::class.members.size
        }
        class CalcTest {
            @Test fun reflects() {
                val urls = System.getProperty("java.class.path").split(java.io.File.pathSeparator)
                    .map { java.io.File(it).toURI().toURL() }.toTypedArray()
                java.net.URLClassLoader(urls, ClassLoader.getSystemClassLoader().parent).use { isolated ->
                    val type = isolated.loadClass("Reflecting")
                    assertSame(isolated, type.classLoader)
                    val members = (type.getField("INSTANCE").get(null) as java.util.function.Supplier<*>).get()
                    assertTrue(members as Int > 0)
                }
            }
        }
        """.trimIndent()

    @Test
    fun `a loader over the system loader's parent reflects on Kotlin classes`() {
        ForkedTestExecutor(forkSettingsFor(dir, test)).use {
            assertEquals(Outcome.Survived, it.run(mutantOf(), mutantBytes(CALC), 60.seconds))
        }
    }
}
