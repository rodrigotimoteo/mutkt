package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import com.github.rodrigotimoteo.mutkt.domain.UnmutatedClass
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.seconds

class RunMutationAnalysisSinceTest {
    private val writer = RecordingWriter()
    private val executor = FakeExecutor()
    private val seen = mutableListOf<Pair<String, String>>()
    private lateinit var generator: FakeGenerator

    private fun analysis(
        classes: List<String>,
        changedFiles: Set<String>,
        unplaced: Set<String> = emptySet(),
        history: HistoryReuse? = null,
        mutants: List<Mutant> = classes.map { mutant(it) } + mutant("a.Bar", ordinal = 1),
    ): RunMutationAnalysis {
        val scope =
            ChangeScope("origin/master") { cls, file ->
                seen += cls to file
                file in changedFiles
            }
        generator = FakeGenerator(mutants, unplaced = unplaced)
        return RunMutationAnalysis(
            FakeClassSource(classes.map(::classFile)),
            generator,
            FakeInstrumenter(),
            executor,
            writer,
            AnalysisConfig(ClassFilters(), TimeoutSetting(7.seconds), 1, scope),
            history,
        )
    }

    @Test
    fun `only classes whose source file changed are mutated and the rest are counted`() {
        val report = analysis(listOf("a.Foo", "a.Bar", "a.Baz"), setOf("Bar.kt")).run()

        assertEquals(setOf("a.Bar"), report.results.map { it.mutant.className }.toSet())
        assertEquals(2, report.results.size)
        assertEquals("origin/master", report.since)
        assertEquals(2, report.notChanged)
        assertEquals(emptyList<UnmutatedClass>(), report.unmutated)
    }

    @Test
    fun `the generator is asked for the source file of each class, which decides the scope`() {
        analysis(listOf("a.Foo", "a.Bar"), setOf("Foo.kt")).run()

        assertEquals(setOf("a.Foo" to "Foo.kt", "a.Bar" to "Bar.kt"), seen.toSet())
    }

    @Test
    fun `skipped sites are counted in the changed classes only`() {
        analysis(listOf("a.Foo", "a.Bar", "a.Baz"), setOf("Bar.kt")).run()

        assertEquals(listOf(setOf("a.Bar")), generator.counted.toList())
    }

    @Test
    fun `the warning for no mutant counts the matched classes and the changed ones apart`() {
        val warnings = mutableListOf<String>()

        analysis(listOf("a.Foo", "a.Bar", "a.Baz"), setOf("Bar.kt"), mutants = emptyList())
            .run(onWarning = warnings::add)

        val expected = "The module has 3 classes, but none of the 1 changed since origin/master produced a mutant:"
        assertEquals(expected, warnings.single().substringBefore(" they are"))
    }

    @Test
    fun `a class without a project source file is out of scope`() {
        val report = analysis(listOf("a.Foo", "a.Bar"), setOf("Foo.kt", "Bar.kt"), unplaced = setOf("a.Foo")).run()

        assertEquals(setOf("a.Bar"), report.results.map { it.mutant.className }.toSet())
        assertEquals(1, report.notChanged)
    }

    @Test
    fun `a run where nothing changed still writes a report without running tests`() {
        val report = analysis(listOf("a.Foo", "a.Bar"), emptySet()).run()

        assertEquals(emptyList<Any>(), report.results)
        assertEquals(2, report.notChanged)
        assertEquals(0, executor.baselines.size)
        assertEquals(listOf(report), writer.written.toList())
    }

    @Test
    fun `the stored results of classes left out stay in the history`() {
        val stored = MemoryHistory()
        val fingerprint =
            RunFingerprint(
                "0.6.1",
                emptySet(),
                emptySet(),
                emptySet(),
                emptySet(),
                7.seconds,
                1,
                emptyList(),
                "21",
                "/p",
                emptyMap(),
                emptyMap(),
                emptySet(),
                emptySet(),
            )
        val settings = HistoryReuse(stored, fingerprint, FakeClassSource(emptyList()), emptyMap())
        analysis(listOf("a.Foo", "a.Bar"), setOf("Foo.kt", "Bar.kt"), history = settings).run()
        val full =
            stored.written
                .last()
                .entries
                .map { it.mutant }
                .toSet()

        analysis(listOf("a.Foo", "a.Bar"), setOf("Bar.kt"), history = settings).run()

        assertEquals(
            full,
            stored.written
                .last()
                .entries
                .map { it.mutant }
                .toSet(),
        )
    }
}
