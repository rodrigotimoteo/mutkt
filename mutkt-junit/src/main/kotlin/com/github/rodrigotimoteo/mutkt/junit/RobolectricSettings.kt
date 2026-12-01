package com.github.rodrigotimoteo.mutkt.junit

import java.io.IOException
import java.io.UncheckedIOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipFile
import kotlin.streams.toList

private const val PROPERTIES_FILE = "robolectric.properties"
private const val PROPERTY_PREFIX = "-Drobolectric."

// Robolectric reads its repository credentials (robolectric.dependency.repo.username, .password) from these settings.
private val SENSITIVE = listOf("password", "user", "token", "secret", "key", "credential")

/**
 * The Robolectric settings a child ends up with, for the launch log: its `robolectric.*` system properties (the last
 * one of a name wins, as in the JVM) and, per package, the first `robolectric.properties` on [loaderClasspath], since
 * Robolectric reads each package's file as a resource. Values are shown, except those whose name looks like a
 * credential; an entry that cannot be read is named, never thrown, since this is only a diagnostic.
 */
internal fun describeRobolectric(
    jvmArgs: List<String>,
    loaderClasspath: List<Path>,
): String =
    buildString {
        val properties = jvmArgs.filter { it.startsWith(PROPERTY_PREFIX) }.associate(::property).toSortedMap()
        properties.forEach { (key, value) -> append("\n  Robolectric system property: ${masked(key, value)}") }
        if (properties.isEmpty()) append("\n  Robolectric system property: none")
        val scans = loaderClasspath.flatMap(::scan)
        val files = firstPerPackage(scans.filterIsInstance<PropertiesFile>())
        files.forEach { file ->
            append("\n  Robolectric properties file: ${file.location}")
            maskedContent(file.content).forEach { append("\n    $it") }
        }
        if (files.isEmpty()) append("\n  Robolectric properties file: none on the test classpath")
        scans.filterIsInstance<Unreadable>().forEach {
            append("\n  Robolectric properties file: ${it.entry}: unreadable (${it.cause})")
        }
    }

private fun property(arg: String): Pair<String, String> {
    val setting = arg.removePrefix("-D")
    return setting.substringBefore('=') to setting.substringAfter('=', "")
}

private fun sensitive(key: String) = SENSITIVE.any { it in key.lowercase() }

private fun masked(
    key: String,
    value: String,
) = if (sensitive(key)) "$key=…" else "$key=$value"

// A properties line is a key, then '=', ':' or whitespace, then the value; a trailing backslash continues the value.
private fun maskedContent(content: String): List<String> {
    var continuesMasked = false
    return content.trimEnd().lines().map { line ->
        val trimmed = line.trimStart()
        val end = trimmed.indexOfFirst { it == '=' || it == ':' || it.isWhitespace() }
        val comment = trimmed.startsWith("#") || trimmed.startsWith("!")
        val masked =
            when {
                continuesMasked -> "…"
                comment || end < 0 || !sensitive(trimmed.substring(0, end)) -> line
                else -> "${trimmed.substring(0, end)}=…"
            }
        continuesMasked = (continuesMasked || masked != line) && !comment && line.endsWith("\\")
        masked
    }
}

private sealed interface Scan

private class PropertiesFile(
    val name: String,
    val location: String,
    val content: String,
) : Scan

private class Unreadable(
    val entry: Path,
    val cause: String,
) : Scan

// The first file of each package in classpath order, then the root package's first, as Robolectric merges them from
// the root package down.
private fun firstPerPackage(files: List<PropertiesFile>): List<PropertiesFile> =
    files.distinctBy { it.name }.sortedBy { file -> file.name.count { it == '/' } }

// Decoded leniently: a properties file may be Latin-1.
private fun scan(entry: Path): List<Scan> =
    try {
        when {
            Files.isDirectory(entry) -> directoryPropertiesFiles(entry)
            Files.isRegularFile(entry) && entry.toString().endsWith(".jar") -> jarPropertiesFiles(entry)
            else -> emptyList()
        }.sortedBy { it.name }
    } catch (e: IOException) {
        listOf(Unreadable(entry, e.toString()))
    } catch (e: UncheckedIOException) {
        listOf(Unreadable(entry, e.cause.toString()))
    }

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
