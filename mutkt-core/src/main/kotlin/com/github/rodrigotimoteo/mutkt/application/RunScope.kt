package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.application.port.MutantGenerator
import com.github.rodrigotimoteo.mutkt.application.port.ReportWriter
import com.github.rodrigotimoteo.mutkt.application.port.SourceLookup
import com.github.rodrigotimoteo.mutkt.domain.DeadlineCap
import com.github.rodrigotimoteo.mutkt.domain.IgnoredMutant
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.domain.RunInfo
import com.github.rodrigotimoteo.mutkt.domain.Sample
import com.github.rodrigotimoteo.mutkt.domain.SampledOutClass
import com.github.rodrigotimoteo.mutkt.domain.SinceMode
import com.github.rodrigotimoteo.mutkt.domain.TimeBudget
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import com.github.rodrigotimoteo.mutkt.domain.UnmutatedClass

/**
 * What a run analyses: the target classes, their mutants and what the cap, `since`, sampling, `// mutkt:ignore`
 * comments, the exclusion file and `@Generated` sources ([ignored], with a warning per stale one in [warnings])
 * left out. [outside] holds the mutants `since` left out: those off the changed lines, or, selecting by tests, those
 * of no changed test or source; null when it counts none.
 */
internal data class Scope(
    val targets: List<ClassFile>,
    val mutants: List<Mutant>,
    val omitted: Int,
    val notChanged: Int,
    val sample: Sample? = null,
    val sampledOut: List<SampledOutClass> = emptyList(),
    val ignored: List<IgnoredMutant> = emptyList(),
    val warnings: List<String> = emptyList(),
    val outside: List<Mutant>? = null,
) {
    // `since` left every site out, which the report's count says; the classes are not to blame.
    fun emptiedBySince(): Boolean = !outside.isNullOrEmpty()

    // Sites exist for these, so a class sampling, a comment or the changed lines emptied is not one without sites.
    fun classesWithSites(): Set<String> =
        mutants.mapTo(HashSet()) { it.className } + sampledOut.map { it.className } +
            ignored.map { it.mutant.className } + outside.orEmpty().map { it.className }

    companion object {
        fun of(
            found: Discovery,
            config: AnalysisConfig,
            generator: MutantGenerator,
            sources: SourceLookup? = null,
            tests: Set<Mutant> = emptySet(),
        ): Scope {
            // Named mutants win over comments: replaying one runs it.
            if (config.onlyMutants.isNotEmpty()) return replay(found.accepted, found.accepting, config.onlyMutants)
            val (targets, matching, outside) = found.narrowed(config.since, generator, tests)
            val inScope = targets.mapTo(HashSet()) { it.name }
            // Before the ignores, so only a mutant on a changed line counts as ignored.
            val texts = sources?.let { textsOf(targets, generator, it) }.orEmpty()
            val unignored =
                withoutIgnored(matching, found.discovered, texts, generator)
                    .excluding(config.exclusions, found.discovered, targets, found.classes, generator)
                    .withoutGenerated(targets, texts)
            val eligible = unignored.kept
            val (capped, omitted) = config.filters.limit(eligible.filter { it.className in inScope })
            val (mutants, leftOut) = capped.sample(config.sampleRatio)
            val sample = config.sampleRatio?.takeIf { leftOut > 0 }?.let { Sample(it, leftOut) }
            val dropped = if (leftOut == 0) emptyList() else capped.filterNot(mutants.toHashSet()::contains)
            val notChanged = found.accepted.size - targets.size
            return Scope(
                targets,
                mutants,
                omitted,
                notChanged,
                sample,
                sampledOut(dropped),
                unignored.ignored,
                unignored.warnings,
                outside,
            )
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
    val ignored: List<IgnoredMutant> = emptyList(),
    val sinceMode: SinceMode = SinceMode.CHANGES,
    val outside: Int? = null,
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
        ignored,
        outside.takeIf { sinceMode == SinceMode.CHANGES },
        sinceMode,
        outside.takeIf { sinceMode != SinceMode.CHANGES },
    ).also(writer::write)
}

internal fun Scope.extras(
    config: AnalysisConfig,
    generator: MutantGenerator,
    classes: List<ClassFile>,
) = RunExtras(
    config.since?.ref,
    notChanged,
    generator.skippedIn(targets.mapTo(HashSet()) { it.name }),
    sample,
    sampledOut,
    config.describe(classes),
    ignored = ignored,
    sinceMode = config.since?.takeIf { it.byTests }?.mode ?: SinceMode.CHANGES,
    outside = outside?.size,
)
