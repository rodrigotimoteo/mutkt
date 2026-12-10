package com.github.rodrigotimoteo.mutkt.gradle

import io.mockk.every
import io.mockk.mockk
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.gradle.jvm.toolchain.JavaLauncher
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.File
import org.gradle.api.tasks.testing.Test as GradleTest

/** The JVM settings the task copies from the Test task. */
class MutKtTaskJvmTest {
    private fun project(vararg plugins: String): Project =
        ProjectBuilder.builder().build().also { project ->
            plugins.forEach(project.pluginManager::apply)
            project.pluginManager.apply(MutKtPlugin::class.java)
        }

    private fun Project.mutkt(): MutKtExtension = extensions.getByType(MutKtExtension::class.java)

    private fun Project.task(): MutKtTask = tasks.getByName("mutkt") as MutKtTask

    @Test
    fun `names the test task's Java runtime by vendor and full version`() {
        val runtime = project("java").task().testJavaRuntime.get()

        assertTrue(System.getProperty("java.runtime.version") in runtime, runtime)
    }

    @Test
    fun `reads the test task's Java language version`() {
        assertEquals(Runtime.version().feature(), project("java").task().testJavaVersion.get())
    }

    // MutKt's own classes, which the child JVMs load, are Java 17 bytecode.
    @Test
    fun `fails before running when the test task runs on a Java older than 17`() {
        val project = project("java")
        val launcher =
            mockk<JavaLauncher> {
                every { metadata.languageVersion } returns JavaLanguageVersion.of(11)
                every { metadata.vendor } returns "Homebrew"
                every { metadata.javaRuntimeVersion } returns "11.0.33"
                every { executablePath.asFile } returns File("/jdk-11/bin/java")
            }
        project.tasks.named("test", GradleTest::class.java).configure {
            it.javaLauncher.set(launcher)
        }
        val task = project.task()

        val failure = assertThrows<GradleException> { task.runAnalysis() }

        assertEquals(11, task.testJavaVersion.get())
        assertEquals(
            "MutKt runs the tests on the test task's Java launcher, which is Java 11 (Homebrew 11.0.33), but needs " +
                "Java 17 or newer: set the test task's javaLauncher to a Java 17 or newer toolchain",
            failure.message,
        )
    }

    @Test
    fun `captures the test task's jvm arguments without coverage agents, working directory and launcher`() {
        val project = project("java")
        val dir =
            project.layout.projectDirectory
                .dir("work")
                .asFile
        project.tasks.named("test", GradleTest::class.java).configure {
            it.jvmArgs("-Xmx64m")
            it.systemProperty("mutkt.sample", "yes")
            it.jvmArgs(
                "-javaagent:/tmp/expandedArchives/org.jacoco.agent-0.8.12.jar_1a2b/jacocoagent.jar=destfile=out",
                "-javaagent:/cache/kover-jvm-agent-0.9.1.jar=file:/build/tmp/kover-agent.args",
                "-javaagent:/cache/intellij-coverage-agent-1.0.765.jar=/build/tmp/agent.args",
                "-javaagent:/cache/byte-buddy-agent-1.18.2.jar",
                "-javaagent:/opt/a=b/jacocoagent.jar=destfile=out",
                "-javaagent:/home/kover=1/byte-buddy-agent-1.18.2.jar",
            )
            it.workingDir(dir)
        }
        val task = project.task()

        assertTrue("-Xmx64m" in task.testJvmArgs.get())
        assertTrue("-Dmutkt.sample=yes" in task.testJvmArgs.get())
        assertEquals(
            listOf(
                "-javaagent:/cache/byte-buddy-agent-1.18.2.jar",
                "-javaagent:/home/kover=1/byte-buddy-agent-1.18.2.jar",
            ),
            task.testJvmArgs.get().filter { it.startsWith("-javaagent") },
            "only coverage agents are dropped",
        )
        assertEquals(dir.absolutePath, task.testWorkingDir.get())
        assertTrue(File(task.testJavaExecutable.get()).isFile)
    }

    @Test
    fun `drops the test task's system class loader, which the child JVMs replace with their own`() {
        val project = project("java")
        project.tasks.named("test", GradleTest::class.java).configure {
            it.jvmArgs("-Xmx64m", "-Djava.system.class.loader=com.intellij.util.lang.PathClassLoader")
        }

        val args = project.task().testJvmArgs.get()

        assertTrue("-Xmx64m" in args)
        assertTrue(args.none { it.startsWith("-Djava.system.class.loader") }, "$args")
    }

    @Test
    fun `drops the IntelliJ Platform's coroutines agent only`() {
        val project = project("java")
        val agents =
            listOf(
                "-javaagent:/cache/lib/coroutines-javaagent.jar",
                "-javaagent:C:\\cache\\coroutines-javaagent.jar=opt",
                "-javaagent:/cache/mockito-core-5.jar",
                "-javaagent:/cache/my-coroutines-javaagent.jar",
            )
        project.tasks.named("test", GradleTest::class.java).configure { it.jvmArgs(agents) }

        val kept =
            project
                .task()
                .testJvmArgs
                .get()
                .filter { it.startsWith("-javaagent") }

        assertEquals(
            listOf("-javaagent:/cache/mockito-core-5.jar", "-javaagent:/cache/my-coroutines-javaagent.jar"),
            kept,
        )
    }

    @Test
    fun `lists what it leaves out of the test task's JVM arguments for --info`() {
        val project = project("java")
        project.tasks.named("test", GradleTest::class.java).configure {
            it.jvmArgs(
                "-Xmx64m",
                "-Djava.system.class.loader=a.Loader",
                "-javaagent:/cache/coroutines-javaagent.jar",
                "-javaagent:/cache/jacocoagent.jar=destfile=out",
                "-javaagent:/cache/mockito-core-5.jar",
            )
        }

        assertEquals(
            listOf(
                "MutKt leaves out the test task's JVM argument -Djava.system.class.loader=a.Loader",
                "MutKt leaves out the test task's JVM argument -javaagent:/cache/coroutines-javaagent.jar",
                "MutKt leaves out the test task's JVM argument -javaagent:/cache/jacocoagent.jar=destfile=out",
            ),
            project.task().leftOutLines(),
        )
    }

    @Test
    fun `reads the JVM settings of the Test task that testTask names`() {
        val project = project("java")
        project.tasks.register("dbTest", GradleTest::class.java) { dbTest ->
            dbTest.systemProperty("db", "h2")
            dbTest.workingDir = project.file("db")
        }
        project.mutkt().testTask.set("dbTest")
        val task = project.task()

        assertTrue("-Ddb=h2" in task.testJvmArgs.get(), task.testJvmArgs.get().toString())
        assertEquals(project.file("db").absolutePath, task.testWorkingDir.get())
    }

    @Test
    fun `a testTask that is missing or not a Test task fails with the project's Test tasks`() {
        val project = project("java")
        project.tasks.register("dbTest", GradleTest::class.java)
        project.tasks.register("lint")
        val problems =
            mapOf(
                "nope" to "MutKt cannot find testTask 'nope' in project ':'",
                "lint" to "MutKt testTask 'lint' in project ':' is not a Test task",
            )

        problems.forEach { (name, problem) ->
            project.mutkt().testTask.set(name)
            val failure = assertThrows<Exception> { project.task().testJvmArgs.get() }
            val messages = generateSequence<Throwable>(failure) { it.cause }.map { it.message }.toList()
            assertTrue("$problem; its Test tasks: dbTest, test" in messages, messages.toString())
        }
    }
}
