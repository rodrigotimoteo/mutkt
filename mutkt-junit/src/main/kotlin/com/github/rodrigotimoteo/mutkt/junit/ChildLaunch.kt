package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.junit.fork.loaderClasspath
import com.github.rodrigotimoteo.mutkt.junit.fork.startupLines
import java.io.File
import java.nio.file.Files
import java.nio.file.Path

private const val FORK_MAIN = "com.github.rodrigotimoteo.mutkt.junit.fork.ForkMain"

// After the JVM arguments: MutKt's system loader (see ChildSystemLoader), classpath, main class and startup file.
internal fun mainArgs(
    classpath: List<Path>,
    startupFile: Path,
): List<String> =
    listOf(
        "-D$SYSTEM_LOADER=${ChildSystemLoader::class.java.name}",
        "-cp",
        classpath.joinToString(File.pathSeparator),
        FORK_MAIN,
        startupFile.toString(),
    )

// Frames travel on stdout, so the JVM logs to stderr: its warnings, and every -Xlog of the build's that names stdout or
// no output. CDS warnings (JDK 21 warns that a custom system loader disables part of the archive) are only noise.
// -verbose:gc and -XX:+Print* flags still print to stdout.
internal fun logToStderr(jvmArgs: List<String>): List<String> =
    listOf("-Xlog:disable", "-Xlog:all=warning,cds=off:stderr") + jvmArgs.map(::logArgToStderr)

private val stdoutOutputs = setOf("", "stdout", "#0")
private val logOptions = setOf("disable", "help", "async")

private fun logArgToStderr(arg: String): String {
    val parts = arg.removePrefix("-Xlog:").split(':', limit = 3)
    return when {
        arg == "-Xlog" -> "-Xlog:all:stderr"
        !arg.startsWith("-Xlog:") || parts[0] in logOptions -> arg
        parts.size == 1 -> "$arg:stderr"
        parts[1] in stdoutOutputs -> (listOf("-Xlog:" + parts[0], "stderr") + parts.drop(2)).joinToString(":")
        else -> arg
    }
}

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
