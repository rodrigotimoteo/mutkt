package com.github.rodrigotimoteo.mutkt.report

import com.fasterxml.jackson.databind.ObjectMapper
import com.github.rodrigotimoteo.mutkt.application.port.SourceLookup
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantId
import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import com.github.rodrigotimoteo.mutkt.domain.Sample
import com.github.rodrigotimoteo.mutkt.domain.SampledOutClass
import com.github.rodrigotimoteo.mutkt.domain.UnmutatedClass
import com.github.rodrigotimoteo.mutkt.testing.FakeSourceLookup
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

// A Kotlin file may sit in a directory that does not match its package (wifi-aware holds package wifiaware).
class ReportPathTest {
    @TempDir
    lateinit var root: Path

    private fun source(relative: String) {
        val file = root.resolve(relative)
        Files.createDirectories(file.parent)
        Files.writeString(file, "package com.acme.wifiaware\n")
    }

    private fun result(className: String): MutantResult {
        val op = OperatorId("arithmetic")
        val id = MutantId(op, className, "f", "()V", 0)
        return MutantResult(Mutant(id, op, className, "f", "()V", 1, "d", "Mesh.kt"), MutantStatus.SURVIVED)
    }

    private fun json(
        report: MutationReport,
        sources: SourceLookup = FileSourceLookup(listOf(root)),
    ) = StringBuilder()
        .also { StrykerReportWriter(it, StringBuilder(), sources).write(report) }
        .let { ObjectMapper().readTree(it.toString()) }

    @Test
    fun `the file key is the path of the source under its root, not the package`() {
        source("com/acme/wifi-aware/Mesh.kt")

        val files = json(MutationReport(listOf(result("com.acme.wifiaware.Mesh")))).get("files")

        assertEquals(listOf("com/acme/wifi-aware/Mesh.kt"), files.fieldNames().asSequence().toList())
    }

    @Test
    fun `classes without mutants and sampled-out mutants are keyed the same way`() {
        source("wifi/Mesh.kt")
        val report =
            MutationReport(
                emptyList(),
                unmutated = listOf(UnmutatedClass("com.acme.wifiaware.Mesh", "Mesh.kt")),
                sample = Sample(0.5, 2),
                sampledOut = listOf(SampledOutClass("com.acme.wifiaware.Peer", "Mesh.kt", 2)),
            )

        val json = json(report)

        assertEquals(
            listOf("wifi/Mesh.kt"),
            json
                .get("files")
                .fieldNames()
                .asSequence()
                .toList(),
        )
        assertEquals(
            2,
            json
                .get("config")
                .get("sampledOutByFile")
                .get("wifi/Mesh.kt")
                .asInt(),
        )
    }

    @Test
    fun `files of two roots with one relative path are keyed by their packages`() {
        source("Mesh.kt")
        source("extra/Mesh.kt")
        val sources = FileSourceLookup(listOf(root, root.resolve("extra")))

        val files = json(MutationReport(listOf(result("Mesh"), result("extra.Peer"))), sources).get("files")

        assertEquals(listOf("Mesh.kt", "extra/Mesh.kt"), files.fieldNames().asSequence().toList())
        assertEquals(1, files.get("Mesh.kt").get("mutants").size())
    }

    @Test
    fun `the key of a class and source file is looked up once`() {
        val asked = mutableListOf<String>()
        val sources =
            object : SourceLookup by FakeSourceLookup() {
                override fun relativePath(
                    className: String,
                    sourceFile: String?,
                ): String? {
                    asked += className
                    return null
                }
            }
        val report =
            MutationReport(
                listOf(result("a.Mesh"), result("a.Mesh"), result("a.Peer")),
                unmutated = listOf(UnmutatedClass("a.Mesh", "Mesh.kt")),
                sample = Sample(0.5, 1),
                sampledOut = listOf(SampledOutClass("a.Peer", "Mesh.kt", 1)),
            )

        json(report, sources)

        assertEquals(listOf("a.Mesh", "a.Peer"), asked.sorted())
    }

    @Test
    fun `a file that is not found is keyed by the package`() {
        val files = json(MutationReport(listOf(result("com.acme.wifiaware.Mesh")))).get("files")

        assertEquals(listOf("com/acme/wifiaware/Mesh.kt"), files.fieldNames().asSequence().toList())
    }
}
