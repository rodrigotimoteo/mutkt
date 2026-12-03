package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.asm.operators.NegateConditionalsOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.NonVoidMethodCallsOperator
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
            fun forFind(ls: List<List<String>>, n: Int): Int {
                var r = 0
                for (l in ls) {
                    if (l.find { it.length > n } != null) r++
                }
                return r
            }
            fun forSumOf(ls: List<List<String>>, n: Int): Int {
                var r = 0
                for (l in ls) r += l.sumOf { if (it.length > n) 1 else 0 }
                return r
            }
            fun forRepeat(ls: List<String>, n: Int): Int {
                var r = 0
                for (s in ls) repeat(n) { if (it > 2) r++ }
                return r
            }
            fun ownIterator(l: List<String>, n: Int): String? {
                val i = l.iterator()
                return l.find { it.length > n }
            }
            fun viaLoop(l: List<String>, n: Int): Int {
                var r = 0
                for (s in l) {
                    s.let { if (it.length > n) r++ }
                }
                return r
            }
            """.trimIndent(),
        ).getValue("SourceKt")

    // The project's find shadows the library's in every caller of its file, so it has a file of its own.
    private val userFile =
        compileKotlin(
            """
            inline fun <T> List<T>.find(p: (T) -> Boolean): T? {
                for (e in this) if (p(e)) return e
                return null
            }
            fun userFind(l: List<String>, n: Int) = l.find { it.length > n }
            """.trimIndent(),
        ).getValue("SourceKt")

    private fun sites(
        method: String,
        bytes: ByteArray = file,
    ) = discover(bytes, NegateConditionalsOperator).filter { it.methodName == method }.map { it.line to it.description }

    @Test
    fun `a lambda inside a chain of library inline functions is the only site`() {
        listOf("viaFind", "viaFirstOrNull", "viaFirst", "viaAny", "viaFindLast", "viaArray", "viaSumOf", "viaRepeat")
            .forEach { method -> assertEquals(1, sites(method).size, method) }
    }

    @Test
    fun `a user's for around the function keeps its loop sites`() {
        // The user's hasNext test and the lambda's comparison.
        listOf("forFind", "forSumOf", "forRepeat").forEach { method ->
            assertEquals(listOf("ifeq -> ifne", "if_icmple -> if_icmpgt"), sites(method).map { it.second }, method)
        }
    }

    @Test
    fun `an iterator the caller took earlier keeps its call site`() {
        val calls = discover(file, NonVoidMethodCallsOperator).filter { it.methodName == "ownIterator" }

        assertEquals(1, calls.count { "iterator" in it.description })
        assertEquals(1, sites("ownIterator").size)
    }

    @Test
    fun `a function the project defines under the same name is not matched by name`() {
        // Its own loop header, its test of the lambda's result and the lambda's comparison.
        assertEquals(3, sites("userFind", userFile).size)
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
