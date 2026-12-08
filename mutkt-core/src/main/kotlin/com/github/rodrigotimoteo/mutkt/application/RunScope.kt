package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.application.port.MutantGenerator
import com.github.rodrigotimoteo.mutkt.application.port.ReportWriter
import com.github.rodrigotimoteo.mutkt.domain.DeadlineCap
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.domain.RunInfo
import com.github.rodrigotimoteo.mutkt.domain.Sample
import com.github.rodrigotimoteo.mutkt.domain.SampledOutClass
import com.github.rodrigotimoteo.mutkt.domain.TimeBudget
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import com.github.rodrigotimoteo.mutkt.domain.UnmutatedClass

/** What a run analyses: the target classes, their mutants and what the cap, `since` and sampling left out. */
internal data class Scope(
    val targets: List<ClassFile>,
    val mutants: List<Mutant>,
    val omitted: Int,
    val notChanged: Int,
    val sample: Sample? = null,
    val sampledOut: List<SampledOutClass> = emptyList(),
) {
    // Sites exist for these, so a class sampling emptied is not one without sites.
    fun classesWithSites(): Set<String> = mutants.mapTo(HashSet()) { it.className } + sampledOut.map { it.className }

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
            val eligible = discovered.filter { filters.acceptsMethod(it.className, it.methodName) }
            if (config.onlyMutants.isNotEmpty()) return replay(accepted, eligible, config.onlyMutants)
            val targets = config.since?.select(accepted, generator::sourceFile) ?: accepted
            val inScope = targets.mapTo(HashSet()) { it.name }
            val (capped, omitted) = filters.limit(eligible.filter { it.className in inScope })
            val (mutants, leftOut) = capped.sample(config.sampleRatio)
            val sample = config.sampleRatio?.takeIf { leftOut > 0 }?.let { Sample(it, leftOut) }
            val dropped = if (leftOut == 0) emptyList() else capped.filterNot(mutants.toHashSet()::contains)
            return Scope(targets, mutants, omitted, accepted.size - targets.size, sample, sampledOut(dropped))
        }

        // Only the named mutants' classes are targets, so no other class reads as one without mutants.
        private fun replay(
            accepted: List<ClassFile>,
            eligible: List<Mutant>,
            ids: Set<String>,
        ): Scope {
            val mutants = eligible.filter { "${it.id}" in ids }
            val missing = ids - mutants.mapTo(HashSet()) { "${it.id}" }
            require(missing.isEmpty()) {
                "No such mutant: ${missing.joinToString()}. The code, the operators or the filters changed since the " +
                    "report; take the ids from a current one"
            }
            val names = mutants.mapTo(HashSet()) { it.className }
            return Scope(accepted.filter { it.name in names }, mutants, 0, 0)
        }

        private fun sampledOut(dropped: List<Mutant>) =
            dropped
                .groupBy { it.className }
                .map { (name, mutants) -> SampledOutClass(name, mutants.first().sourceFile, mutants.size) }
                .sortedBy { it.className }
    }
}

/** [AnalysisConfig.info] plus what the run settles: the sampling, the target globs and those matching no class. */
internal fun AnalysisConfig.describe(classes: List<ClassFile>): RunInfo {
    val includes = filters.includes
    return info.copy(
        sampleRatio = sampleRatio,
        targetClasses = includes.map(Glob::pattern),
        unmatchedTargets = unmatchedTargets(includes, classes.map { it.name }).map(Glob::pattern),
    )
}

internal data class RunExtras(
    val since: String?,
    val notChanged: Int,
    val skipped: Map<String, Int>,
    val sample: Sample? = null,
    val sampledOut: List<SampledOutClass> = emptyList(),
    val info: RunInfo = RunInfo(),
    val baselineAborted: Int = 0,
) {
    fun after(baseline: GreenBaseline) = copy(baselineAborted = baseline.aborted.values.sum())

    @Suppress("LongParameterList")
    fun report(
        writer: ReportWriter,
        results: List<MutantResult>,
        omitted: Int,
        cap: DeadlineCap?,
        bound: TimeoutSetting,
        unmutated: List<UnmutatedClass>,
        budget: TimeBudget? = null,
    ) = MutationReport(
        results,
        omitted,
        cap,
        bound,
        unmutated,
        skipped,
        since,
        notChanged,
        sample,
        budget,
        sampledOut,
        info,
        baselineAborted,
    ).also(writer::write)
}
