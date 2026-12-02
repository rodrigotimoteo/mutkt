package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.application.port.MutantGenerator
import com.github.rodrigotimoteo.mutkt.application.port.ReportWriter
import com.github.rodrigotimoteo.mutkt.domain.DeadlineCap
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import com.github.rodrigotimoteo.mutkt.domain.UnmutatedClass

/** What a run analyses: the target classes, their mutants and how many were left out by the cap and by `since`. */
internal data class Scope(
    val targets: List<ClassFile>,
    val mutants: List<Mutant>,
    val omitted: Int,
    val notChanged: Int,
) {
    companion object {
        // Discovered first: the generator knows a class's source file only afterwards.
        fun of(
            classes: List<ClassFile>,
            config: AnalysisConfig,
            generator: MutantGenerator,
        ): Scope {
            val filters = config.filters
            val accepted = classes.filter { filters.acceptsClass(it.name) }
            val discovered = generator.discover(classes, accepted)
            val targets = config.since?.select(accepted, generator::sourceFile) ?: accepted
            val inScope = targets.mapTo(HashSet()) { it.name }
            val (mutants, omitted) =
                filters.limit(
                    discovered.filter { it.className in inScope && filters.acceptsMethod(it.className, it.methodName) },
                )
            return Scope(targets, mutants, omitted, accepted.size - targets.size)
        }
    }
}

internal data class RunExtras(
    val since: String?,
    val notChanged: Int,
    val logOnly: Int,
) {
    @Suppress("LongParameterList")
    fun report(
        writer: ReportWriter,
        results: List<MutantResult>,
        omitted: Int,
        cap: DeadlineCap?,
        bound: TimeoutSetting,
        unmutated: List<UnmutatedClass>,
    ) = MutationReport(results, omitted, cap, bound, unmutated, logOnly, since, notChanged).also(writer::write)
}
