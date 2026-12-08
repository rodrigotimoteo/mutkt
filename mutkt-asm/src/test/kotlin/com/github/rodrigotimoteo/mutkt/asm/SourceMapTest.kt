package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class SourceMapTest {
    private val source =
        """
        import kotlinx.coroutines.flow.Flow
        import kotlinx.coroutines.flow.filter
        import kotlinx.coroutines.flow.map

        fun plusOne(f: Flow<Int>): Flow<Int> =
            f
                .map { it + 1 }
                .filter { it > 0 }
        """.trimIndent()
    private val classes = compileKotlin(source, inheritClassPath = true)
    private val files = classes.map { (name, bytes) -> ClassFile(name, bytes) }
    private val mutants = AsmMutantGenerator(::error, ::systemClass).discover(files, files)
    private val mapCopy = parse(classes.getValue("SourceKt\$plusOne\$\$inlined\$map\$1\$2"))
    private val inlined = mutants.filter { "\$\$inlined\$" in it.className }

    private fun systemClass(internalName: String) =
        ClassLoader.getSystemResourceAsStream("$internalName.class")?.use { it.readBytes() }

    private fun lineOf(text: String) = source.lines().indexOfFirst { text in it } + 1

    @Test
    fun `a user lambda inlined into a library copy is at its own line`() {
        val iadd = mutants.single { it.description == "iadd -> isub" }

        assertEquals("Source.kt" to lineOf("it + 1"), iadd.sourceFile to iadd.line)
    }

    @Test
    fun `the library plumbing of a regenerated flow class has no sites`() {
        // The collect/emit code and the unboxing come from Emitters.kt and Transform.kt.
        assertEquals(emptyList<Mutant>(), inlined.filter { it.methodName == "collect" })
        assertEquals(setOf("Source.kt"), inlined.mapTo(mutableSetOf()) { it.sourceFile })
        assertEquals(setOf(lineOf("it + 1"), lineOf("it > 0")), inlined.mapTo(mutableSetOf()) { it.line })
    }

    @Test
    fun `a library line of a regenerated class has no position`() {
        // Output lines 1 to 216 are the library's own copy (Emitters.kt).
        assertNull(SourceMap(mapCopy).position(1))
    }

    @Test
    fun `a site without a mapped line in a regenerated class has neither file nor line`() {
        assertEquals(SourcePosition(null, null), SourceMap(mapCopy).position(null))
        assertEquals(SourcePosition(null, null), SourceMap(mapCopy).position(10_000))
    }

    @Test
    fun `the caller keeps its own lines and drops the bodies it inlined from the library`() {
        val caller = SourceMap(parse(classes.getValue("SourceKt")))

        assertEquals(SourcePosition("Source.kt", lineOf("it + 1")), caller.position(lineOf("it + 1")))
        assertEquals(SourcePosition("Source.kt", null), caller.position(null))
        // The first output line past the file is the inlined body of map (Transform.kt).
        assertNull(caller.position(source.lines().size + 1))
    }

    @Test
    fun `a class without a map keeps its SourceFile and lines`() {
        val plain = parse(classes.getValue("SourceKt\$plusOne\$\$inlined\$map\$1\$2")).also { it.sourceDebug = null }

        assertEquals(SourcePosition("Emitters.kt", 218), SourceMap(plain).position(218))
    }

    private fun withSmap(
        vararg lines: String,
        isProjectClass: (String) -> Boolean = { false },
    ) = SourceMap(
        parse(classes.getValue("SourceKt")).also { it.sourceDebug = lines.joinToString("\n") },
        isProjectClass,
    )

    @Test
    fun `a call without a line number leaves the inlined body without a line`() {
        // kotlinc 2.1 to 2.4.0 output (2.4.21, the fixtures' compiler, differs) for a @JvmOverloads inline fun at
        // lines 3 to 5 that calls an inline function of Step.kt: its overload has no line numbers, so the KotlinDebug
        // stratum gives the calls inlined there the line -1.
        val map =
            withSmap(
                "SMAP",
                "Source.kt",
                "Kotlin",
                "*S Kotlin",
                "*F",
                "+ 1 Source.kt",
                "SourceKt",
                "+ 2 Step.kt",
                "StepKt",
                "*L",
                "1#1,7:1",
                "3#1,2:11",
                "5#1:16",
                "2#2,3:8",
                "2#2,3:13",
                "*S KotlinDebug",
                "*F",
                "+ 1 Source.kt",
                "SourceKt",
                "*L",
                "-1#1:11,2",
                "-1#1:16",
                "4#1:8,3",
                "-1#1:13,3",
                "*E",
                isProjectClass = { it == "StepKt" },
            )

        assertEquals(SourcePosition("Source.kt", 3), map.position(11))
        assertEquals(SourcePosition("Source.kt", 4), map.position(8))
        assertEquals(SourcePosition("Source.kt", null), map.position(13))
        assertEquals(SourcePosition("Source.kt", null), map.position(15))
    }

    @Test
    fun `every JSR-045 file and line form is read`() {
        // kotlinc writes only "+ id name / path" and "in#file,count:out"; the other forms come from other tools.
        val map =
            withSmap(
                "SMAP",
                "Source.kt",
                "Kotlin",
                "*S Kotlin",
                "*F",
                "1 Source.kt",
                "+ 2 Lib.kt",
                "lib/LibKt",
                "*L",
                "1#1,5:1",
                "10,2:6,3",
                "40#2:20",
                "41:21",
                "3#1:30",
                "4:31",
                "*E",
            )

        assertEquals(SourcePosition("Source.kt", 3), map.position(3))
        assertEquals(SourcePosition("Source.kt", 10), map.position(8))
        assertEquals(SourcePosition("Source.kt", 11), map.position(9))
        assertEquals(SourcePosition("Source.kt", null), map.position(12))
        assertNull(map.position(21))
        assertEquals(SourcePosition("Source.kt", 4), map.position(31))
    }

    @Test
    fun `an unreadable line fails naming the class`() {
        val error =
            assertThrows<IllegalArgumentException> {
                withSmap(
                    "SMAP",
                    "Source.kt",
                    "Kotlin",
                    "*S Kotlin",
                    "*F",
                    "+ 1 Source.kt",
                    "SourceKt",
                    "*L",
                    "1-5",
                    "*E",
                )
            }

        assertEquals("Unreadable SMAP line '1-5' in class SourceKt", error.message)
    }
}
