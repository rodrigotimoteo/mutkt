package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.junit.fork.loaderClasspath
import com.github.rodrigotimoteo.mutkt.junit.fork.startupLines
import java.nio.file.Files
import java.nio.file.Path

// A file, not arguments: the classpath can exceed the OS command-line limit.
internal fun writeStartupFile(
    settings: ForkSettings,
    projectClasspath: List<Path>,
): Path {
    val lines = startupLines(settings, projectClasspath)
    return Files.write(Files.createTempDirectory("mutkt-fork").resolve("startup.properties"), lines)
}

/**
 * A child JVM's launch, one setting per line, to compare with the test task's when the two disagree. Environment and
 * system property values are left out: they may hold secrets, and the names tell what was set.
 */
internal fun describeLaunch(
    settings: ForkSettings,
    jvmArgs: List<String>,
    launcherClasspath: List<Path>,
    projectClasspath: List<Path>,
): String =
    buildString {
        append("MutKt test JVM: ${settings.javaExecutable}")
        append("\n  working directory: ${settings.workingDir ?: "the Gradle daemon's"}")
        val added =
            settings.environment.keys
                .sorted()
                .joinToString()
                .ifEmpty { "nothing" }
        append("\n  environment: the Gradle daemon's, plus $added")
        jvmArgs.forEach { append("\n  JVM argument: ${withoutValue(it)}") }
        launcherClasspath.forEach { append("\n  launcher classpath: $it") }
        // The order the tests' class loader searches for classes and resources.
        loaderClasspath(settings.projectClassDir, settings.testClassDir, projectClasspath).forEach {
            val label =
                when (it) {
                    settings.projectClassDir -> " (main classes)"
                    settings.testClassDir -> " (test classes)"
                    else -> ""
                }
            append("\n  test classpath: $it$label")
        }
    }

private fun withoutValue(arg: String) = if (arg.startsWith("-D") && '=' in arg) arg.substringBefore('=') + "=…" else arg
