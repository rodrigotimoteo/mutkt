package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.application.port.TestId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import kotlin.time.Duration.Companion.seconds

private const val HASH_TESTS =
    "class ATest {\n" +
        "@Test fun `adds # one`() { Calc().add(2, 3) }\n" +
        "@RepeatedTest(2) fun `adds # twice`() { Calc().add(2, 3) }\n" +
        "@Nested inner class `with # (nesting)` { @Test fun `adds # (nested)`() { Calc().add(2, 3) } }\n" +
        "@Test fun `subtracts (plain)`() { assertEquals(1, Calc().sub(3, 2)) }\n" +
        "}"

// Jupiter 5.14 and newer cannot select a method with "#" in its name by the unique id it reports for it.
@Tag("platformCompat")
@Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ForkedHashNameTest {
    @TempDir
    lateinit var dir: Path

    private val platform6: List<Path> by lazy {
        checkNotNull(System.getProperty("mutkt.platform6")) { "Run through the platformCompatTest task" }
            .split(File.pathSeparator)
            .map(Path::of)
    }

    private fun isPlatformJar(jar: Path) = jar.fileName.toString().let { it.startsWith("junit-") || "opentest4j" in it }

    private fun pool() =
        ForkedTestExecutor(
            forkSettingsFor(dir, HASH_TESTS, runtimeJars().filterNot(::isPlatformJar) + platform6, calc = PLAIN_CALC),
        )

    @Test
    fun `tests with a hash in their names are selected with their class`() {
        pool().use { pool ->
            val coverage = pool.baseline(60.seconds, coverageFixture(HASH_TESTS).instrumented).coverage!!

            val plain =
                TestId("ATest", "[engine:junit-jupiter]/[class:ATest]/[method:subtracts (plain)()]")
            assertEquals(
                listOf(TestId("ATest") to setOf(ADD), plain to setOf(SUB)),
                coverage.tests.map { it.test to it.hits },
            )
            val mutant = mutantBytes("class Calc { fun add(a: Int, b: Int) = a - b\nfun sub(a: Int, b: Int) = a - b }")
            assertEquals(Outcome.Survived, pool.run(mutantOf(), mutant, 60.seconds, listOf(TestId("ATest"))))
        }
    }
}
