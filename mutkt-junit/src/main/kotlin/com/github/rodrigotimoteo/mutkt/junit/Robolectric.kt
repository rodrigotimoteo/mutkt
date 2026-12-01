package com.github.rodrigotimoteo.mutkt.junit

import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipFile
import kotlin.streams.toList

private const val MAX_PROCESSORS = 2
private const val ROBOLECTRIC_MARKER = "org/robolectric/internal/SandboxManager.class"
private const val PROPERTIES_FILE = "robolectric.properties"
private const val PROPERTY_PREFIX = "-Drobolectric."

/**
 * True when [entry] holds Robolectric. Then no child is reused: a fresh class loader per run does not reset everything
 * Robolectric sets up, since it installs Conscrypt as a JVM-wide security provider, and on a reused child every later
 * run that needs a SecureRandom (a temp file, TLS) then fails. Only jars and directories can hold classes.
 */
internal fun hasRobolectric(entry: Path): Boolean =
    when {
        Files.isDirectory(entry) -> Files.isRegularFile(entry.resolve(ROBOLECTRIC_MARKER))
        Files.isRegularFile(entry) && entry.toString().endsWith(".jar") ->
            ZipFile(entry.toFile()).use { it.getEntry(ROBOLECTRIC_MARKER) != null }
        else -> false
    }

// A Robolectric child keeps several cores busy (its JIT, GC and executors are sized by the core count), so a full pool
// of children that each see every core overloads the machine; two cores each ran the same runs faster. They go before
// the build's JVM arguments, so a build that sets the flag itself wins.
internal fun robolectricJvmArgs(processors: Int = Runtime.getRuntime().availableProcessors()): List<String> =
    listOf("-XX:ActiveProcessorCount=${minOf(MAX_PROCESSORS, processors)}")

/**
 * The Robolectric settings a child ends up with, for the launch log: its `robolectric.*` system properties (the last
 * one of a name wins, as in the JVM) and, per package, the first `robolectric.properties` on [loaderClasspath], since
 * Robolectric reads each package's file as a resource. Values are shown: they are not secrets, and they are the point.
 */
internal fun describeRobolectric(
    jvmArgs: List<String>,
    loaderClasspath: List<Path>,
): String =
    buildString {
        val properties = jvmArgs.filter { it.startsWith(PROPERTY_PREFIX) }.associate(::property).toSortedMap()
        properties.forEach { (key, value) -> append("\n  Robolectric system property: $key=$value") }
        if (properties.isEmpty()) append("\n  Robolectric system property: none")
        val seen = mutableSetOf<String>()
        val files = loaderClasspath.flatMap(::propertiesFiles).filter { seen.add(it.name) }
        files.forEach { file ->
            append("\n  Robolectric properties file: ${file.location}")
            file.content
                .trimEnd()
                .lines()
                .forEach { append("\n    $it") }
        }
        if (files.isEmpty()) append("\n  Robolectric properties file: none on the test classpath")
    }

private fun property(arg: String): Pair<String, String> {
    val setting = arg.removePrefix("-D")
    return setting.substringBefore('=') to setting.substringAfter('=', "")
}

private class PropertiesFile(
    val name: String,
    val location: String,
    val content: String,
)

// A package's file after its parents', as Robolectric merges them from the root package down. Decoded leniently:
// a properties file may be Latin-1.
private fun propertiesFiles(entry: Path): List<PropertiesFile> =
    when {
        Files.isDirectory(entry) -> directoryPropertiesFiles(entry)
        Files.isRegularFile(entry) && entry.toString().endsWith(".jar") -> jarPropertiesFiles(entry)
        else -> emptyList()
    }.sortedWith(compareBy({ file -> file.name.count { it == '/' } }, { it.name }))

private fun directoryPropertiesFiles(dir: Path): List<PropertiesFile> =
    Files
        .walk(dir)
        .use { paths ->
            paths.filter { it.fileName?.toString() == PROPERTIES_FILE && Files.isRegularFile(it) }.toList()
        }.map {
            PropertiesFile(
                dir.relativize(it).joinToString("/"),
                it.toString(),
                Files.readAllBytes(it).decodeToString(),
            )
        }

private fun jarPropertiesFiles(jar: Path): List<PropertiesFile> =
    ZipFile(jar.toFile()).use { zip ->
        zip
            .entries()
            .asSequence()
            .filter { !it.isDirectory && (it.name == PROPERTIES_FILE || it.name.endsWith("/$PROPERTIES_FILE")) }
            .map {
                PropertiesFile(
                    it.name,
                    "$jar!/${it.name}",
                    zip
                        .getInputStream(it)
                        .use { s ->
                            s.readBytes()
                        }.decodeToString(),
                )
            }.toList()
    }
