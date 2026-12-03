package com.github.rodrigotimoteo.mutkt.report

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.github.rodrigotimoteo.mutkt.application.port.SourceLookup
import com.github.rodrigotimoteo.mutkt.domain.DeadlineCap
import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.time.Duration.Companion.seconds

class StrykerReportWriterTest {
    @TempDir
    lateinit var dir: Path

    private fun render(report: MutationReport): String =
        StringBuilder()
            .also {
                StrykerReportWriter(it, StringBuilder(), FileSourceLookup(listOf(dir))).write(report)
            }.toString()

    @Test
    fun `the fixture report matches the golden file`() {
        val golden = StrykerReportWriterTest::class.java.getResource("/golden/report.json")!!.readText()

        assertEquals(golden, render(fixtureReport(dir)))
    }

    @Test
    fun `a file whose analysed classes have no mutant is listed once, with its source and no mutants`() {
        val files = ObjectMapper().readTree(render(fixtureReport(dir))).get("files")

        assertEquals(
            listOf("demo/Bare.kt", "demo/Calc.kt", "demo/Other", "demo/Shapes.kt"),
            files.fieldNames().asSequence().toList(),
        )
        val shapes = files.get("demo/Shapes.kt")
        assertEquals(0, shapes.get("mutants").size())
        assertTrue(shapes.get("source").asText().startsWith("package demo\n\nclass Square"), shapes.toString())
        assertEquals(7, files.get("demo/Calc.kt").get("mutants").size() + files.get("demo/Other").get("mutants").size())
    }

    @Test
    fun `the fixture report validates against the published schema`() {
        assertEquals(emptyList<String>(), SchemaValidator(schemaText()).validate(render(fixtureReport(dir))))
    }

    @Test
    fun `a timeout's reason, the deadline it ran under, is its statusReason`() {
        val mutants = ObjectMapper().readTree(render(fixtureReport(dir))).get("files").flatMap { it.get("mutants") }
        assertEquals(
            listOf("Timed out after 12.0 s (4x covering tests + 4 s)"),
            mutants.filter { it.get("status").asText() == "Timeout" }.map { it.get("statusReason").asText() },
        )
    }

    @Test
    fun `an empty report validates and has no files`() {
        val json = render(MutationReport(emptyList()))

        assertEquals(emptyList<String>(), SchemaValidator(schemaText()).validate(json))
        assertEquals(0, ObjectMapper().readTree(json).get("files").size())
    }

    @Test
    fun `the config counts each status, so kills and timeouts are seen apart`() {
        val config = ObjectMapper().readTree(render(MutationReport(emptyList()))).get("config")
        val keys = listOf("killed", "timedOut", "survived", "noCoverage", "error")
        assertEquals(keys, config.fieldNames().asSequence().toList())
        assertTrue(keys.all { config.get(it).asInt() == 0 }, config.toString())
    }

    @Test
    fun `a capped deadline is named in the config next to the cap omission and still validates`() {
        val cap = DeadlineCap(60.seconds, 20.seconds, 84.seconds)
        val json = render(fixtureReport(dir).copy(deadlineCap = cap))

        assertEquals(emptyList<String>(), SchemaValidator(schemaText()).validate(json))
        assertEquals(
            mapOf(
                "killed" to 1,
                "timedOut" to 1,
                "survived" to 3,
                "noCoverage" to 1,
                "error" to 1,
                "omittedByCap" to 2,
                "deadlineCappedAtMs" to 60_000,
                "baselineMs" to 20_000,
                "suggestedTimeoutMs" to 84_000,
            ),
            ObjectMapper().readValue(json, Map::class.java)["config"],
        )
    }

    @Test
    fun `the sites skipped are counted in the config, log-only under its own key too`() {
        val json = render(fixtureReport(dir).copy(skipped = mapOf("log-only" to 7, "SAM wrappers" to 3)))

        assertEquals(emptyList<String>(), SchemaValidator(schemaText()).validate(json))
        val config = ObjectMapper().readValue(json, Map::class.java)["config"] as Map<*, *>
        assertEquals(7, config["logOnlySkipped"])
        assertEquals(mapOf("log-only" to 7, "SAM wrappers" to 3), config["skipped"])
    }

    @Test
    fun `results reused from history are counted in the config and still validate`() {
        val fixture = fixtureReport(dir)
        val report = fixture.copy(results = fixture.results.mapIndexed { i, result -> result.copy(reused = i < 2) })
        val json = render(report)

        assertEquals(emptyList<String>(), SchemaValidator(schemaText()).validate(json))
        assertEquals(
            mapOf(
                "killed" to 1,
                "timedOut" to 1,
                "survived" to 3,
                "noCoverage" to 1,
                "error" to 1,
                "omittedByCap" to 2,
                "reused" to 2,
            ),
            ObjectMapper().readValue(json, Map::class.java)["config"],
        )
    }

    @Test
    fun `coveredBy lists the covering test classes and testFiles defines each one for the viewer`() {
        val json = ObjectMapper().readTree(render(fixtureReport(dir)))
        val coveredBy =
            json.get("files").flatMap { it.get("mutants") }.associate {
                it.get("description").asText() to it.get("coveredBy")?.map(JsonNode::asText)
            }

        assertEquals(listOf("demo.MaxTest", "demo.CalcTest"), coveredBy["Replaced + with - (1 of 3 on this line)"])
        assertEquals(listOf("demo.MaxTest", "demo.CalcTest"), coveredBy["if_icmple -> if_icmpgt"])
        assertEquals(emptyList<String>(), coveredBy["Replaced return value"])
        assertEquals(null, coveredBy["Replaced + with * (2 of 3 on this line)"])
        assertEquals(
            """{"demo.CalcTest":{"tests":[{"id":"demo.CalcTest","name":"demo.CalcTest"}]},""" +
                """"demo.MaxTest":{"tests":[{"id":"demo.MaxTest","name":"demo.MaxTest"}]}}""",
            json.get("testFiles").toString(),
        )
    }

    @Test
    fun `a survivor's status reason names the change and the tests that passed, then its operator's hint`() {
        val reasons = byDescription(render(fixtureReport(dir)), "statusReason")

        assertEquals(
            "The `>` / `<=` test was negated; demo.MaxTest and demo.CalcTest still passed. " +
                "Hint: no test checks what happens on both sides of the condition.",
            reasons["if_icmple -> if_icmpgt"],
        )
        assertEquals(
            "No debug info; every test class that ran still passed. Hint: no test asserts on the computed value.",
            reasons["No debug info"],
        )
        assertEquals(
            "Killed by demo.MaxTest.sums() (assertion failed); also covered by demo.CalcTest",
            reasons["Replaced + with - (1 of 3 on this line)"],
        )
    }

    @Test
    fun `a survivor names at most three covering test classes`() {
        val fixture = fixtureReport(dir)
        val tests = listOf("a.ATest", "a.BTest", "a.CTest", "a.DTest", "a.ETest")
        val report = fixture.copy(results = fixture.results.map { it.copy(coveredBy = tests) })

        assertEquals(
            "The `>` / `<=` test was negated; a.ATest, a.BTest, a.CTest and 2 more still passed. " +
                "Hint: no test checks what happens on both sides of the condition.",
            byDescription(render(report), "statusReason")["if_icmple -> if_icmpgt"],
        )
    }

    @Test
    fun `a mutant no test reached, on a line another mutant's tests did reach, says so`() {
        val reasons = byDescription(render(fixtureReport(dir)), "statusReason")

        assertEquals(
            "No test ran the branch or call this mutant changes; other code on this line did run",
            reasons["Replaced return value"],
        )
    }

    @Test
    fun `no mutant has a replacement, which the viewer would show in place of its whole line`() {
        val replacements = byDescription(render(fixtureReport(dir)), "replacement")

        assertTrue(replacements.values.all { it == null }, replacements.toString())
    }

    @Test
    fun `mutants of one operator on one line are numbered in their description`() {
        val descriptions = byDescription(render(fixtureReport(dir)), "description").keys
        val numbered =
            listOf(
                "Replaced + with - (1 of 3 on this line)",
                "Replaced + with * (2 of 3 on this line)",
                "Replaced + with / (3 of 3 on this line)",
                "if_icmple -> if_icmpgt",
            )

        assertTrue(descriptions.containsAll(numbered), descriptions.toString())
    }

    @Test
    fun `mutants without a line are not numbered, since they have no line to count on`() {
        val fixture = fixtureReport(dir)
        val lineless = fixture.results.filter { it.mutant.line == null }.map { it.mutant }
        val twin = lineless.single().let { it.copy(id = it.id.copy(ordinal = 1)) }
        val report = fixture.copy(results = fixture.results + MutantResult(twin, MutantStatus.SURVIVED))
        val descriptions = byDescription(render(report), "description").keys

        assertTrue("No debug info" in descriptions, descriptions.toString())
        assertTrue(descriptions.none { it.startsWith("No debug info (") }, descriptions.toString())
    }

    @Test
    fun `the config names timeoutMs and whether it is the default`() {
        val default = render(fixtureReport(dir).copy(timeout = TimeoutSetting(60.seconds, isDefault = true)))
        val set = render(fixtureReport(dir).copy(timeout = TimeoutSetting(2.seconds, isDefault = false)))

        assertEquals(emptyList<String>(), SchemaValidator(schemaText()).validate(default))
        val config = ObjectMapper().readValue(default, Map::class.java)["config"] as Map<*, *>
        assertEquals(listOf(60_000, "default"), listOf(config["timeoutMs"], config["timeoutSource"]))
        val configured = ObjectMapper().readValue(set, Map::class.java)["config"] as Map<*, *>
        assertEquals(listOf(2_000, "configured"), listOf(configured["timeoutMs"], configured["timeoutSource"]))
    }

    private fun byDescription(
        json: String,
        field: String,
    ): Map<String, String?> =
        ObjectMapper().readTree(json).get("files").flatMap { it.get("mutants") }.associate {
            it.get("description").asText() to it.get(field)?.asText()
        }

    @Test
    fun `a report without coverage has no testFiles`() {
        val report = fixtureReport(dir).let { r -> r.copy(results = r.results.map { it.copy(coveredBy = null) }) }

        assertEquals(null, ObjectMapper().readTree(render(report)).get("testFiles"))
    }

    @Test
    fun `every status maps to its schema name`() {
        val files = ObjectMapper().readTree(render(fixtureReport(dir))).get("files")
        val statuses =
            files.flatMap { it.get("mutants") }.map { it.get("status").asText() }

        assertEquals(setOf("Killed", "Survived", "Timeout", "NoCoverage", "RuntimeError"), statuses.toSet())
    }

    @Test
    fun `a missing source and a line past the end are clamped to a one-column span`() {
        val files = ObjectMapper().readTree(render(fixtureReport(dir))).get("files")

        assertEquals(
            """{"start":{"line":1,"column":1},"end":{"line":1,"column":2}}""",
            location(files, "demo/Other", "run"),
        )
        assertEquals(
            """{"start":{"line":9,"column":1},"end":{"line":9,"column":2}}""",
            location(files, "demo/Calc.kt", "gone"),
        )
    }

    @Test
    fun `every location lies inside its source and spans at least one column`() {
        val files = ObjectMapper().readTree(render(fixtureReport(dir))).get("files")

        for (file in files) {
            val lineCount =
                file
                    .get("source")
                    .asText()
                    .split('\n')
                    .size
            for (mutant in file.get("mutants")) {
                val (start, end) = mutant.get("location").let { it.get("start") to it.get("end") }
                assertTrue(start.get("line").asInt() in 1..lineCount, mutant.toString())
                assertEquals(start.get("line"), end.get("line"), mutant.toString())
                assertTrue(end.get("column").asInt() > start.get("column").asInt(), mutant.toString())
            }
        }
    }

    @Test
    fun `the document is built once for both files, reading each source once`() {
        val reads = mutableListOf<String>()
        val files = FileSourceLookup(listOf(dir))
        val counting =
            object : SourceLookup by files {
                override fun sourceText(
                    className: String,
                    sourceFile: String?,
                ): String? = files.sourceText(className, sourceFile).also { reads += className }
            }
        val json = StringBuilder()
        val html = StringBuilder()

        StrykerReportWriter(json, html, counting).write(fixtureReport(dir))

        assertEquals(listOf("demo.Calc", "demo.Other", "demo.Bare", "demo.ShapesKt"), reads)
        assertTrue(json.toString().trimEnd().replace("<", "\\" + "u003c") in html.toString())
    }

    private fun location(
        files: JsonNode,
        path: String,
        method: String,
    ): String =
        files
            .get(path)
            .get("mutants")
            .first { "#" + method + "(" in it.get("id").asText() }
            .get("location")
            .toString()

    @Test
    fun `source text with control characters and quotes survives a round trip`() {
        val report = fixtureReport(dir).let { MutationReport(it.results.take(1)) }
        val tricky = "val s = \"a\\b\"\t// " + Char(0) + Char(1) + " </script>"
        Files.writeString(dir.resolve("demo/Calc.kt"), tricky + "\n")

        val json = ObjectMapper().readTree(render(report))

        assertEquals(
            tricky,
            json
                .get("files")
                .get("demo/Calc.kt")
                .get("source")
                .asText(),
        )
    }
}
