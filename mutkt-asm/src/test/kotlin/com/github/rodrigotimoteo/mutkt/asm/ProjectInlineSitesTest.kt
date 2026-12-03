package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.asm.operators.ArithmeticOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.IncrementsOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.NegateConditionalsOperator
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import com.github.rodrigotimoteo.mutkt.testing.loadAndInvoke
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

// Inline functions the project declares are mutated in the copy each caller carries; library ones are not.
class ProjectInlineSitesTest {
    private val source =
        """
        inline fun <T> retry(times: Int, block: () -> T): T? {
            var n = 0
            while (n < times) {
                try { return block() } catch (e: Exception) { n++ }
            }
            return null
        }
        inline fun clampTo(x: Int, max: Int): Int = if (x > max) max else x
        inline fun List<Int>.filterUpTo(n: Int): List<Int> = if (n > 0) filter { it <= n } else this
        inline fun <reified T> pick(x: Any): T? = if (x is T) x else null
        inline fun orphan(x: Int): Int = if (x > 0) x else -x
        fun safeDiv(x: Int): Int? = retry(2) { 10 / x }
        fun clamped(x: Int): Int = clampTo(x, 5) + clampTo(x + 1, 7)
        fun capped(l: List<Int>, n: Int): List<Int> = l.filterUpTo(n)
        fun mapped(l: List<Int>): List<Int> = l.map { it + 1 }.filter { it > 3 }
        fun picked(x: Any): String? = pick<String>(x)
        """.trimIndent()
    private val classes = compileKotlin(source)
    private val file = classes.getValue("SourceKt")

    private fun lineOf(text: String) = source.lines().indexOfFirst { text in it } + 1

    private fun sites(
        method: String,
        op: Operator = NegateConditionalsOperator,
    ) = discover(file, op).filter { it.methodName == method }

    private fun invoke(
        method: String,
        site: Found,
        op: Operator,
        vararg args: Any?,
    ) = loadAndInvoke(classes + ("SourceKt" to mutate(file, op, site, { null })), "SourceKt", method, *args)

    @Test
    fun `each copy of a project inline function has its own sites at the function's line`() {
        val clamp = lineOf("inline fun clampTo")

        assertEquals(listOf(clamp, clamp), sites("clamped").map { it.line })
        assertEquals(listOf(0, 1), sites("clamped").map { it.ordinal })
        assertEquals(setOf("Source.kt"), sites("clamped").map { it.sourceFile }.toSet())
        // The test n > 0 of the function and the lambda's comparison, both from its line.
        assertEquals(
            listOf(lineOf("inline fun List") to "ifle -> ifgt", lineOf("inline fun List") to "if_icmpgt -> if_icmple"),
            sites("capped").map { it.line to it.description },
        )
    }

    @Test
    fun `a copy of a function with a try and catch has its loop, its catch and the lambda of the caller`() {
        assertEquals(lineOf("while (n < times)"), sites("safeDiv").single().line)
        assertEquals(lineOf("catch (e: Exception)"), sites("safeDiv", IncrementsOperator).single().line)
        assertEquals(lineOf("fun safeDiv"), sites("safeDiv", ArithmeticOperator).single().line)
    }

    @Test
    fun `library inline bodies have no site, only the lambdas passed to them`() {
        val lines =
            Operators.all
                .flatMap { discover(file, it) }
                .filter { it.methodName == "mapped" }
                .map { it.line }

        assertEquals(setOf(lineOf("fun mapped")), lines.toSet())
        assertEquals(listOf(lineOf("fun mapped")), sites("mapped").map { it.line })
    }

    @Test
    fun `the inline function itself is not mutated, and one without a caller has no mutant at all`() {
        val own = setOf("retry", "clampTo", "filterUpTo", "pick", "orphan")
        val found = Operators.all.flatMap { discover(file, it) }

        assertEquals(emptyList<Found>(), found.filter { it.methodName in own })
        assertEquals(emptyList<Found>(), found.filter { it.line == lineOf("inline fun orphan") })
    }

    @Test
    fun `a mutant of one copy changes only that copy`() {
        val (first, second) = sites("clamped")

        assertEquals(7, loadAndInvoke(classes, "SourceKt", "clamped", 3))
        // clampTo(3, 5) = 3 becomes 5; clampTo(4, 7) = 4 becomes 7.
        assertEquals(9, invoke("clamped", first, NegateConditionalsOperator, 3))
        assertEquals(10, invoke("clamped", second, NegateConditionalsOperator, 3))
    }

    @Test
    fun `negating the loop test of the copy of a retry changes its result`() {
        assertEquals(5, loadAndInvoke(classes, "SourceKt", "safeDiv", 2))
        assertEquals(null, invoke("safeDiv", sites("safeDiv").single(), NegateConditionalsOperator, 2))
    }

    @Test
    fun `a reified inline function is mutated in the caller and the class still loads`() {
        val site = sites("picked").single()

        assertEquals(lineOf("inline fun <reified"), site.line)
        assertEquals("a", loadAndInvoke(classes, "SourceKt", "picked", "a"))
        assertEquals(null, invoke("picked", site, NegateConditionalsOperator, "a"))
    }

    @Test
    fun `a function declared in another file of the project is reported at its call in the caller's file`(
        @TempDir dir: Path,
    ) {
        val lib =
            compileKotlin(
                "package p\nobject Lib {\n    inline fun clampTo(x: Int, max: Int): Int = if (x > max) max else x\n}",
                fileName = "Util.kt",
            )
        lib.forEach { (name, bytes) ->
            Files.write(
                dir.resolve(name.replace('.', '/') + ".class").also { Files.createDirectories(it.parent) },
                bytes,
            )
        }
        val caller =
            compileKotlin(
                "package q\nimport p.Lib\n\nfun clamped(x: Int): Int = Lib.clampTo(x, 5) + 1",
                fileName = "Caller.kt",
                classpath = listOf(dir),
            )
        val generator = generator()
        val mutants =
            generator
                .discover(lib.files() + caller.files(), caller.files())
                .filter { it.operator == NegateConditionalsOperator.id }

        assertEquals(listOf("q.CallerKt"), mutants.map { it.className })
        // The call, in the file the class is compiled from: a path built from the caller's package finds it.
        assertEquals(listOf("Caller.kt" to 4), mutants.map { it.sourceFile to it.line })
        assertEquals("Caller.kt", generator.sourceFile(caller.files().single()))
        assertEquals(4, loadAndInvoke(lib + caller, "q.CallerKt", "clamped", 3))
        // clampTo(3, 5) = 3 becomes 5.
        assertEquals(
            6,
            loadAndInvoke(lib + ("q.CallerKt" to generator.materialize(mutants.single())), "q.CallerKt", "clamped", 3),
        )
    }

    @Test
    fun `a function of a class the run does not analyse is a library's, its copy has no site`(
        @TempDir dir: Path,
    ) {
        val lib =
            compileKotlin(
                "package p\nobject Lib {\n    inline fun clampTo(x: Int, max: Int): Int = if (x > max) max else x\n}",
                fileName = "Util.kt",
            )
        lib.forEach { (name, bytes) ->
            Files.write(
                dir.resolve(name.replace('.', '/') + ".class").also { Files.createDirectories(it.parent) },
                bytes,
            )
        }
        val caller =
            compileKotlin(
                "package q\nimport p.Lib\n\nfun clamped(x: Int): Int = Lib.clampTo(x, 5) + 1",
                fileName = "Caller.kt",
                classpath = listOf(dir),
            )

        val mutants = generator().discover(caller.files(), caller.files())

        assertEquals(emptyList<Any>(), mutants.filter { it.operator == NegateConditionalsOperator.id })
    }

    private fun generator() =
        AsmMutantGenerator(
            ::error,
        ) { name -> ClassLoader.getSystemResourceAsStream("$name.class")?.use { it.readBytes() } }

    private fun Map<String, ByteArray>.files() = map { ClassFile(it.key, it.value) }
}
