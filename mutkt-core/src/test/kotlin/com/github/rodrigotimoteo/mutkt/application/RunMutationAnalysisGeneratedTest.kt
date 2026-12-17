package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.domain.IgnoreSource
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantId
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.seconds

class RunMutationAnalysisGeneratedTest {
    private fun site(
        line: Int,
        className: String = "a.Foo",
    ) = Mutant(
        MutantId(OperatorId("arithmetic"), className, "m", "()V", line),
        OperatorId("arithmetic"),
        className,
        "m",
        "()V",
        line,
        "d",
        className.substringAfterLast('.') + ".kt",
    )

    private fun run(
        sources: Map<String, List<String>>,
        mutants: List<Mutant>,
        exclusions: String = "",
        since: ChangeScope? = null,
    ) = RunMutationAnalysis(
        FakeClassSource(sources.keys.map(::classFile)),
        FakeGenerator(mutants, knownOperators = setOf("arithmetic")),
        FakeInstrumenter(),
        FakeExecutor(),
        RecordingWriter(),
        AnalysisConfig(ClassFilters(), TimeoutSetting(7.seconds), 1, since, exclusions = parseExclusions(exclusions)),
        sources = FakeSources(sources),
    ).run()

    @Test
    fun `a file marked @Generated loses all its mutants and other files keep theirs`() {
        val report =
            run(
                mapOf(
                    "a.Foo" to listOf(IMPORT, "@Generated", "class Foo", "a + b"),
                    "a.Bar" to listOf("class Bar", "a + b"),
                ),
                listOf(site(4), site(3), site(4, "a.Bar")),
            )

        assertEquals(listOf("a.Bar"), report.results.map { it.mutant.className })
        assertEquals(listOf(4, 3), report.ignored.map { it.mutant.line })
        assertEquals(listOf(IgnoreSource.GENERATED_SOURCE), report.ignored.map { it.source }.distinct())
        assertEquals("source marked @Generated", report.ignored.first().reason)
        assertEquals(1, report.results.size)
    }

    @Test
    fun `a bare annotation counts with an import of one of the three, a qualified one always does`() {
        val bare =
            listOf(
                "@Generated class Foo",
                "@Generated(\"ksp\") class Foo",
                "@file:Generated",
                "class Foo { @Generated fun m() {} }",
            )
        val imports =
            listOf(
                "javax.annotation.processing.Generated",
                "jakarta.annotation.Generated",
                "javax.annotation.Generated",
                "javax.annotation.*",
                "javax.annotation.processing.*",
            )
        val qualified =
            listOf(
                "@javax.annotation.processing.Generated(\"x\") class Foo",
                "@jakarta.annotation.Generated class Foo",
                "@file:javax.annotation.Generated",
            )
        imports.forEach { import -> bare.forEach { assertIgnored(listOf("import $import", it), "$import $it") } }
        assertIgnored(listOf("import javax.annotation.Generated;", "@Generated"), "Java import")
        qualified.forEach { assertIgnored(listOf(it), it) }
    }

    @Test
    fun `a user's own Generated annotation, with no import of the three, does not mark the file`() {
        val own = listOf("annotation class Generated", "@Generated fun m() {}")
        val others =
            listOf(
                "import com.acme.Generated",
                "import javax.annotation.Generated as G",
                "import javax.annotation.Nullable",
                "// import javax.annotation.Generated",
            )

        (listOf(own) + others.map { own + it }).forEach { lines ->
            val report = run(mapOf("a.Foo" to lines), listOf(site(2)))

            assertEquals(1, report.results.size, lines.toString())
            assertTrue(report.ignored.isEmpty(), lines.toString())
        }
    }

    private fun assertIgnored(
        lines: List<String>,
        message: String,
    ) {
        val report = run(mapOf("a.Foo" to lines), listOf(site(lines.size)))

        assertTrue(report.results.isEmpty(), message)
        assertEquals(1, report.ignored.size, message)
    }

    @Test
    fun `a mention in a comment or a string, or another annotation, does not mark the file`() {
        val mentions =
            listOf(
                "// @Generated",
                "val a = 1 // @Generated(\"x\")",
                "/* @Generated */ class Foo",
                "val s = \"@Generated\"",
                "val s = \"\"\"@Generated\"\"\"",
                "val c = '@'",
                "@GeneratedBy class Foo",
                "@Generated.Marker class Foo",
                "@com.acme.Generated class Foo",
                "val x = user@Generated",
                "val s = \"say \\\"hi\\\" @Generated\"",
            )
        mentions.forEach { line ->
            val report = run(mapOf("a.Foo" to listOf(IMPORT, line)), listOf(site(2)))

            assertEquals(1, report.results.size, line)
            assertTrue(report.ignored.isEmpty(), line)
        }
    }

    @Test
    fun `an annotation after a block comment or a multi-line raw string is still read`() {
        val text = listOf(IMPORT, "/* one", "two */", "val s = \"\"\"", "@Generated", "\"\"\"", "@Generated class Foo")
        val report = run(mapOf("a.Foo" to text), listOf(site(7)))

        assertEquals(1, report.ignored.size)
    }

    @Test
    fun `a mutant a comment or an exclusion row ignores counts once, as the first of them`() {
        val lines = listOf(IMPORT, "@Generated", "a + b // mutkt:ignore(arithmetic: why)", "a - b", "a * b")
        val report = run(mapOf("a.Foo" to lines), listOf(site(3), site(4), site(5)), "a.Foo | m | * | 4 | filed")

        assertEquals(
            listOf(IgnoreSource.COMMENT, IgnoreSource.EXCLUSION_FILE, IgnoreSource.GENERATED_SOURCE),
            report.ignored.sortedBy { it.mutant.line }.map { it.source },
        )
        assertEquals(
            listOf("why", "filed"),
            report.ignored
                .sortedBy { it.mutant.line }
                .take(2)
                .map { it.reason },
        )
    }

    @Test
    fun `a very long literal, an unterminated string and an unterminated comment are scanned fast and without error`() {
        val long = "x".repeat(100_000)
        val texts =
            listOf(
                listOf(IMPORT, "val s = \"$long\"", "val c = '$long'", "@Generated"),
                listOf(IMPORT, "val s = \"\"\"$long\"\"\"", "@Generated"),
                listOf(IMPORT, "val s = \"$long", "@Generated"),
                listOf(IMPORT, "val s = \"\"\"$long", "@Generated"),
                listOf(IMPORT, "@Generated", "/* $long"),
            )
        val started = System.nanoTime()
        val ignored = texts.map { run(mapOf("a.Foo" to it), listOf(site(2))).ignored.size }

        assertEquals(listOf(1, 1, 1, 0, 1), ignored)
        assertTrue(System.nanoTime() - started < 5_000_000_000L, "scanning took too long")
    }

    @Test
    fun `with since, an unchanged class is not read and its mutants are not counted`() {
        val sources = mapOf("a.Foo" to listOf(IMPORT, "@Generated"), "a.Bar" to listOf(IMPORT, "@Generated"))
        val report =
            run(
                sources,
                listOf(site(1), site(1, "a.Bar")),
                since =
                    ChangeScope("origin/main") { _, f ->
                        f ==
                            "Foo.kt"
                    },
            )

        assertEquals(listOf("a.Foo"), report.ignored.map { it.mutant.className })
        assertTrue(report.results.isEmpty())
    }

    private companion object {
        const val IMPORT = "import javax.annotation.processing.Generated"
    }
}
