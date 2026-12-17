package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.domain.IgnoreSource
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

class RunMutationAnalysisExclusionTest {
    private val warnings = mutableListOf<String>()

    private fun site(
        line: Int,
        operator: String = "arithmetic",
        method: String = "m",
        className: String = "a.Foo",
    ) = Mutant(
        MutantId(OperatorId(operator), className, method, "()V", line),
        OperatorId(operator),
        className,
        method,
        "()V",
        line,
        "d",
        className.substringAfterLast('.') + ".kt",
    )

    @Suppress("LongParameterList")
    private fun run(
        file: String,
        mutants: List<Mutant>,
        enabled: Set<String> = KNOWN,
        classes: List<String> = listOf("a.Foo"),
        lines: Map<String, List<String>>? = null,
        filters: ClassFilters = ClassFilters(),
        behavior: (Mutant) -> Outcome = { Outcome.Survived },
    ) = RunMutationAnalysis(
        FakeClassSource(classes.map(::classFile)),
        FakeGenerator(mutants, knownOperators = KNOWN, enabledOperators = enabled),
        FakeInstrumenter(),
        FakeExecutor(behavior = behavior),
        RecordingWriter(),
        AnalysisConfig(filters, TimeoutSetting(7.seconds), 1, exclusions = parseExclusions(file)),
        sources = lines?.let(::FakeSources),
    ).run(onWarning = { warnings += it })

    @Test
    fun `a row drops the mutants of its class, method, operator and lines and nothing else`() {
        val mutants =
            listOf(
                site(10),
                site(12),
                site(13),
                site(12, "negate-conditionals"),
                site(12, method = "other"),
                site(12, className = "a.Bar"),
            )
        val report = run("a.Foo | m | arithmetic | 11-12 | generated", mutants, classes = listOf("a.Foo", "a.Bar"))

        assertEquals(listOf(site(12)), report.ignored.map { it.mutant })
        assertEquals(IgnoreSource.EXCLUSION_FILE, report.ignored.single().source)
        assertEquals("generated", report.ignored.single().reason)
        assertEquals(5, report.results.size)
        assertTrue(warnings.isEmpty(), warnings.toString())
    }

    @Test
    fun `range boundaries are inclusive`() {
        val report = run("a.Foo | m | * | 11-12 | r", listOf(site(10), site(11), site(12), site(13)))

        assertEquals(listOf(11, 12), report.ignored.map { it.mutant.line })
        assertEquals(listOf(10, 13), report.results.map { it.mutant.line })
    }

    @Test
    fun `star fields and globs match every operator, line and method`() {
        val mutants = listOf(site(1), site(2, "negate-conditionals", "other"), site(3, className = "a.Bar"))
        val report = run("a.* | * | * | * | r", mutants, classes = listOf("a.Foo", "a.Bar"))

        assertEquals(3, report.ignored.size)
        assertTrue(report.results.isEmpty())
    }

    @Test
    fun `ignored mutants are not run and are in no score`() {
        val ran = mutableListOf<Int?>()
        val behavior = { m: Mutant ->
            ran += m.line
            Outcome.Survived
        }
        val report = run("a.Foo | m | * | 1 | r", listOf(site(1), site(2)), behavior = behavior)

        assertEquals(listOf<Int?>(2), ran)
        assertEquals(listOf(MutantStatus.SURVIVED), report.results.map { it.status })
        assertEquals(0.0, report.score)
        assertTrue(report.unmutated.isEmpty())
    }

    @Test
    fun `a mutant a comment already ignores counts once, as ignored by the comment`() {
        val report =
            run(
                "a.Foo | m | * | 1-2 | file reason",
                listOf(site(1), site(2), site(3)),
                lines = mapOf("a.Foo" to listOf("a // mutkt:ignore(: comment reason)", "b")),
            )

        assertEquals(
            listOf(
                IgnoredMutant(site(1), "comment reason", IgnoreSource.COMMENT),
                IgnoredMutant(site(2), "file reason", IgnoreSource.EXCLUSION_FILE),
            ),
            report.ignored,
        )
        assertTrue(warnings.isEmpty(), warnings.toString())
    }

    @Test
    fun `a row with no site warns, with the line of the row`() {
        run(
            "# note\na.Foo | m | arithmetic | 99 | r\na.Foo | gone | * | * | r\na.Foo | m | * | 1 | r",
            listOf(site(1), site(5)),
        )

        assertEquals(
            listOf(
                "exclusion at mutkt-exclusions.txt:2 matches no mutation site",
                "exclusion at mutkt-exclusions.txt:3 matches no mutation site",
            ),
            warnings,
        )
    }

    @Test
    fun `a row of a known but disabled operator, or of a class the run does not target, does not warn`() {
        val file = "a.Foo | m | returns | 1 | r\na.Bar | * | * | * | r"
        val filters = ClassFilters(excludes = listOf(Glob("a.Bar")))
        run(file, listOf(site(1)), enabled = setOf("arithmetic"), classes = listOf("a.Foo", "a.Bar"), filters = filters)

        assertTrue(warnings.isEmpty(), warnings.toString())
    }

    @Test
    fun `a row whose class glob matches no class of the module warns`() {
        run("a.Foo | m | * | 1 | r\nelsewhere.** | * | returns | * | r", listOf(site(1), site(2)))

        assertEquals(listOf("exclusion at mutkt-exclusions.txt:2 matches no class"), warnings)
    }

    // Unchanged classes are not targets: their mutants are not this run's, so they are not counted as ignored.
    @Test
    fun `with since, only the mutants of the changed classes are ignored`() {
        val scope = ChangeScope("origin/main") { _, file -> file == "Foo.kt" }
        val report =
            RunMutationAnalysis(
                FakeClassSource(listOf(classFile("a.Foo"), classFile("a.Bar"))),
                FakeGenerator(listOf(site(1), site(2), site(1, className = "a.Bar")), knownOperators = KNOWN),
                FakeInstrumenter(),
                FakeExecutor(),
                RecordingWriter(),
                AnalysisConfig(
                    ClassFilters(),
                    TimeoutSetting(7.seconds),
                    1,
                    scope,
                    exclusions = parseExclusions("a.* | * | * | 1 | r"),
                ),
            ).run(onWarning = { warnings += it })

        assertEquals(listOf("a.Foo"), report.ignored.map { it.mutant.className })
        assertEquals(listOf(2), report.results.map { it.mutant.line })
        assertTrue(warnings.isEmpty(), warnings.toString())
    }

    @Test
    fun `an unknown operator fails the run naming the row`() {
        val e = assertThrows<IllegalArgumentException> { run("\na.Foo | m | nope | 1 | r", listOf(site(1))) }

        assertTrue(e.message.orEmpty().startsWith("mutkt-exclusions.txt:2 names unknown operator 'nope'"), e.message)
        assertTrue("valid operators: 'arithmetic'" in e.message.orEmpty(), e.message)
    }

    @Test
    fun `replaying a mutant by id runs it even when a row covers it`() {
        val mutants = listOf(site(1), site(2))
        val config =
            AnalysisConfig(
                ClassFilters(),
                TimeoutSetting(7.seconds),
                1,
                onlyMutants = setOf("${mutants[0].id}"),
                exclusions = parseExclusions("a.Foo | m | * | * | r"),
            )
        val report =
            RunMutationAnalysis(
                FakeClassSource(listOf(classFile("a.Foo"))),
                FakeGenerator(mutants, knownOperators = KNOWN),
                FakeInstrumenter(),
                FakeExecutor(),
                RecordingWriter(),
                config,
            ).run()

        assertEquals(listOf(1), report.results.map { it.mutant.line })
        assertTrue(report.ignored.isEmpty())
    }

    private companion object {
        val KNOWN = setOf("arithmetic", "negate-conditionals", "returns")
    }
}
