package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.domain.SinceMode
import com.github.rodrigotimoteo.mutkt.report.FileSourceLookup
import org.gradle.api.GradleException
import org.objectweb.asm.ClassReader
import org.objectweb.asm.tree.ClassNode
import java.nio.file.Path

internal fun MutKtTask.sinceSelection(): SinceMode =
    when (val mode = sinceMode.getOrElse("changes")) {
        "changes" -> SinceMode.CHANGES
        "tests" -> SinceMode.TESTS
        "both" -> SinceMode.BOTH
        else -> throw GradleException("sinceMode must be 'changes', 'tests' or 'both', not '$mode'")
    }

/**
 * The names of the test [classes] compiled from one of the changed [files], found as a survivor's source is: a nested
 * class and the other classes of a file go with it. Helpers are named too, which is harmless: no test names them.
 */
internal fun changedTests(
    classes: List<ClassFile>,
    lookup: FileSourceLookup,
    files: Set<Path>,
): Set<String> =
    classes
        .filter { cls -> sourceFileOf(cls)?.let { lookup.sourcePath(cls.name, it)?.real() } in files }
        .mapTo(HashSet()) { it.name }

private fun sourceFileOf(cls: ClassFile): String? =
    ClassNode().also { ClassReader(cls.bytes).accept(it, ClassReader.SKIP_CODE or ClassReader.SKIP_FRAMES) }.sourceFile
