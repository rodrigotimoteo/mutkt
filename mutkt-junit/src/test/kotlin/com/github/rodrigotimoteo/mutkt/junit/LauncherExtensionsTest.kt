package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.junit.fork.writeClassFiles
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList

class LauncherExtensionsTest {
    @TempDir
    lateinit var dir: Path

    @AfterEach
    fun clearProperty() {
        listOf("mutkt.session", "mutkt.started", "mutkt.deactivated").forEach(System::clearProperty)
    }

    // Missing and MissingBase stay off the classpath, as the classes of another runner a listener was built for.
    private val listeners =
        """
        import org.junit.platform.launcher.LauncherSession
        import org.junit.platform.launcher.LauncherSessionListener
        import org.junit.platform.launcher.TestExecutionListener
        import org.junit.platform.launcher.TestPlan
        class Missing
        open class MissingBase
        class Opened : LauncherSessionListener {
            override fun launcherSessionOpened(session: LauncherSession) { System.setProperty("mutkt.session", "opened") }
        }
        class NeedsMissing : LauncherSessionListener { private val missing = Missing() }
        class FailsWhenOpened : LauncherSessionListener {
            override fun launcherSessionOpened(session: LauncherSession) { Missing() }
        }
        class ExtendsMissing : MissingBase(), LauncherSessionListener
        class Started : TestExecutionListener {
            override fun testPlanExecutionStarted(plan: TestPlan) { System.setProperty("mutkt.started", "yes") }
        }
        class DeactivatedListener : TestExecutionListener {
            init { System.setProperty("mutkt.deactivated", "yes") }
        }
        """.trimIndent()

    private val extensionTypes =
        listOf("LauncherSessionListener", "LauncherDiscoveryListener", "PostDiscoveryFilter", "TestExecutionListener")

    private fun extensionsJar(): Path {
        val classes = compileKotlin(listeners, inheritClassPath = true) - setOf("Missing", "MissingBase")
        val root = writeClassFiles(dir.resolve("extensions"), classes.map { ClassFile(it.key, it.value) })
        val services = Files.createDirectories(root.resolve("META-INF/services"))
        extensionTypes.forEach { type ->
            val providers =
                when (type) {
                    "LauncherSessionListener" -> "NeedsMissing\nExtendsMissing\nFailsWhenOpened\nOpened"
                    "TestExecutionListener" -> "Started\nDeactivatedListener"
                    else -> ""
                }
            Files.writeString(services.resolve("org.junit.platform.launcher.$type"), "NoSuchProvider\n$providers")
        }
        // JUnit's pattern syntax: comma-separated class names, * for any characters.
        Files.writeString(
            root.resolve("junit-platform.properties"),
            "junit.platform.execution.listeners.deactivate = com.example.Other, Deactivated*",
        )
        return root
    }

    private fun baseline(
        test: String,
        skipped: (String) -> Unit = {},
    ): Outcome {
        val (project, tests) = splitClasses("$IMPORTS$CALC\nclass CalcTest { @Test fun check() { $test } }")
        return JUnitTestExecutor(project, tests, runtimeJars() + listOf(extensionsJar())).use {
            it.baseline(deadline, null, skipped) {}.outcome
        }
    }

    @Test
    fun `launcher extensions that cannot load are skipped and the others still run`() {
        assertEquals(Outcome.Survived, baseline("assertEquals(\"opened\", System.getProperty(\"mutkt.session\"))"))
    }

    @Test
    fun `the baseline names each skipped extension with its cause`() {
        val skipped = mutableListOf<String>()
        baseline("", skipped::add)
        assertEquals(7, skipped.size, "$skipped")
        assertEquals(4, skipped.count { "Provider NoSuchProvider not found" in it }, "$skipped")
        assertTrue(
            skipped.any { "NeedsMissing could not be instantiated" in it && "ClassNotFoundException: Missing" in it },
            "$skipped",
        )
        assertTrue(
            skipped.any { "(LauncherSessionListener)" in it && "NoClassDefFoundError: MissingBase" in it },
            "$skipped",
        )
    }

    // The listener instantiates, so only calling it shows that its classes are missing; the run goes on without it.
    @Test
    fun `a session listener that fails to open with a missing class is skipped once`() {
        val skipped = mutableListOf<String>()
        baseline("", skipped::add)
        assertEquals(1, skipped.count { "FailsWhenOpened" in it && "NoClassDefFoundError: Missing" in it }, "$skipped")
    }

    @Test
    fun `the child sends the skipped extensions of the baseline to the log`() {
        val logged = CopyOnWriteArrayList<String>()
        val settings =
            forkSettingsFor(
                dir.resolve("fork"),
                "class CalcTest { @Test fun adds() {} }",
                runtimeJars() + listOf(extensionsJar()),
            )
        ForkedTestExecutor(
            settings,
            logged::add,
        ).use { assertEquals(Outcome.Survived, it.baseline(deadline, null).outcome) }
        assertEquals(7, logged.count { "launcher extension" in it }, "$logged")
    }

    // Left out by name, so its constructor never runs.
    @Test
    fun `test execution listeners matching the deactivation pattern are left out`() {
        val test =
            "assertEquals(\"yes\", System.getProperty(\"mutkt.started\")); " +
                "assertNull(System.getProperty(\"mutkt.deactivated\"))"
        assertEquals(Outcome.Survived, baseline(test))
    }
}
