package com.github.rodrigotimoteo.mutkt.asm.filters

import com.github.rodrigotimoteo.mutkt.asm.Operator
import com.github.rodrigotimoteo.mutkt.asm.discover
import com.github.rodrigotimoteo.mutkt.asm.operators.ConditionalsBoundaryOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.NegateConditionalsOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.NonVoidMethodCallsOperator
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

// Code the project wrote with the shape of an @InlineOnly body, or the name of one, is still mutated.
class InlineOnlyIdiomsKeepTest {
    private val file =
        compileKotlin(
            """
            fun isNotEmpty(s: String): Boolean = s.length > 5
            fun callsOwn(s: String): Int { if (isNotEmpty(s)) return 1; return 2 }
            fun lengthValue(cs: CharSequence): Boolean = cs.length > 0
            fun emptyValue(c: Collection<Int>): Boolean = !c.isEmpty()
            inline fun hasText(cs: CharSequence): Boolean = cs.length > 0
            fun viaOwnInline(cs: CharSequence): Int { if (hasText(cs)) return 1; return 2 }
            fun failed(r: Result<Int>): Int { if (r.isFailure) return 1; return 2 }
            fun localResult(x: () -> Int): Int {
                val r = runCatching { x() }
                if (r.isFailure) return 1
                return 2
            }
            fun localDefault(r: Result<Int>, s: String): String {
                val d = s.trim()
                return if (r.isFailure) d else "a"
            }
            fun arrayEmpty(t: CharSequence, a: Array<String>): Array<String> {
                val u = t
                if (u.length > 0) println(u)
                return a.ifEmpty { arrayOf("x") }
            }
            fun letLength(s: CharSequence?): Boolean = s?.let { it.length > 0 } ?: false
            fun takeLength(x: CharSequence): CharSequence? = x.takeIf { it.length > 0 }
            """.trimIndent(),
        ).getValue("SourceKt")

    private val inspected: List<Operator> =
        listOf(NegateConditionalsOperator, ConditionalsBoundaryOperator, NonVoidMethodCallsOperator)

    private fun sites(method: String) =
        inspected.flatMap { op -> discover(file, op).filter { it.methodName == method }.map { it.description } }

    @Test
    fun `a project function named like a standard library one is a call the user wrote`() {
        assertEquals(
            listOf("ifeq -> ifne", "replace call with default: SourceKt.isNotEmpty"),
            sites("callsOwn"),
        )
        assertEquals(
            listOf("if_icmple -> if_icmpgt", "if_icmple -> if_icmplt", "replace call with default: String.length"),
            sites("isNotEmpty"),
        )
    }

    @Test
    fun `a hand-written length test or emptiness negation keeps its sites`() {
        assertEquals(
            listOf("ifle -> ifgt", "ifle -> iflt", "replace call with default: CharSequence.length"),
            sites("lengthValue"),
        )
        assertEquals(
            listOf("ifne -> ifeq", "replace call with default: Collection.isEmpty"),
            sites("emptyValue"),
        )
    }

    @Test
    fun `the copy of a project inline function with the same body is user code`() {
        assertEquals(
            listOf(
                "ifle -> ifgt",
                "ifeq -> ifne",
                "ifle -> iflt",
                "replace call with default: CharSequence.length",
            ),
            sites("viaOwnInline"),
        )
    }

    @Test
    fun `a Result held in a local keeps the user's if on it`() {
        assertEquals(listOf("ifeq -> ifne"), sites("localResult").filter { it.startsWith("ifeq") })
    }

    @Test
    fun `a default held in a local keeps the user's if on the Result`() {
        assertEquals(listOf("ifeq -> ifne"), sites("localDefault").filter { it.startsWith("ifeq") })
    }

    @Test
    fun `an earlier length test of the user stays when ifEmpty on an array follows`() {
        assertEquals(listOf("ifle -> ifgt", "ifle -> iflt"), sites("arrayEmpty").filter { it.startsWith("ifle") })
    }

    @Test
    fun `a comparison the user wrote as a lambda's value stays`() {
        assertEquals(listOf("ifle -> ifgt", "ifle -> iflt"), sites("letLength").filter { it.startsWith("ifle") })
        assertEquals(listOf("ifle -> ifgt", "ifle -> iflt"), sites("takeLength").filter { it.startsWith("ifle") })
    }

    @Test
    fun `a Result read by the user keeps its isFailure test`() {
        assertEquals(
            listOf("ifeq -> ifne", "replace call with default: Result.isFailure-impl"),
            sites("failed"),
        )
    }
}
