package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.gradle.api.GradleException
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** A baseline that runs no test fails the task with the setting that caused it, instead of scoring 0%. */
@Tag("e2e")
class MutKtNoTestsTest {
    @TempDir
    lateinit var dir: File

    @Test
    fun `tests of an engine the engines setting leaves out fail the run naming the engines on the classpath`() {
        val task = task(JUNIT4_FIXTURE)

        val error = assertThrows<GradleException> { task.runAnalysis() }

        val message = error.message.orEmpty()
        assertTrue(message.startsWith("No test ran in the baseline, so no mutant was scored: "), message)
        assertTrue("the engines setting runs junit-jupiter, which found no test" in message, message)
        val registered = message.substringAfter("registers the JUnit Platform engines ").substringBefore(":")
        assertEquals(setOf("junit-jupiter", "junit-vintage"), registered.split(", ").toSet(), message)
        assertTrue(message.endsWith("set engines to the ids of the engines your tests use"), message)
        assertFalse("includeTags" in message, message)
        assertFalse(
            task.reportsDir
                .get()
                .asFile
                .resolve("mutkt.txt")
                .exists(),
            "no report may be written",
        )
    }

    @Test
    fun `a module without test classes discovers no mutant, writes no report and does not fail`() {
        val task = task(JUPITER_FIXTURE, withTests = false)
        // An unknown operator fails as soon as mutants are discovered, and an include filter no class matches fails
        // like the Test task: neither may happen when there is nothing to analyse.
        task.operators.set(setOf("no-such-operator"))
        task.testIncludePatterns.add("demo.*")
        val reports =
            task.reportsDir
                .get()
                .asFile
                .apply { mkdirs() }
        reports.resolve("mutkt.txt").writeText("an earlier run")

        task.analyse()

        assertEquals(emptyList<String>(), reports.list().orEmpty().toList())
        assertFalse(
            task.historyFile
                .get()
                .asFile
                .exists(),
            "no history may be written",
        )
    }

    @Test
    fun `test class globs that leave out every test class are named instead of the engines`() {
        val task = task(JUPITER_FIXTURE)
        task.includeTests.add("other.**")

        val error = assertThrows<GradleException> { task.runAnalysis() }

        assertEquals(
            "No test ran in the baseline, so no mutant was scored: the test class globs leave out every test class " +
                "(1 compiled; includeTests = [other.**])",
            error.message,
        )
    }

    @Test
    fun `class-file patterns of the Test task that leave out every test class are named instead of the engines`() {
        val task = task(JUPITER_FIXTURE)
        task.testClassExcludes.add("**/CalcTest.class")

        val error = assertThrows<GradleException> { task.runAnalysis() }

        assertEquals(
            "No test ran in the baseline, so no mutant was scored: the Test task's include and exclude patterns " +
                "leave out every test class (1 compiled; excludes = [**/CalcTest.class])",
            error.message,
        )
    }

    @Test
    fun `a Test task filter that leaves out every test class is named instead of the engines`() {
        val task = task(JUPITER_FIXTURE)
        task.testIncludePatterns.add("demo.Other")
        task.testFailOnNoMatchingTests.set(false)

        val error = assertThrows<GradleException> { task.runAnalysis() }

        assertEquals(
            "No test ran in the baseline, so no mutant was scored: the Test task's filter leaves out every test " +
                "class (1 compiled; includeTestsMatching = [demo.Other])",
            error.message,
        )
    }

    @Test
    fun `tag filters are named next to the engines`() {
        val task = task(JUPITER_FIXTURE)
        task.includeTags.add("slow")

        val error = assertThrows<GradleException> { task.runAnalysis() }

        assertTrue("includeTags = [slow] can also leave out every test" in error.message.orEmpty(), error.message)
    }

    @Test
    fun `an engine the test runtime classpath does not register is named before any test JVM starts`() {
        val task = task(JUNIT4_FIXTURE, jars = VINTAGE_ONLY)

        val error = assertThrows<GradleException> { task.runAnalysis() }

        assertEquals(
            "engines contains junit-jupiter, but the test runtime classpath registers only junit-vintage: " +
                "remove it or add the engine",
            error.message,
        )
    }

    @Test
    fun `a classpath without any engine is named as such`() {
        val task = task(JUNIT4_FIXTURE, jars = Regex("^(junit-4|kotlin-stdlib)"))

        val error = assertThrows<GradleException> { task.checkEnginesRegistered() }

        assertEquals(
            "engines contains junit-jupiter, but the test runtime classpath registers no JUnit Platform engine: " +
                "remove it or add the engine",
            error.message,
        )
    }

    @Test
    fun `the vintage engine MutKt supplies is not reported missing next to one that is`() {
        val task = task(JUNIT4_FIXTURE, jars = Regex("^(junit-4|kotlin-stdlib)"))
        task.engines.set(setOf("junit-vintage", "junit-jupiter"))

        val error = assertThrows<GradleException> { task.checkEnginesRegistered() }

        assertEquals(
            "engines contains junit-jupiter, but the test runtime classpath registers no JUnit Platform engine: " +
                "remove it or add the engine",
            error.message,
        )
    }

    @Test
    fun `an engine of unknown id on the classpath leaves the engines unchecked`() {
        val task = task(JUNIT4_FIXTURE, jars = Regex("^(junit-4|kotlin-stdlib)"))
        task.engines.set(setOf("own-engine"))
        assertThrows<GradleException> { task.checkEnginesRegistered() }
        val custom = dir.resolve("custom").also { it.resolve("META-INF/services").mkdirs() }
        custom.resolve("META-INF/services/org.junit.platform.engine.TestEngine").writeText("demo.OwnEngine\n")
        task.testRuntimeClasspath.from(custom)

        assertDoesNotThrow { task.checkEnginesRegistered() }
    }

    private fun task(
        source: String,
        withTests: Boolean = true,
        jars: Regex = JARS,
    ): MutKtTask {
        val compiled = compileKotlin(source, inheritClassPath = true)
        val main = dir.resolve("main").also { write(it, compiled.filterKeys { name -> !name.endsWith("Test") }) }
        val tests =
            dir.resolve("test").also {
                it.mkdirs()
                write(it, compiled.filterKeys { name -> withTests && name.endsWith("Test") })
            }
        val project = ProjectBuilder.builder().withProjectDir(dir.resolve("project")).build()
        project.pluginManager.apply("java")
        project.pluginManager.apply(MutKtPlugin::class.java)
        return (project.tasks.getByName("mutkt") as MutKtTask).apply {
            classesDirs.setFrom(main)
            testClassesDirs.setFrom(tests)
            sourceDirs.setFrom(dir.resolve("none"))
            testRuntimeClasspath.setFrom(
                main,
                tests,
                runtimeJars().map { it.toFile() }.filter { jars.containsMatchIn(it.name) },
            )
        }
    }

    private fun write(
        root: File,
        classes: Map<String, ByteArray>,
    ) = classes.forEach { (name, bytes) ->
        root.resolve(name.replace('.', '/') + ".class").apply { parentFile.mkdirs() }.writeBytes(bytes)
    }

    private companion object {
        // Jupiter and the vintage engine with JUnit 4, as in a build with both; the Launcher comes from the plugin.
        val JARS =
            Regex(
                "^(junit-jupiter|junit-vintage-engine|junit-4|hamcrest-core|junit-platform-(engine|commons)|" +
                    "opentest4j|apiguardian|kotlin-stdlib)",
            )

        val VINTAGE_ONLY =
            Regex(
                "^(junit-vintage-engine|junit-4|hamcrest-core|junit-platform-(engine|commons)|opentest4j|" +
                    "apiguardian|kotlin-stdlib)",
            )

        val JUPITER_FIXTURE =
            """
            package demo

            import org.junit.jupiter.api.Assertions.assertEquals
            import org.junit.jupiter.api.Test

            class Calc {
                fun add(a: Int, b: Int): Int = a + b
            }

            class CalcTest {
                @Test
                fun adds() = assertEquals(5, Calc().add(2, 3))
            }
            """.trimIndent()

        val JUNIT4_FIXTURE =
            """
            package demo

            import org.junit.Assert.assertEquals
            import org.junit.Test

            class Calc {
                fun add(a: Int, b: Int): Int = a + b
            }

            class CalcTest {
                @Test
                fun adds() = assertEquals(5, Calc().add(2, 3))
            }
            """.trimIndent()
    }
}
