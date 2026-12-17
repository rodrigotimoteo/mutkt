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

// CDS warnings (JDK 21 warns that a custom system loader disables part of the archive) are only noise.
// Soft references are cleared at the first collection after their last use, so a cache that only holds an earlier run's
// loader softly (kotlin-reflect's KClass cache) does not make the child look dirty (EarlierLoaders). This goes before
// the build's arguments, where the last of two settings wins: a build that sets its own policy keeps it.
internal fun jvmLogArgs(jvmArgs: List<String>): List<String> =
    listOf("-Xlog:disable", "-Xlog:all=warning,cds=off:stderr", "-XX:SoftRefLRUPolicyMSPerMB=0") + jvmArgs

// Either flag ends the JVM at the first OutOfMemoryError, before the child can report it: a mutant's run would read as
// a kill. They go after the build's arguments, so they win, over JAVA_TOOL_OPTIONS too.
internal val REPORT_OUT_OF_MEMORY: List<String> =
    listOf("-XX:-ExitOnOutOfMemoryError", "-XX:-CrashOnOutOfMemoryError")

// A file, not arguments: the classpath can exceed the OS command-line limit, and the token stays out of the process
// list (the temporary directory is readable by its owner only).
internal fun writeStartupFile(
    dir: ForkDir,
    settings: ForkSettings,
    projectClasspath: List<Path>,
    token: String,
): Path {
    val lines = startupLines(settings, projectClasspath, token)
    deleteAbandonedForkDirs(dir.path)
    return Files.write(dir.path.resolve("startup.properties"), lines)
}

/**
 * A child JVM's launch, one setting per line, to compare with the test task's when the two disagree. Environment and
 * system property values are left out: they may hold secrets, and the names tell what was set. With [robolectric] it
 * ends with the Robolectric settings (see [describeRobolectric]).
 */
internal fun describeLaunch(
    settings: ForkSettings,
    jvmArgs: List<String>,
    launcherClasspath: List<Path>,
    projectClasspath: List<Path>,
    robolectric: Boolean,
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
        val searched = loaderClasspath(settings.projectClassDir, settings.testClassDir, projectClasspath)
        searched.forEach {
            val label =
                when (it) {
                    settings.projectClassDir -> " (main classes)"
                    settings.testClassDir -> " (test classes)"
                    else -> ""
                }
            append("\n  test classpath: $it$label")
        }
        if (robolectric) append(describeRobolectric(jvmArgs, searched))
    }

private fun withoutValue(arg: String) = if (arg.startsWith("-D") && '=' in arg) arg.substringBefore('=') + "=…" else arg
