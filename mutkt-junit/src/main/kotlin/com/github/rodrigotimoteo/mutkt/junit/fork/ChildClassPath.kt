package com.github.rodrigotimoteo.mutkt.junit.fork

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import java.io.File
import java.nio.file.Path

private const val CLASS_PATH = "java.class.path"

/**
 * A forked child's `java.class.path` (ADR 0014): the tests' loader classpath [entries], as under the test task, so a
 * test that starts a JVM from it finds the project's classes. During a mutant run the mutated class leads it from
 * [mutantDir], so that JVM runs the mutant too. The system class loader keeps MutKt's jars: the JVM reads the
 * property only at start-up.
 */
internal class ChildClassPath(
    private val entries: List<Path>,
    private val mutantDir: Path,
) {
    init {
        expose(null)
    }

    /** Puts [mutant] first on the property, or none when null. */
    fun expose(mutant: ClassFile?) {
        mutantDir.toFile().deleteRecursively()
        val mutated = mutant?.let { listOf(writeClassFiles(mutantDir, listOf(it))) }.orEmpty()
        System.setProperty(CLASS_PATH, (mutated + entries).joinToString(File.pathSeparator))
    }
}
