package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import com.github.rodrigotimoteo.mutkt.domain.UnmutatedClass
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.seconds

class RunMutationAnalysisUnmutatedTest {
    private val writer = RecordingWriter()

    private fun analysis(
        classes: List<String>,
        mutants: List<Mutant>,
        filters: ClassFilters = ClassFilters(),
        unplaced: Set<String> = emptySet(),
    ) = RunMutationAnalysis(
        FakeClassSource(classes.map(::classFile)),
        FakeGenerator(mutants, unplaced = unplaced),
        FakeInstrumenter(),
        FakeExecutor(),
        writer,
        AnalysisConfig(filters, TimeoutSetting(7.seconds), 1),
    )

    @Test
    fun `targets without mutants are listed by name with their source file, and only targets`() {
        val filters =
            ClassFilters(excludes = listOf(Glob("a.Skipped")), excludedMethods = setOf("a.Excluded#m"))
        val classes = listOf("a.Foo", "a.Thrower", "a.Excluded", "a.Skipped")
        val mutants = listOf(mutant(), mutant("a.Excluded"), mutant("a.Skipped"))

        val report = analysis(classes, mutants, filters).run()

        assertEquals(
            listOf(UnmutatedClass("a.Excluded", "Excluded.kt"), UnmutatedClass("a.Thrower", "Thrower.kt")),
            report.unmutated,
        )
        assertEquals(listOf(report), writer.written.toList())
    }

    @Test
    fun `a class the generator places in no file is not listed`() {
        val classes = listOf("a.Foo", "a.Foo\$\$inlined\$map\$1", "a.Bar")

        val report = analysis(classes, emptyList(), unplaced = setOf("a.Foo\$\$inlined\$map\$1")).run()

        assertEquals(listOf(UnmutatedClass("a.Bar", "Bar.kt"), UnmutatedClass("a.Foo", "Foo.kt")), report.unmutated)
    }

    @Test
    fun `a run whose targets all yield no mutant warns with the class count and the likely causes`() {
        val warnings = mutableListOf<String>()
        val filters = ClassFilters(includes = listOf(Glob("a.**")))

        analysis(listOf("a.Foo", "a.Bar", "b.Other"), emptyList(), filters).run(onWarning = { warnings += it })

        assertEquals(
            listOf(
                "targetClasses matched 2 classes, but none produced a mutant: they are generated classes (lambda " +
                    "adapters, serializers), excluded, suppressed or have no mutable code; " +
                    "the report lists them as unmutated",
            ),
            warnings,
        )
    }

    @Test
    fun `a run with no target class adds no such warning`() {
        val warnings = mutableListOf<String>()

        val filters = ClassFilters(excludes = listOf(Glob("b.**")))

        analysis(listOf("b.Other"), emptyList(), filters).run(onWarning = { warnings += it })

        assertEquals(emptyList<String>(), warnings)
    }

    @Test
    fun `a run that has mutants does not warn`() {
        val warnings = mutableListOf<String>()

        analysis(listOf("a.Foo"), listOf(mutant())).run(onWarning = { warnings += it })

        assertEquals(emptyList<String>(), warnings)
    }

    @Test
    fun `a run without any mutant lists every target`() {
        val report = analysis(listOf("a.Foo", "a.Bar"), emptyList()).run()

        assertEquals(listOf(UnmutatedClass("a.Bar", "Bar.kt"), UnmutatedClass("a.Foo", "Foo.kt")), report.unmutated)
    }
}
