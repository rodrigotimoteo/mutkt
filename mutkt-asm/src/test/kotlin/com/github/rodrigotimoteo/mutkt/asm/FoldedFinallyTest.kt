package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.asm.operators.VoidMethodCallsOperator
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import com.github.rodrigotimoteo.mutkt.testing.loadAndInvoke
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

// kotlinc folds a condition it knows on one path, so the copies of these finally bodies differ.
private val SOURCE =
    """
    var out = ""
    fun log(s: String) { out += s }
    fun work(a: Int) { if (a < 0) error("w") }

    fun two(a: Int): Int {
        var changed = false
        try {
            work(a)
            if (a > 5) return a + 100
            changed = true
            return a + 200
        } finally {
            if (changed) log("1") else log("2")
        }
    }

    fun loop(a: Int) {
        var seen = false
        for (i in 0..a) {
            try {
                if (i == 1) continue
                if (i == 3) break
                seen = true
            } finally {
                if (seen) log("seen") else log("unseen")
            }
        }
    }

    fun branches(a: Int, m: String) {
        var done = false
        try {
            work(a)
            done = true
        } finally {
            if (done) log(m) else log(m + "!")
        }
    }

    fun probe(a: Int): String { out = ""; try { branches(a, "m") } catch (e: IllegalStateException) { }; return out }
    """.trimIndent()

class FoldedFinallyTest {
    private val classes = compileKotlin(SOURCE)
    private val hierarchy: Hierarchy = { type -> classes[type.replace('/', '.')] }
    private val bytes = classes.getValue("SourceKt")

    private fun logRemovals(method: String) =
        discover(bytes, VoidMethodCallsOperator)
            .filter { it.methodName == method && it.description.endsWith(".log") }

    // Merging copies that differ could join two different calls into one mutant, which only has to be killed once.
    @Test
    fun `every call of a finally body with differing copies is its own mutant`() {
        assertEquals(listOf(4, 7, 2), listOf("two", "loop", "branches").map { logRemovals(it).size })
    }

    @Test
    fun `the calls of two branches are removed one at a time`() {
        val results =
            logRemovals("branches").map { site ->
                val mutant = classes + ("SourceKt" to mutate(bytes, VoidMethodCallsOperator, site, hierarchy))
                listOf(0, -1).map { loadAndInvoke(mutant, "SourceKt", "probe", it) }
            }

        assertEquals(listOf(listOf("", "m!"), listOf("m", "")), results)
    }
}
