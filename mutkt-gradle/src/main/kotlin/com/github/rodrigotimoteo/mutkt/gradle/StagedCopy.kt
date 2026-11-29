package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.api.GradleException
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipFile

/** A staged copy [dir], the class [roots] it replaces and the class file path of one of its classes ([marker]). */
internal data class StagedCopy(
    val dir: Path,
    val roots: Set<File>,
    val marker: String?,
)

/** The test JVMs' classpath: the test task's, with [projectClasses] and [tests] in place of the classes they copy. */
internal fun MutKtTask.testClasspath(
    production: Staged,
    projectClasses: Staged,
    tests: Staged,
): List<Path> {
    val copies =
        listOf(
            StagedCopy(projectClasses.dir, classesDirs.files + projectSupportClassesDirs.files, production.marker()),
            StagedCopy(tests.dir, testClassesDirs.files, tests.marker()),
        )
    return stagedClasspath(testRuntimeClasspath.files.toList(), copies)
}

// AGP hands the R class over in a jar, and the unit tests' own R.jar holds it too; compiled classes come from
// directories, so one of those names the entry the test task loads the main classes from.
private fun Staged.marker(): String? {
    val classes = origins.entries.sortedBy { it.key }
    val marker = classes.firstOrNull { Files.isDirectory(it.value) } ?: classes.firstOrNull()
    return marker?.key?.let { it.replace('.', '/') + ".class" }
}

/**
 * The test task's [classpath] with each copy in place of the first of its roots, so the test JVMs search classes and
 * resources in the test task's order (Robolectric builds its sandbox from it); the copy's other roots are dropped.
 * A copy with no root on [classpath] (Android's test task reads the main classes from a jar AGP builds for it) stands
 * before the first other entry that holds its marker, which stays since it may hold more. Without either it is left
 * out: the test JVMs search it first.
 */
internal fun stagedClasspath(
    classpath: List<File>,
    copies: List<StagedCopy>,
): List<Path> {
    val byRoot = copies.flatMap { copy -> copy.roots.map { it to copy } }.toMap()

    // A root gives way to its copy, so it never stands for where the other copy's classes are.
    fun holderOf(marker: String) = classpath.firstOrNull { it !in byRoot && it.holds(marker) }
    val byContent =
        copies
            .filter { copy -> classpath.none { it in copy.roots } }
            .mapNotNull { copy -> copy.marker?.let(::holderOf)?.let { it to copy.dir } }
            .groupBy({ it.first }, { it.second })
    val placed = mutableSetOf<Path>()
    return classpath.flatMap { entry ->
        when (val copy = byRoot[entry]) {
            // A Path is Iterable<Path>, so plus(element) would add its name parts.
            null -> byContent[entry].orEmpty() + listOf(entry.toPath())
            else -> listOfNotNull(copy.dir.takeIf(placed::add))
        }
    }
}

private fun File.holds(path: String): Boolean =
    when {
        isDirectory -> resolve(path).isFile
        isFile && extension == "jar" -> jarHolds(path)
        else -> false
    }

private fun File.jarHolds(path: String): Boolean =
    try {
        ZipFile(this).use { it.getEntry(path) != null }
    } catch (e: IOException) {
        throw GradleException("Cannot read the classpath entry $this: ${e.message}", e)
    }
