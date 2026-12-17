package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.application.port.MutantGenerator
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.SinceMode

/**
 * What the class and method filters accept of [classes] and the mutants found there ([discovered] before the method
 * filters), before `since`, the ignores, the cap and sampling narrow them.
 */
internal data class Discovery(
    val classes: List<ClassFile>,
    val accepted: List<ClassFile>,
    val discovered: List<Mutant>,
    val accepting: List<Mutant>,
) {
    companion object {
        // Discovered first: the generator knows a class's source file only afterwards.
        fun of(
            classes: List<ClassFile>,
            config: AnalysisConfig,
            generator: MutantGenerator,
        ): Discovery {
            val filters = config.filters
            val accepted = classes.filter { filters.acceptsClass(it.name) }
            val discovered = generator.discover(classes, accepted)
            val accepting = discovered.filter { filters.acceptsMethod(it.className, it.methodName) }
            return Discovery(classes, accepted, discovered, accepting)
        }
    }
}

/** The target classes and mutants a `since` run keeps; [outside] the mutants it left out, null when it counts none. */
internal data class Narrowed(
    val targets: List<ClassFile>,
    val kept: List<Mutant>,
    val outside: List<Mutant>?,
)

/** [tests] is what the changed tests selected, once the baseline's coverage is known; empty for `changes`. */
internal fun Discovery.narrowed(
    since: ChangeScope?,
    generator: MutantGenerator,
    tests: Set<Mutant>,
): Narrowed =
    when {
        since == null -> Narrowed(accepted, accepting, null)
        since.byTests -> byTests(since, generator, tests)
        else -> byChanges(since, generator)
    }

private fun Discovery.byChanges(
    since: ChangeScope,
    generator: MutantGenerator,
): Narrowed {
    val targets = since.select(accepted, generator::sourceFile)
    val (matching, outside) = since.onChangedLines(accepting, targets.mapTo(HashSet()) { it.name })
    return Narrowed(targets, matching, outside.takeIf { since.byLines })
}

// With both, the mutants of the changed sources count too; they are told by class, so those off the changed lines
// are not among them.
private fun Discovery.byTests(
    since: ChangeScope,
    generator: MutantGenerator,
    tests: Set<Mutant>,
): Narrowed {
    val sourced = if (since.mode == SinceMode.BOTH) since.select(accepted, generator::sourceFile) else emptyList()
    val changed = sourced.mapTo(HashSet()) { it.name }
    val (matching, _) = since.onChangedLines(accepting, changed)
    val wanted = matching.filterTo(HashSet<Mutant>(tests)) { it.className in changed }
    val kept = accepting.filter { it in wanted }
    val classes = kept.mapTo(HashSet(changed)) { it.className }
    return Narrowed(accepted.filter { it.name in classes }, kept, accepting.filterNot { it in wanted })
}
