package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.api.GradleException
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

// A support class would silently replace the main class of the same name in the child JVMs: a broken build.
internal fun checkNoSharedClasses(
    main: Set<File>,
    support: Set<File>,
) {
    val shared = classNames(main).intersect(classNames(support))
    if (shared.isNotEmpty()) {
        throw GradleException(
            "Classes defined both in main and in another source set on the test classpath: " +
                shared.sorted().joinToString(),
        )
    }
}

private fun classNames(roots: Set<File>): Set<String> =
    roots.filter(File::exists).flatMapTo(mutableSetOf(), ::classPaths)

// Class file paths under a class directory or in a jar. A missing root is an empty output directory.
private fun classPaths(root: File): List<String> =
    when {
        root.isDirectory ->
            root
                .walk()
                .filter { it.isFile && it.extension == "class" }
                .map { it.relativeTo(root).invariantSeparatorsPath }
                .toList()
        root.extension == "jar" -> ZipFile(root).use { zip -> stagedEntries(zip).map(ZipEntry::getName).toList() }
        else -> throw GradleException("MutKt reads classes from directories and jars only, not $root")
    }.filter { it.endsWith(".class") }

// Multi-release copies would reach the fork under names like META-INF.versions.11.demo.Calc; the base copy is enough.
private fun stagedEntries(zip: ZipFile) =
    zip.entries().asSequence().filterNot { it.isDirectory || it.name.startsWith("META-INF/versions/") }

/** A merged class directory; [origins] maps each class's binary name to the root it was copied from. */
internal data class Staged(
    val dir: Path,
    val origins: Map<String, Path>,
)

// Several class directories (Kotlin and Java output) and, on Android, jars become one, because the fork reads a
// single root per side. A class in two roots with different bytes would silently replace the other one, so that fails
// the run; a byte-identical copy (an instrumented output beside the compiled one) is the same class.
internal fun stage(
    entries: Set<File>,
    into: File,
): Staged {
    val roots = entries.filter(File::exists)
    val origins = mutableMapOf<String, File>()
    roots.forEach { root ->
        classPaths(root).forEach { path ->
            val first = origins.putIfAbsent(path, root)
            if (first != null && !classBytes(first, path).contentEquals(classBytes(root, path))) {
                throw GradleException("Class $path is in both $first and $root")
            }
        }
    }
    into.deleteRecursively()
    into.mkdirs()
    roots.forEach { if (it.isDirectory) it.copyRecursively(into, overwrite = true) else unpack(it, into) }
    return Staged(
        into.toPath(),
        origins.entries.associate { (path, root) -> path.removeSuffix(".class").replace('/', '.') to root.toPath() },
    )
}

private fun classBytes(
    root: File,
    path: String,
): ByteArray =
    if (root.isDirectory) {
        File(root, path).readBytes()
    } else {
        ZipFile(root).use {
            it.getInputStream(it.getEntry(path)).readBytes()
        }
    }

private fun unpack(
    jar: File,
    into: File,
) = ZipFile(jar).use { zip ->
    val root = into.toPath().normalize()
    stagedEntries(zip).forEach { entry ->
        val target = root.resolve(entry.name).normalize()
        if (!target.startsWith(root)) throw GradleException("Unsafe jar entry ${entry.name} in $jar")
        target.toFile().parentFile.mkdirs()
        zip.getInputStream(entry).use { input -> Files.copy(input, target, StandardCopyOption.REPLACE_EXISTING) }
    }
}

internal fun MutKtTask.stageClasses(): Triple<Staged, Staged, Staged> {
    val production = stage(classesDirs.files, File(temporaryDir, "classes"))
    val tests = stage(testClassesDirs.files, File(temporaryDir, "test-classes"))
    return Triple(production, tests, projectClasses(production))
}

// Support classes from the base loader would call the original classes (or none: the main jar may be missing),
// so the child JVMs load them next to the main classes; only the main classes are mutated.
private fun MutKtTask.projectClasses(production: Staged): Staged {
    val support = projectSupportClassesDirs.files
    if (support.isEmpty()) return production
    checkNoSharedClasses(classesDirs.files, support)
    return stage(classesDirs.files + support, File(temporaryDir, "project-classes"))
}
