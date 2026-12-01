package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.asm.operators.ArithmeticOperator
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

// SourceMap on file facades and next to the other inline rules, on real compiler output.
class SourceMapShapesTest {
    private val body =
        """
        import kotlinx.coroutines.flow.Flow
        import kotlinx.coroutines.flow.map

        fun plus(l: List<Int>) = l.map { it + 1 }
        fun flowPlus(f: Flow<Int>) = f.map { it + 2 }
        """.trimIndent()

    private fun arithmeticPositions(source: String) =
        compileKotlin(source, inheritClassPath = true).values.flatMap { bytes ->
            discover(bytes, ArithmeticOperator).map { it.sourceFile to it.line }
        }

    private fun expected(source: String) =
        listOf("it + 1", "it + 2").map { text -> "Source.kt" to source.lines().indexOfFirst { text in it } + 1 }

    @Test
    fun `a multifile class part keeps its own sites`() {
        val source = "@file:JvmName(\"Util\")\n@file:JvmMultifileClass\npackage p\n\n" + body

        assertEquals(expected(source).toSet(), arithmeticPositions(source).toSet())
        assertEquals(2, arithmeticPositions(source).size)
    }

    @Test
    fun `a renamed file facade keeps its own sites`() {
        val source = "@file:JvmName(\"Helpers\")\npackage p\n\n" + body

        assertEquals(expected(source).toSet(), arithmeticPositions(source).toSet())
        assertEquals(2, arithmeticPositions(source).size)
    }

    @Test
    fun `only regenerated classes lose sites to the map`(
        @TempDir dir: Path,
    ) {
        // A class, not a top-level function: compileKotlin keeps no .kotlin_module to find a file facade by. Its let
        // lambda, copied into the user's lambda of the flow copy, is left to the map: the filters keep lambda bodies.
        val other =
            compileKotlin(
                "object Lib { inline fun bump(x: Int, f: (Int) -> Int): Int = f(x).let { it + 1 } }",
                fileName = "Other.kt",
            )
        other.forEach { (name, bytes) -> Files.write(dir.resolve("$name.class"), bytes) }
        val classes =
            compileKotlin(
                body + "\nfun bumped(f: Flow<Int>) = f.map { n -> Lib.bump(n) { it * 2 } }\n",
                inheritClassPath = true,
                classpath = listOf(dir),
            )
        val changed =
            classes.filter { (_, bytes) ->
                val plain = parse(bytes).also { it.sourceDebug = null }.toBytes()
                Operators.all.any { op -> discover(bytes, op).size != discover(plain, op).size }
            }

        assertTrue(changed.isNotEmpty())
        assertEquals(emptyList<String>(), changed.keys.filterNot { "\$\$inlined\$" in it })
    }
}
