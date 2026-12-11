package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.asm.operators.ArithmeticOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.NullReturnsOperator
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.objectweb.asm.tree.AnnotationNode
import org.objectweb.asm.tree.MethodNode

class TooLargeMutantsTest {
    private val skipped = mutableListOf<String>()

    private fun discover(
        source: String,
        vararg operators: Operator,
    ): List<Pair<String, String>> {
        val files = compileKotlin(source).map { (name, bytes) -> ClassFile(name, bytes) }
        val generator = AsmMutantGenerator(operators.toList(), skipped::add) { null }
        return generator.discover(files, files).map {
            generator.materialize(it)
            it.operator.value to it.methodName
        }
    }

    @Test
    fun `a mutant that outgrows the method size limit is the only one dropped`() {
        // big compiles to exactly 65535 bytes, the limit, so returning null (2 bytes more) cannot be written.
        val source =
            """
            fun big(a: String): String? {
                var d = 0.0
                var n = a.length
                n = n + n
            ${"    d = 1.5\n".repeat(16_379)}
                return a
            }

            fun small(a: String): String? = a
            """.trimIndent()

        val mutants = discover(source, NullReturnsOperator, ArithmeticOperator)

        assertEquals(
            setOf("null-returns" to "small", "arithmetic" to "big"),
            mutants.toSet(),
        )
        assertEquals(
            listOf(
                "Skipped a null-returns mutant of SourceKt: " +
                    "Method too large: SourceKt.big (Ljava/lang/String;)Ljava/lang/String;",
            ),
            skipped,
        )
    }

    @Test
    fun `a mutant that outgrows the constant pool is the only one dropped`() {
        val mutants = discover("fun small(a: String): String? = a", PoolFlood, NullReturnsOperator)

        assertEquals(listOf("null-returns" to "small"), mutants)
        assertEquals(listOf("Skipped a toy-pool-flood mutant of SourceKt: Class too large: SourceKt"), skipped)
    }

    // No shipped operator adds enough constants to a compilable class, so this one floods the pool without code.
    private object PoolFlood : Operator {
        override val id = OperatorId("toy-pool-flood")

        override fun sites(
            method: MethodNode,
            cls: ClassInfo,
        ) = NullReturnsOperator.sites(method, cls)

        override fun apply(
            method: MethodNode,
            site: Site,
        ) {
            val flood = AnnotationNode("Lflood/Flood;")
            flood.values = listOf("value", List(70_000) { "c$it" })
            method.visibleAnnotations = listOf(flood)
        }
    }
}
