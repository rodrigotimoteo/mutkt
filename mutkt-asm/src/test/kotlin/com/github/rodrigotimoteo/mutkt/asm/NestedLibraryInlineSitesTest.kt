package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.asm.operators.NegateConditionalsOperator
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class NestedLibraryInlineSitesTest {
    private val file =
        compileKotlin(
            """
            fun viaFind(l: List<String>, n: Int) = l.find { it.length > n }
            fun viaFirstOrNull(l: List<String>, n: Int) = l.firstOrNull { it.length > n }
            fun viaFirst(l: List<String>, n: Int) = l.first { it.length > n }
            fun viaAny(l: List<String>, n: Int) = l.any { it.length > n }
            fun viaFindLast(l: List<String>, n: Int) = l.findLast { it.length > n }
            fun viaArray(a: Array<String>, n: Int) = a.find { it.length > n }
            fun viaSumOf(l: List<String>, n: Int) = l.sumOf { if (it.length > n) 1 else 0 }
            fun viaRepeat(n: Int) = repeat(n) { if (it > 2) println(it) }
            fun viaNested(l: List<String>, n: Int) = l.find { s -> s.length > n && l.any { it.length > s.length } }
            fun viaLoop(l: List<String>, n: Int): Int {
                var r = 0
                for (s in l) {
                    s.let { if (it.length > n) r++ }
                }
                return r
            }
            """.trimIndent(),
        ).getValue("SourceKt")

    private fun sites(method: String) =
        discover(file, NegateConditionalsOperator).filter { it.methodName == method }.map { it.line to it.description }

    @Test
    fun `a lambda inside a chain of library inline functions is the only site`() {
        listOf("viaFind", "viaFirstOrNull", "viaFirst", "viaAny", "viaFindLast", "viaArray", "viaSumOf", "viaRepeat")
            .forEach { method -> assertEquals(1, sites(method).size, method) }
    }

    @Test
    fun `the loop of a user's for around a scope function stays`() {
        assertEquals(2, sites("viaLoop").size)
    }

    @Test
    fun `a lambda nested in another lambda of a library chain has its own site`() {
        // The two comparisons and the && of the outer lambda; no loop header of find or any.
        assertEquals(3, sites("viaNested").size)
    }
}
