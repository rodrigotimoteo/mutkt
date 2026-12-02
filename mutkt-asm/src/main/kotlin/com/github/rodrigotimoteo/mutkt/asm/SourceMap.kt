package com.github.rodrigotimoteo.mutkt.asm

import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.LineNumberNode

/** Where a site is in the project's sources; [file] and [line] are null when unknown. */
internal data class SourcePosition(
    val file: String?,
    val line: Int?,
)

private class MappedFile(
    val name: String,
    val isProject: Boolean,
)

// JSR-045 line info `in#file,count:out,increment`: input line in + i is output lines out + i * increment up to the
// next increment; count and increment default to 1, an omitted file to the previous line's (initially 0).
private class LineRange(
    val input: Int,
    val file: Int,
    val count: Int,
    val output: Int,
    val increment: Int,
) {
    fun inputOf(line: Int): Int? =
        (line - output).takeIf { it in 0 until count * increment }?.let {
            input +
                it / increment
        }
}

private val RANGE =
    Regex("""(?<input>\d+)(?:#(?<file>\d+))?(?:,(?<count>\d+))?:(?<output>\d+)(?:,(?<increment>\d+))?""")

/**
 * The Kotlin stratum of a class's SMAP (JSR-045 `SourceDebugExtension`). kotlinc numbers code it inlines from
 * another file after the class's own lines and maps each range back. A class regenerated for an inline function
 * (`Caller$f$$inlined$map$1`) has the library's `SourceFile`; only lines from the caller's outermost class are
 * project code, anything inlined from elsewhere is a copy. A file is the project's when its class is the caller's
 * outermost class or one of the analysed classes ([isProjectClass], an internal name), so the body of an inline
 * function the project declares in another file is located at its own file and line. An SMAP line that cannot be
 * read fails, naming the class.
 */
internal class SourceMap(
    cls: ClassNode,
    isProjectClass: (String) -> Boolean = { false },
) {
    private val sourceFile = cls.sourceFile
    private val stratum = cls.sourceDebug?.let(::kotlinStratum).orEmpty()
    private val files = filesOf(stratum.section("*F"), cls, isProjectClass)
    private val ranges = rangesOf(stratum.section("*L"), cls.name)

    // The first file is the class's own; a regenerated class's own file is the library's.
    private val own =
        if (files.isEmpty()) {
            sourceFile
        } else {
            files.values
                .first()
                .takeIf { it.isProject }
                ?.name
        }

    private fun hit(line: Int?): Pair<LineRange, MappedFile>? =
        line?.let { n ->
            ranges.firstNotNullOfOrNull { r ->
                files[r.file]?.takeIf { r.inputOf(n) != null }?.let {
                    r to
                        it
                }
            }
        }

    /** The project position of output [line]; null when the line was inlined from a library or another class. */
    fun position(line: Int?): SourcePosition? {
        val hit = hit(line)
        return when {
            files.isEmpty() -> SourcePosition(sourceFile, line)
            hit == null -> SourcePosition(own, null)
            hit.second.isProject -> SourcePosition(hit.second.name, hit.first.inputOf(checkNotNull(line)))
            else -> null
        }
    }

    /**
     * True when output [line] belongs to the body of an inline function of the project copied into this class: a
     * project file's line past the first range, which kotlinc keeps for the class's own lines.
     */
    fun isProjectCopy(line: Int?): Boolean =
        hit(line)?.let { (range, file) -> file.isProject && range !== ranges.first() } == true
}

private fun unreadable(
    className: String,
    line: String,
) = "Unreadable SMAP line '$line' in class $className"

// "+ id name" is followed by its path (the internal name of the class the code is from); "id name" has none and
// counts as the class's own file when it has the class's SourceFile name.
private fun filesOf(
    lines: List<String>,
    cls: ClassNode,
    isProjectClass: (String) -> Boolean,
): Map<Int, MappedFile> {
    val outermost = cls.name.substringBefore('$')
    val files = linkedMapOf<Int, MappedFile>()
    var i = 0
    while (i < lines.size) {
        val withPath = lines[i].startsWith("+ ")
        val entry = lines[i].removePrefix("+ ").split(' ', limit = 2)
        val id = entry.first().toIntOrNull()
        val path = if (withPath) lines.getOrNull(i + 1) else null
        require(id != null && entry.size == 2 && (path != null || !withPath)) { unreadable(cls.name, lines[i]) }
        val isProject =
            path?.let {
                it.substringBefore('$') == outermost ||
                    isProjectClass(it) ||
                    isProjectClass(it.substringBefore('$'))
            }
                ?: (entry[1] == cls.sourceFile)
        files[id] = MappedFile(entry[1], isProject)
        i += if (withPath) 2 else 1
    }
    return files
}

private fun rangesOf(
    lines: List<String>,
    className: String,
): List<LineRange> {
    var file = 0
    return lines.map { line ->
        val groups = requireNotNull(RANGE.matchEntire(line)) { unreadable(className, line) }.groups
        val number = { name: String -> groups[name]?.value?.toInt() }
        file = number("file") ?: file
        LineRange(
            checkNotNull(number("input")),
            file,
            number("count") ?: 1,
            checkNotNull(number("output")),
            number("increment") ?: 1,
        )
    }
}

// The lines between "*S Kotlin" and the next stratum or the end; KotlinDebug (call sites) is not needed.
private fun kotlinStratum(smap: String): List<String>? {
    val lines = smap.lines().map(String::trim).filter(String::isNotEmpty)
    val start = lines.indexOf("*S Kotlin").takeIf { it >= 0 } ?: return null
    return lines.drop(start + 1).takeWhile { it != "*E" && !it.startsWith("*S ") }
}

private fun List<String>.section(name: String): List<String> =
    dropWhile {
        it != name
    }.drop(1).takeWhile { !it.startsWith("*") }

internal fun lineOf(instruction: AbstractInsnNode): Int? =
    generateSequence(instruction) { it.previous }.filterIsInstance<LineNumberNode>().firstOrNull()?.line
