package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import com.github.rodrigotimoteo.mutkt.domain.UnmutatedClass
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.seconds

class RunMutationAnalysisReplayTest {
    private val executor = FakeExecutor()
    private val instrumenter = FakeInstrumenter()
    private val found =
        listOf(
            mutant("a.Foo", ordinal = 0),
            mutant("a.Foo", ordinal = 1),
            mutant("a.Foo", method = "other"),
            mutant("a.Bar"),
        )

    private val generator = FakeGenerator(found)

    private fun run(
        ids: Set<String>,
        filters: ClassFilters = ClassFilters(),
    ) = RunMutationAnalysis(
        FakeClassSource(listOf("a.Foo", "a.Bar", "a.Empty").map(::classFile)),
        generator,
        instrumenter,
        executor,
        RecordingWriter(),
        AnalysisConfig(filters, TimeoutSetting(7.seconds), 1, onlyMutants = ids),
    ).run()

    @Test
    fun `only the named mutants are probed and run`() {
        val report = run(setOf("${found[1].id}"))

        assertEquals(listOf(found[1]), report.results.map { it.mutant })
        assertEquals(listOf(found[1]), instrumenter.calls.single().second)
        assertEquals(emptyList<UnmutatedClass>(), report.unmutated)
    }

    @Test
    fun `skipped sites are counted in the classes of the named mutants only`() {
        run(setOf("${found[1].id}"))

        assertEquals(listOf(setOf("a.Foo")), generator.counted.toList())
    }

    @Test
    fun `the cap does not drop a named mutant`() {
        val report = run(setOf("${found[1].id}"), ClassFilters(maxMutantsPerClass = 1))

        assertEquals(listOf(found[1]), report.results.map { it.mutant })
        assertEquals(0, report.omitted)
    }

    @Test
    fun `an id that no mutant has fails before any test runs and is named`() {
        val gone = "op:a.Foo#m()V:7"

        val failure = assertThrows(IllegalArgumentException::class.java) { run(setOf("${found[0].id}", gone)) }

        assertTrue(gone in failure.message.orEmpty(), failure.message)
        assertTrue("${found[0].id}" !in failure.message.orEmpty(), failure.message)
        assertEquals(0, executor.baselines.size)
    }

    @Test
    fun `a mutant the filters leave out is not replayed`() {
        assertThrows(IllegalArgumentException::class.java) {
            run(setOf("${found[2].id}"), ClassFilters(excludedMethods = setOf("other")))
        }
    }

    @Test
    fun `replay cannot be combined with since or sampling`() {
        val ids = setOf("${found[0].id}")
        val timeout = TimeoutSetting(7.seconds)

        assertThrows(IllegalArgumentException::class.java) {
            AnalysisConfig(ClassFilters(), timeout, 1, ChangeScope("main") { _, _ -> true }, onlyMutants = ids)
        }
        assertThrows(IllegalArgumentException::class.java) {
            AnalysisConfig(ClassFilters(), timeout, 1, sampleRatio = 0.5, onlyMutants = ids)
        }
    }
}
