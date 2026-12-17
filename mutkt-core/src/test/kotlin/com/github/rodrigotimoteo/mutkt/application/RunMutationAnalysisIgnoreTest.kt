package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.domain.IgnoredMutant
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantId
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.time.Duration.Companion.seconds

class RunMutationAnalysisIgnoreTest {
    private val warnings = mutableListOf<String>()

    private fun site(
        operator: String,
        line: Int,
        className: String = "a.Foo",
        ordinal: Int = 0,
    ) = Mutant(
        MutantId(OperatorId(operator), className, "m", "()V", ordinal),
        OperatorId(operator),
        className,
        "m",
        "()V",
        line,
        "d",
        className.substringAfterLast('.') + ".kt",
    )

    @Suppress("LongParameterList")
    private fun run(
        lines: List<String>,
        mutants: List<Mutant>,
        enabled: Set<String> = KNOWN,
        classes: List<String> = listOf("a.Foo"),
        filters: ClassFilters = ClassFilters(),
        behavior: (Mutant) -> Outcome = { Outcome.Survived },
    ) = RunMutationAnalysis(
        FakeClassSource(classes.map(::classFile)),
        FakeGenerator(mutants, knownOperators = KNOWN, enabledOperators = enabled),
        FakeInstrumenter(),
        FakeExecutor(behavior = behavior),
        RecordingWriter(),
        AnalysisConfig(filters, TimeoutSetting(7.seconds), 1),
        sources = FakeSources(mapOf("a.Foo" to lines)),
    ).run(onWarning = { warnings += it })

    @Test
    fun `a line with the comment loses its mutants and the other lines keep theirs`() {
        val lines = listOf("a + b // mutkt:ignore(arithmetic: cache key)", "a - b")
        val report = run(lines, listOf(site("arithmetic", 1), site("arithmetic", 2)))

        assertEquals(listOf(2), report.results.map { it.mutant.line })
        assertEquals(listOf(IgnoredMutant(site("arithmetic", 1), "cache key")), report.ignored)
        assertTrue(warnings.isEmpty(), warnings.toString())
    }

    @Test
    fun `a named operator leaves the other operators of the line alone, none named ignores them all`() {
        val mutants = listOf(site("arithmetic", 1), site("negate-conditionals", 1))
        val named = run(listOf("x // mutkt:ignore(arithmetic)"), mutants)
        assertEquals(listOf("negate-conditionals"), named.results.map { "${it.mutant.operator}" })
        assertEquals(listOf("arithmetic"), named.ignored.map { "${it.mutant.operator}" })
        assertEquals(null, named.ignored.single().reason)

        val all = run(listOf("x // mutkt:ignore"), mutants)
        assertTrue(all.results.isEmpty())
        assertEquals(2, all.ignored.size)
    }

    @Test
    fun `ignored mutants are not run and not in the score`() {
        val ran = mutableListOf<Mutant>()
        val behavior = { m: Mutant ->
            ran += m
            Outcome.Survived
        }
        val mutants = listOf(site("arithmetic", 1), site("arithmetic", 2))
        val report = run(listOf("a // mutkt:ignore", "b"), mutants, behavior = behavior)

        assertEquals(listOf(2), ran.map { it.line })
        assertEquals(listOf(MutantStatus.SURVIVED), report.results.map { it.status })
        assertEquals(0.0, report.score)
    }

    @Test
    fun `a comment with no site of its operators warns, one naming only disabled operators does not`() {
        val mutants = listOf(site("arithmetic", 1))
        run(
            listOf("a", "b // mutkt:ignore", "c // mutkt:ignore(negate-conditionals)", "d // mutkt:ignore(returns)"),
            mutants,
            enabled = setOf("arithmetic", "negate-conditionals"),
        )

        assertEquals(
            listOf(
                "mutkt:ignore at Foo.kt:2 matches no mutation site",
                "mutkt:ignore at Foo.kt:3 matches no mutation site",
            ),
            warnings,
        )
    }

    @Test
    fun `a class whose sites are all ignored is not listed as unmutated`() {
        val report = run(listOf("a // mutkt:ignore"), listOf(site("arithmetic", 1)))

        assertTrue(report.unmutated.isEmpty(), report.unmutated.toString())
        assertTrue(report.results.isEmpty())
    }

    @Test
    fun `only the files of the target classes are read`() {
        val lines = listOf("a // mutkt:ignore(nope)")
        val filters = ClassFilters(excludes = listOf(Glob("a.Foo")))
        val report =
            run(
                lines,
                listOf(site("arithmetic", 1), site("arithmetic", 1, "a.Bar")),
                classes = listOf("a.Foo", "a.Bar"),
                filters = filters,
            )

        assertEquals(listOf("a.Bar"), report.results.map { it.mutant.className })
    }

    @Test
    fun `an unknown operator in a target file fails the run`() {
        val e =
            assertThrows<IllegalArgumentException> {
                run(
                    listOf("a // mutkt:ignore(nope)"),
                    listOf(site("arithmetic", 1)),
                )
            }
        assertTrue("Foo.kt:1" in e.message.orEmpty(), e.message)
    }

    @Test
    fun `a comment that is not read warns with the syntax`() {
        run(listOf("a // mutkt:ignore: why"), listOf(site("arithmetic", 1)))

        assertEquals(1, warnings.size)
        assertTrue(
            warnings.single().startsWith("mutkt:ignore at Foo.kt:1 is not read: write `// mutkt:ignore`"),
            warnings.toString(),
        )
    }

    @Test
    fun `a comment in a method the filters exclude does not warn`() {
        val filters = ClassFilters(excludedMethods = setOf("a.Foo#m"))
        val report = run(listOf("a // mutkt:ignore"), listOf(site("arithmetic", 1)), filters = filters)

        assertTrue(warnings.none { it.startsWith("mutkt:ignore at") }, warnings.toString())
        assertTrue(report.ignored.isEmpty() && report.results.isEmpty())
    }

    @Test
    fun `replaying a mutant by id runs it even when its line carries a comment`() {
        val mutants = listOf(site("arithmetic", 1), site("arithmetic", 2, ordinal = 1))
        val config =
            AnalysisConfig(ClassFilters(), TimeoutSetting(7.seconds), 1, onlyMutants = setOf("${mutants[0].id}"))
        val report =
            RunMutationAnalysis(
                FakeClassSource(listOf(classFile("a.Foo"))),
                FakeGenerator(mutants, knownOperators = KNOWN),
                FakeInstrumenter(),
                FakeExecutor(),
                RecordingWriter(),
                config,
                sources = FakeSources(mapOf("a.Foo" to listOf("a // mutkt:ignore", "b"))),
            ).run()

        assertEquals(listOf(1), report.results.map { it.mutant.line })
        assertTrue(report.ignored.isEmpty())
    }

    @Test
    fun `with since, only the files of the changed classes are read and ignored`() {
        val scope = ChangeScope("origin/main") { _, file -> file == "Foo.kt" }
        val sources =
            FakeSources(
                mapOf(
                    "a.Foo" to listOf("a // mutkt:ignore"),
                    "a.Bar" to listOf("a // mutkt:ignore(nope)"),
                ),
            )
        val report =
            RunMutationAnalysis(
                FakeClassSource(listOf(classFile("a.Foo"), classFile("a.Bar"))),
                FakeGenerator(listOf(site("arithmetic", 1), site("arithmetic", 1, "a.Bar")), knownOperators = KNOWN),
                FakeInstrumenter(),
                FakeExecutor(),
                RecordingWriter(),
                AnalysisConfig(ClassFilters(), TimeoutSetting(7.seconds), 1, scope),
                sources = sources,
            ).run(onWarning = { warnings += it })

        assertEquals(listOf("a.Foo"), report.ignored.map { it.mutant.className })
        assertTrue(report.results.isEmpty() && warnings.none { it.startsWith("mutkt:ignore at") }, warnings.toString())
    }

    private companion object {
        val KNOWN = setOf("arithmetic", "negate-conditionals", "returns")
    }
}
