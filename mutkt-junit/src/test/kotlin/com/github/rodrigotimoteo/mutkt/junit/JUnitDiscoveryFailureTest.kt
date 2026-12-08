package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.application.port.TestId
import com.github.rodrigotimoteo.mutkt.domain.KillKind
import com.github.rodrigotimoteo.mutkt.junit.fork.writeClassFiles
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import org.junit.platform.commons.JUnitException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.time.Duration.Companion.seconds

private const val ISSUE_CLASS = "org.junit.platform.launcher.core.DiscoveryIssueException"

// The bundled Platform predates 1.13: this stands in for its exception (same name, supertype and no cause).
private const val ISSUE_SOURCE =
    "package org.junit.platform.launcher.core\n" +
        "class DiscoveryIssueException(message: String) : org.junit.platform.commons.JUnitException(message)"

private const val ISSUE =
    "Class.forName(\"$ISSUE_CLASS\", true, javaClass.classLoader).getConstructor(String::class.java)\n" +
        ".newInstance(\"critical issue:\\n\\n(1) [ERROR] Could not configure\" +\n" +
        "\"\\n\\tIllegalStateException: bad\\n\\t\\tat Calc.add(Calc.kt:1)\" +\n" +
        "\"\\n\\t... 7 more\\n(2) [ERROR] second\") as RuntimeException"

private const val ISSUE_DIAGNOSTIC = "(1) [ERROR] Could not configure IllegalStateException: bad (2) [ERROR] second"

private const val JUNIT_EXCEPTION = "org.junit.platform.commons.JUnitException"
private const val WRAPPED = "$JUNIT_EXCEPTION(\"engine failed\", IllegalStateException(\"bad\"))"
private const val REFUSAL = "$JUNIT_EXCEPTION(\"no engine matched\")"
private const val UNLINKED = "$JUNIT_EXCEPTION(\"engine failed\", NoClassDefFoundError(\"gone\"))"
private const val LONG = "$JUNIT_EXCEPTION(\"engine failed\", IllegalStateException(\"x\".repeat(10_000)))"

// Jupiter creates the generator while it discovers CalcTest, which initializes Fixture.
private const val FAILING_INITIALIZER =
    "object Fixture { val sum = Calc().add(2, 3).also { check(it == 5) { \"add is broken\" } } }\n" +
        "class Gen : DisplayNameGenerator.Standard() { init { Fixture.sum } }\n" +
        "@DisplayNameGeneration(Gen::class) class CalcTest { @Test fun adds() {} }"

// A post-discovery filter, since the bundled Platform wraps whatever an engine throws: [thrown] comes out of
// discover() only when Calc.add is broken.
private fun failingDiscovery(thrown: String) =
    "class Refuses : org.junit.platform.launcher.PostDiscoveryFilter {\n" +
        "    override fun apply(test: org.junit.platform.engine.TestDescriptor):" +
        " org.junit.platform.engine.FilterResult {\n" +
        "        if (Calc().add(2, 3) != 5) throw $thrown\n" +
        "        return org.junit.platform.engine.FilterResult.included(\"\")\n" +
        "    }\n" +
        "}\n" +
        "class CalcTest { @Test fun adds() { assertEquals(5, Calc().add(2, 3)) } }"

@Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class JUnitDiscoveryFailureTest {
    @TempDir
    lateinit var dir: Path

    // The service file that registers the filter, and the stand-in exception.
    private fun classpath(): List<Path> {
        val issue = compileKotlin(ISSUE_SOURCE, inheritClassPath = true).map { ClassFile(it.key, it.value) }
        val extension = writeClassFiles(dir.resolve("extension"), issue)
        val services = Files.createDirectories(extension.resolve("META-INF/services"))
        Files.writeString(services.resolve("org.junit.platform.launcher.PostDiscoveryFilter"), "Refuses")
        return runtimeJars() + listOf(extension)
    }

    private fun inProcess(
        thrown: String,
        calc: String = CALC,
    ): JUnitTestExecutor {
        val (project, tests) = splitClasses("$IMPORTS$calc\n${failingDiscovery(thrown)}")
        return JUnitTestExecutor(project, tests, classpath())
    }

    private fun forked(
        thrown: String,
        calc: String = CALC,
    ) = ForkedTestExecutor(forkSettingsFor(dir, failingDiscovery(thrown), classpath(), calc = calc))

    private fun assertDiscoveryKill(
        diagnostic: String,
        outcome: Outcome,
    ) {
        val killed = outcome as Outcome.Killed
        assertEquals("CalcTest", killed.by)
        assertEquals(TestId("CalcTest"), killed.test)
        assertEquals(KillKind.EXCEPTION, killed.kind)
        val reason = killed.discoveryFailure.orEmpty()
        assertTrue(reason.startsWith("Discovering CalcTest failed: "), reason)
        assertTrue(diagnostic in reason, reason)
        assertFalse("Calc.kt:1" in reason, reason)
        assertFalse("7 more" in reason, reason)
    }

    @Test
    fun `a test class that fails discovery raises TestDiscoveryFailed naming the class`() {
        val (project, classes) = splitClasses("$IMPORTS$CALC\n$BROKEN_DISCOVERY_TEST")
        val failure =
            assertThrows<TestDiscoveryFailed> {
                JUnitTestExecutor(project, classes, runtimeJars()).use { it.baseline(deadline) }
            }
        val message = failure.message.orEmpty()
        assertTrue(message.contains("CalcTest"), message)
        assertTrue(message.split("caused by").size > 2, message)
    }

    @Test
    fun `a discovery issue that only the mutant triggers is a kill by that class`() {
        inProcess(ISSUE).use {
            assertDiscoveryKill(ISSUE_DIAGNOSTIC, it.run(mutantOf(), mutantBytes(), deadline))
            assertEquals(Outcome.Survived, it.run(mutantOf(), mutantBytes(CALC), deadline))
        }
    }

    @Test
    fun `a wrapped engine failure that only the mutant triggers is a kill with its causes`() {
        inProcess(WRAPPED).use {
            val cause = "engine failed caused by java.lang.IllegalStateException: bad"
            assertDiscoveryKill(cause, it.run(mutantOf(), mutantBytes(), deadline))
        }
    }

    @Test
    fun `an initializer that only the mutant makes throw during discovery is a kill`() {
        executorFor("$IMPORTS$CALC\n$FAILING_INITIALIZER").use {
            val reason = (it.run(mutantOf(), mutantBytes(), deadline) as Outcome.Killed).discoveryFailure.orEmpty()
            assertTrue("ExceptionInInitializerError" in reason && "add is broken" in reason, reason)
            assertEquals(Outcome.Survived, it.run(mutantOf(), mutantBytes(CALC), deadline))
        }
    }

    @Test
    fun `a long reason is cut at 4096 characters`() {
        inProcess(LONG).use {
            val reason = (it.run(mutantOf(), mutantBytes(), deadline) as Outcome.Killed).discoveryFailure.orEmpty()
            assertEquals(4096, reason.length)
            assertTrue(reason.endsWith("x…"), reason.takeLast(20))
        }
    }

    @Test
    fun `a launcher refusal or a linkage error is not a kill`() {
        listOf(REFUSAL, UNLINKED).forEach { thrown ->
            inProcess(thrown).use {
                assertThrows<JUnitException>(thrown) { it.run(mutantOf(), mutantBytes(), deadline) }
            }
        }
    }

    @Test
    fun `a forked discovery kill on a reused child is confirmed on a fresh child, which is kept`() {
        forked(ISSUE).use { pool ->
            assertEquals(Outcome.Survived, pool.run(mutantOf(), mutantBytes(CALC), 60.seconds))

            assertDiscoveryKill(ISSUE_DIAGNOSTIC, pool.run(mutantOf(), mutantBytes(), 60.seconds))
            assertEquals(2, pool.startedChildren)

            assertEquals(Outcome.Survived, pool.run(mutantOf(), mutantBytes(CALC), 60.seconds))
            assertEquals(2, pool.startedChildren)
        }
    }

    @Test
    fun `a forked launcher refusal is an error of the test JVM`() {
        forked(REFUSAL).use { pool ->
            val failure = assertThrows<IllegalStateException> { pool.run(mutantOf(), mutantBytes(), 60.seconds) }
            assertTrue("no engine matched" in failure.message.orEmpty(), failure.message)
        }
    }

    @Test
    fun `a discovery issue on the original classes fails the forked baseline`() {
        forked(ISSUE, CALC_MUTANT).use { pool ->
            val failure = assertThrows<IllegalStateException> { pool.baseline(60.seconds, null) }
            assertTrue("Could not configure" in failure.message.orEmpty(), failure.message)
        }
    }
}
