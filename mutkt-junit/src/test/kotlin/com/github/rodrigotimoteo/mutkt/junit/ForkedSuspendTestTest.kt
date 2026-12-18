package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds

private const val SUSPEND_TEST = "class CalcTest { @Test suspend fun adds() { assertEquals(5, Calc().add(2, 3)) } }"

private const val RUNNER =
    """
    import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder
    import org.junit.platform.launcher.core.LauncherFactory
    import org.junit.platform.launcher.listeners.SummaryGeneratingListener
    import org.junit.platform.engine.discovery.DiscoverySelectors

    object Runner {
        @JvmStatic
        fun main(args: Array<String>) {
            val summary = SummaryGeneratingListener()
            val request = LauncherDiscoveryRequestBuilder.request()
                .selectors(DiscoverySelectors.selectClass(Class.forName("CalcTest"))).build()
            LauncherFactory.create().execute(request, summary)
            println("STARTED=" + summary.summary.testsStartedCount)
        }
    }
    """

// Jupiter 6 runs a suspend test method; the child JVM has to as well, on a reused child too.
@Tag("platformCompat")
@Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ForkedSuspendTestTest {
    @TempDir
    lateinit var dir: Path

    private fun platform(property: String): List<Path> =
        checkNotNull(System.getProperty(property)) { "Run through the platformCompatTest task" }
            .split(File.pathSeparator)
            .map(Path::of)

    private fun isPlatformJar(jar: Path) = jar.fileName.toString().let { it.startsWith("junit-") || "opentest4j" in it }

    private fun jars(property: String) = runtimeJars().filterNot(::isPlatformJar) + platform(property)

    // Tests started by the Launcher in one plain JVM, where Kotlin and the Platform share a class loader.
    private fun startedInPlainJvm(jars: List<Path>): Int {
        val settings = forkSettingsFor(dir, SUSPEND_TEST, jars)
        val compiled = compileKotlin(RUNNER, inheritClassPath = true).map { ClassFile(it.key, it.value) }
        val runner = writeClasses(dir.resolve("runner"), compiled)
        val classpath =
            (listOf(runner, settings.projectClassDir, settings.testClassDir) + jars).joinToString(File.pathSeparator)
        val java = Path.of(System.getProperty("java.home"), "bin", "java").toString()
        val process = ProcessBuilder(java, "-cp", classpath, "Runner").redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        check(process.waitFor(60, TimeUnit.SECONDS) && process.exitValue() == 0) { output }
        return output
            .lineSequence()
            .first { it.startsWith("STARTED=") }
            .removePrefix("STARTED=")
            .toInt()
    }

    private fun killsInEveryRun(jars: List<Path>) {
        ForkedTestExecutor(forkSettingsFor(dir, SUSPEND_TEST, jars).copy(jvmArgs = INTERPRETED)).use { pool ->
            repeat(3) { assertKilledBy("CalcTest.adds", pool.run(mutantOf(), mutantBytes(), 60.seconds)) }
            assertEquals(1, pool.startedChildren)
        }
    }

    @Test
    fun `Platform 6 runs a suspend test in a plain JVM`() = assertEquals(1, startedInPlainJvm(jars("mutkt.platform6")))

    // Needs the Platform's Kotlin classes and the run's to be the same ones, which the loader layout does not give.
    @Disabled("MUTKT-527")
    @Test
    fun `a suspend test on Platform 6 kills in every run of a reused child`() = killsInEveryRun(jars("mutkt.platform6"))

    @Test
    fun `Platform 5 does not run a suspend test in a plain JVM either`() =
        assertEquals(0, startedInPlainJvm(jars("mutkt.otherPlatform")))
}
