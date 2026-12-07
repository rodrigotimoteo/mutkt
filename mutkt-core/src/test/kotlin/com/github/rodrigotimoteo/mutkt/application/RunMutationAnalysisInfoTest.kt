package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.domain.RunInfo
import com.github.rodrigotimoteo.mutkt.domain.SampledOutClass
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import com.github.rodrigotimoteo.mutkt.domain.UnmutatedClass
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.seconds

class RunMutationAnalysisInfoTest {
    private fun run(
        classes: List<String>,
        mutants: List<Mutant>,
        filters: ClassFilters = ClassFilters(),
        sampleRatio: Double? = null,
        info: RunInfo = RunInfo(),
    ): MutationReport =
        RunMutationAnalysis(
            FakeClassSource(classes.map(::classFile)),
            FakeGenerator(mutants),
            FakeInstrumenter(),
            FakeExecutor(),
            RecordingWriter(),
            AnalysisConfig(filters, TimeoutSetting(7.seconds), 1, sampleRatio = sampleRatio, info = info),
        ).run()

    @Test
    fun `the report keeps what the caller knows and adds the sampling and the target globs`() {
        val info = RunInfo(mutktVersion = "0.7.0", gitCommit = "abc123", engines = listOf("junit-jupiter"))
        val filters = ClassFilters(includes = listOf(Glob("a.*"), Glob("b.**")))

        val report = run(listOf("a.Foo", "c.Other"), listOf(mutant()), filters, sampleRatio = 0.5, info = info)

        assertEquals(
            info.copy(sampleRatio = 0.5, targetClasses = listOf("a.*", "b.**"), unmatchedTargets = listOf("b.**")),
            report.info,
        )
    }

    @Test
    fun `a run without sampling or globs records neither`() {
        val report = run(listOf("a.Foo"), listOf(mutant()))

        assertEquals(RunInfo(), report.info)
    }

    @Test
    fun `a class whose sites were all sampled out is counted as sampled out, not as unmutated`() {
        val mutants = (0 until 10).map { mutant(className = if (it < 5) "a.A" else "a.B", ordinal = it) }

        val report = run(listOf("a.A", "a.B", "a.None"), mutants, sampleRatio = 0.1)

        val kept =
            report.results
                .single()
                .mutant.className
        val emptied = if (kept == "a.A") "a.B" else "a.A"
        assertEquals(
            listOf(SampledOutClass(emptied, null, 5), SampledOutClass(kept, null, 4)).sortedBy {
                it.className
            },
            report.sampledOut,
        )
        assertEquals(listOf(UnmutatedClass("a.None", "None.kt")), report.unmutated)
    }

    @Test
    fun `a run that sampled nothing out lists no class`() {
        val report = run(listOf("a.Foo"), listOf(mutant()), sampleRatio = 1.0)

        assertEquals(emptyList<SampledOutClass>(), report.sampledOut)
    }
}
