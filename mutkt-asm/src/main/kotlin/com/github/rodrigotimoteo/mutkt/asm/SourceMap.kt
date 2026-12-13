package com.github.rodrigotimoteo.mutkt.asm

import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.LineNumberNode

/** Where a site is in the project's sources; [file] and [line] are null when unknown. */
internal data class SourcePosition(
    val file: String?,
    val line: Int?,
)

/** A line of a project inline function: the [owner] class (internal name) declaring it, its [file] and [line]. */
internal data class InlineLine(
    val owner: String,
    val file: String,
    val line: Int,
)

private class MappedFile(
    val name: String,
    val path: String?,
    val isProject: Boolean,
    val isOwn: Boolean,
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
    fun covers(line: Int): Boolean = line - output in 0 until count * increment

    // kotlinc writes -1 for a call it gave no line number, as in a @JvmOverloads overload of an inline function.
    fun inputOf(line: Int): Int? = if (covers(line)) (input + (line - output) / increment).takeIf { it > 0 } else null
}

private val RANGE =
    Regex("""(?<input>-1|\d+)(?:#(?<file>\d+))?(?:,(?<count>\d+))?:(?<output>\d+)(?:,(?<increment>\d+))?""")

/**
 * The Kotlin stratum of a class's SMAP (JSR-045 `SourceDebugExtension`). kotlinc numbers code it inlines from
 * another file after the class's own lines and maps each range back. A class regenerated for an inline function
 * (`Caller$f$$inlined$map$1`) has the library's `SourceFile`; only lines from the caller's outermost class are
 * project code, anything inlined from elsewhere is a copy. A file is the project's when its class is the caller's
 * outermost class or one of the analysed classes ([isProjectClass], an internal name). The body of an inline
 * function declared in the caller's own file is located at its own line. One declared in another file of the project
 * is located at the call, in the caller's file and at the call's line (the `KotlinDebug` stratum; none when it
 * cannot be read), since a report finds a mutant's file from its class's package and the file name alone. An SMAP
 * line that cannot be read fails, naming the class.
 */
internal class SourceMap(
    cls: ClassNode,
    isProjectClass: (String) -> Boolean = { false },
) {
    private val sourceFile = cls.sourceFile
    private val stratum = cls.sourceDebug?.let { stratumOf(it, "Kotlin") }.orEmpty()
    private val files = filesOf(stratum.section("*F"), cls, isProjectClass)
    private val ranges = rangesOf(stratum.section("*L"), cls.name)
    private val callStratum = cls.sourceDebug?.let { stratumOf(it, "KotlinDebug") }.orEmpty()
    private val callFiles = filesOf(callStratum.section("*F"), cls, isProjectClass)
    private val calls = rangesOf(callStratum.section("*L"), cls.name)

    // The first file is the class's own; a regenerated class's own file is the library's.
    private val own =
        if (files.isEmpty()) {
            sourceFile
        } else {
            files.values
                .first()
                .takeIf { it.isOwn }
                ?.name
        }

    private fun hit(line: Int?): Pair<LineRange, MappedFile>? =
        line?.let { n ->
            ranges.firstNotNullOfOrNull { r ->
                files[r.file]?.takeIf { r.covers(n) }?.let {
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
            hit.second.isOwn -> SourcePosition(hit.second.name, hit.first.inputOf(checkNotNull(line)))
            hit.second.isProject && own != null -> SourcePosition(own, callOf(checkNotNull(line)))
            else -> null
        }
    }

    // The line of the call that brought output [line] in, when it is in the class's own file.
    private fun callOf(line: Int): Int? =
        calls.firstNotNullOfOrNull { r -> r.inputOf(line)?.takeIf { callFiles[r.file]?.isOwn == true } }

    /**
     * True when output [line] belongs to the body of an inline function of the project copied into this class: a
     * project file's line past the first range, which kotlinc keeps for the class's own lines.
     */
    fun isProjectCopy(line: Int?): Boolean =
        hit(line)?.let { (range, file) -> file.isProject && range !== ranges.first() } == true

    /** Where the inline function that output [line] was copied from declares it; null unless [isProjectCopy]. */
    fun inlineLine(line: Int?): InlineLine? = line?.takeIf(::isProjectCopy)?.let(::declaredAt)

    private fun declaredAt(line: Int): InlineLine? {
        val (range, file) = checkNotNull(hit(line))
        val input = range.inputOf(line)
        return if (input == null || file.path == null) null else InlineLine(file.path, file.name, input)
    }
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
        val isOwn = path?.substringBefore('$')?.equals(outermost) ?: (entry[1] == cls.sourceFile)
        val isProject = isOwn || path?.let { isProjectClass(it) || isProjectClass(it.substringBefore('$')) } == true
        files[id] = MappedFile(entry[1], path, isProject, isOwn)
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

// The lines between "*S [name]" and the next stratum or the end: Kotlin maps inlined lines to their source, KotlinDebug
// maps them to the call that inlined them.
private fun stratumOf(
    smap: String,
    name: String,
): List<String>? {
    val lines = smap.lines().map(String::trim).filter(String::isNotEmpty)
    val start = lines.indexOf("*S $name").takeIf { it >= 0 } ?: return null
    return lines.drop(start + 1).takeWhile { it != "*E" && !it.startsWith("*S ") }
}

private fun List<String>.section(name: String): List<String> =
    dropWhile {
        it != name
    }.drop(1).takeWhile { !it.startsWith("*") }

internal fun lineOf(instruction: AbstractInsnNode): Int? =
    generateSequence(instruction) { it.previous }.filterIsInstance<LineNumberNode>().firstOrNull()?.line
