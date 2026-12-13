package com.github.rodrigotimoteo.mutkt.report

import com.github.rodrigotimoteo.mutkt.application.port.SourceLookup
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantId
import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus.KILLED
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus.SURVIVED
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import com.github.rodrigotimoteo.mutkt.testing.FakeSourceLookup
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class FileSurvivorsTest {
    private val keys = reportKeys(FakeSourceLookup())

    @Test
    fun `a file outside its package directory is named where it is, as in the HTML report`() {
        val moved =
            object : SourceLookup by FakeSourceLookup() {
                override fun relativePath(
                    className: String,
                    sourceFile: String?,
                ) = "Mesh.kt"
            }

        val groups = survivorsByFile(listOf(result(SURVIVED, "com.acme.Mesh", "Mesh.kt", 1)), reportKeys(moved))

        assertEquals(listOf("Mesh.kt"), groups.map { it.file })
    }

    private fun result(
        status: MutantStatus,
        className: String,
        sourceFile: String?,
        line: Int?,
    ): MutantResult {
        val op = OperatorId("arithmetic")
        val id = MutantId(op, className, "m", "()V", 0)
        return MutantResult(Mutant(id, op, className, "m", "()V", line, "d", sourceFile), status)
    }

    @Test
    fun `only survivors are grouped by file, the file with the most first, ties by name`() {
        val groups =
            survivorsByFile(
                listOf(
                    result(SURVIVED, "a.b.One", "One.kt", 1),
                    result(SURVIVED, "a.b.Two", "Two.kt", 9),
                    result(SURVIVED, "a.b.Two\$Inner", "Two.kt", 3),
                    result(SURVIVED, "a.Zed", "Zed.kt", 1),
                    result(KILLED, "a.Dead", "Dead.kt", 1),
                ),
                keys,
            )

        assertEquals(listOf("a/b/Two.kt", "a/Zed.kt", "a/b/One.kt"), groups.map { it.file })
        assertEquals(listOf(3, 9), groups.first().survivors.map { it.mutant.line })
    }

    @Test
    fun `a class without a source file is named by its class name and a line-less survivor comes last`() {
        val groups =
            survivorsByFile(
                listOf(result(SURVIVED, "Top", null, null), result(SURVIVED, "Top", null, 4)),
                keys,
            ).single()

        assertEquals("Top", groups.file)
        assertEquals(listOf(4, null), groups.survivors.map { it.mutant.line })
    }
}
