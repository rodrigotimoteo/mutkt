package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.application.port.Instrumented
import com.github.rodrigotimoteo.mutkt.application.port.MutantGenerator
import com.github.rodrigotimoteo.mutkt.application.port.ReportWriter
import com.github.rodrigotimoteo.mutkt.application.port.SourceLookup
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import com.github.rodrigotimoteo.mutkt.domain.UnmutatedClass

/** The scope settled, the classes [instrumented] and the [baseline] green. */
internal data class Ready(
    val plan: RunPlan,
    val instrumented: Instrumented,
    val baseline: GreenBaseline,
)

/** What a run goes on to analyse: its [scope], the target classes without a mutant and what the report adds. */
internal class RunPlan(
    val scope: Scope,
    val unmutated: List<UnmutatedClass>,
    val extras: RunExtras,
) {
    /** The report of a run with nothing to analyse, with a warning unless the classes are not to blame. */
    fun empty(
        writer: ReportWriter,
        config: AnalysisConfig,
        bound: TimeoutSetting,
        onWarning: (String) -> Unit,
        extras: RunExtras = this.extras,
    ): MutationReport {
        if (scope.targets.isNotEmpty() && !scope.emptiedBySince()) {
            onWarning(noMutants(scope, config.since?.ref, config.filters.includes.isNotEmpty()))
        }
        return extras.report(writer, emptyList(), scope.omitted, null, bound, unmutated)
    }

    companion object {
        /** [tests] are the mutants the changed tests selected, once the baseline's coverage is known. */
        @Suppress("LongParameterList")
        fun of(
            found: Discovery,
            config: AnalysisConfig,
            generator: MutantGenerator,
            sources: SourceLookup?,
            onWarning: (String) -> Unit,
            tests: Set<Mutant> = emptySet(),
        ): RunPlan {
            val scope = Scope.of(found, config, generator, sources, tests).also { it.warnings.forEach(onWarning) }
            return RunPlan(
                scope,
                unmutated(generator, scope.targets, scope.classesWithSites()),
                scope.extras(config, generator, found.classes),
            )
        }
    }
}

// Listed so a target with nothing to mutate (no site, every method excluded, skipped) reads apart from a class the
// run never analysed. A class whose sites were all sampled out has sites, so it is not listed.
private fun unmutated(
    generator: MutantGenerator,
    targets: List<ClassFile>,
    mutated: Set<String>,
): List<UnmutatedClass> =
    targets
        .filter { it.name !in mutated }
        .sortedBy { it.name }
        .mapNotNull { target -> generator.sourceFile(target)?.let { UnmutatedClass(target.name, it) } }
