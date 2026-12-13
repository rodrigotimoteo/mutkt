package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.asm.operators.ArithmeticOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.ConditionalsBoundaryOperator
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class InlineSuppressionTest {
    private fun compile(source: String) =
        compileKotlin("import com.github.rodrigotimoteo.mutkt.annotations.SuppressMutations\n$source", true)

    private fun discover(
        classes: Map<String, ByteArray>,
        target: (String) -> Boolean = { true },
    ): List<Mutant> {
        val files = classes.map { (name, bytes) -> ClassFile(name, bytes) }
        return AsmMutantGenerator(listOf(ArithmeticOperator, ConditionalsBoundaryOperator), ::error) { null }
            .discover(files, files.filter { target(it.name) })
    }

    private fun mutants(source: String): List<String> = discover(compile(source)).map { it.summary() }.sorted()

    private fun Mutant.summary() = "$methodName ${operator.value}"

    @Test
    fun `suppressing an inline function reaches its copies and leaves the caller's own code`() {
        val found =
            mutants(
                """
                @SuppressMutations
                inline fun quiet(a: Int): Int = a + 1
                fun caller(a: Int): Int = quiet(a) * 2
                """.trimIndent(),
            )

        assertEquals(listOf("caller arithmetic"), found)
    }

    @Test
    fun `an operator suppressed on an inline function or its object keeps the others`() {
        val found =
            mutants(
                """
                @SuppressMutations(["arithmetic"])
                object Lib { inline fun f(a: Int): Int = if (a > 1) a + 1 else 0 }
                @SuppressMutations(["conditionals-boundary"])
                inline fun g(a: Int): Int = if (a > 1) a + 1 else 0
                fun viaObject(a: Int): Int = Lib.f(a)
                fun viaTopLevel(a: Int): Int = g(a)
                """.trimIndent(),
            )

        assertEquals(listOf("viaObject conditionals-boundary", "viaTopLevel arithmetic"), found)
    }

    @Test
    fun `a suppressed reified inline function has no mutant in its copies`() {
        val found =
            mutants(
                """
                @SuppressMutations
                inline fun <reified T> size(a: Int): Int = if (T::class == Int::class) a + 1 else a
                fun caller(a: Int): Int = size<Int>(a)
                """.trimIndent(),
            )

        assertEquals(emptyList<String>(), found)
    }

    @Test
    fun `an unknown operator on an inline function of an excluded class is ignored and the known ones apply`() {
        val classes =
            compile(
                """
                object Lib {
                    @SuppressMutations(["nope", "arithmetic"])
                    inline fun f(a: Int): Int = if (a > 1) a + 1 else 0
                }
                fun caller(a: Int): Int = Lib.f(a)
                """.trimIndent(),
            )

        val found = discover(classes) { it == "SourceKt" }.map { it.summary() }

        assertEquals(listOf("caller conditionals-boundary"), found)
    }

    @Test
    fun `a lambda the caller passes to a suppressed inline function keeps its mutants`() {
        val found =
            discover(
                compile(
                    """
                    @SuppressMutations
                    inline fun apply(a: Int, f: (Int) -> Int): Int = f(a) + 1
                    fun caller(a: Int): Int = apply(a) { it * 3 }
                    """.trimIndent(),
                ),
            )

        assertEquals(listOf("caller arithmetic"), found.map { it.summary() })
        assertTrue("imul" in found.single().description, found.single().description)
    }

    @Test
    fun `a copy in a class without a local variable table is neither grouped nor suppressed`() {
        val classes =
            compile(
                """
                @SuppressMutations
                inline fun quiet(a: Int): Int = a + 1
                fun caller(a: Int): Int = quiet(a)
                """.trimIndent(),
            ).mapValues { (_, bytes) ->
                parse(bytes).also { node -> node.methods.forEach { it.localVariables = null } }.toBytes()
            }

        val found = discover(classes)

        assertEquals(listOf("caller arithmetic" to null), found.map { it.summary() to it.inlined })
    }
}
