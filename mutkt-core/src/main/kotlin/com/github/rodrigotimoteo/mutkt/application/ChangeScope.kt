package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.SinceMode

/**
 * Restricts a run to the classes whose project source file changed since the git [ref]; [changed] is told a class name
 * and its compiled `SourceFile`. A class with no project source file (an inline copy, no attribute) is out of scope.
 * With [lines], a mutant must also lie on one of the changed line ranges that function gives for its class and file.
 * With a [mode] other than [SinceMode.CHANGES] the mutants the baseline's coverage ties to the test classes [changedTests]
 * (by site with [lines], else by class) are selected too, and [SinceMode.TESTS] selects nothing else.
 */
public class ChangeScope(
    public val ref: String,
    private val lines: ((className: String, sourceFile: String) -> List<IntRange>)? = null,
    internal val mode: SinceMode = SinceMode.CHANGES,
    internal val changedTests: Set<String> = emptySet(),
    private val changed: (className: String, sourceFile: String) -> Boolean,
) {
    internal val byLines: Boolean get() = lines != null

    // Both without a changed test selects what changes does, in changes' order.
    internal val byTests: Boolean
        get() = mode == SinceMode.TESTS || (mode == SinceMode.BOTH && changedTests.isNotEmpty())

    /** Whether the class [className], compiled from the file named [sourceFile], is in scope. */
    public fun isChanged(
        className: String,
        sourceFile: String,
    ): Boolean = changed(className, sourceFile)

    internal fun select(
        targets: List<ClassFile>,
        sourceFile: (ClassFile) -> String?,
    ): List<ClassFile> = targets.filter { target -> sourceFile(target)?.let { isChanged(target.name, it) } == true }

    // Mutants of classes outside [inScope] are left to the class narrowing; one with no line or file cannot be placed.
    internal fun onChangedLines(
        mutants: List<Mutant>,
        inScope: Set<String>,
    ): Pair<List<Mutant>, List<Mutant>> =
        if (lines == null) {
            mutants to emptyList()
        } else {
            mutants.partition { it.className !in inScope || covers(it, lines) }
        }

    private fun covers(
        mutant: Mutant,
        lines: (String, String) -> List<IntRange>,
    ): Boolean {
        val line = mutant.line
        val file = mutant.sourceFile
        return line != null && file != null && lines(mutant.className, file).any { line in it }
    }
}
