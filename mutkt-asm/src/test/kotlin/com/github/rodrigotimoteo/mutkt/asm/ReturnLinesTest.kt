package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.asm.operators.EmptyReturnsOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.FalseReturnsOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.TrueReturnsOperator
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

// The marker names the line each `return` is written on; kotlinc gives these returns the line of the enclosing call.
private val SOURCE =
    """
    import java.util.concurrent.locks.ReentrantLock
    import kotlin.concurrent.withLock

    fun sync(l: Any, a: Int): Boolean {
        synchronized(l) {
            if (a > 0) return true // sync
        }
        return false // after sync
    }

    fun locked(l: ReentrantLock, a: Int): Boolean {
        l.withLock {
            if (a > 0) return true // locked
        }
        return false // after locked
    }

    fun closing(c: java.io.Closeable, a: Int): Boolean {
        c.use {
            if (a > 0) return true // closing
        }
        return false // after closing
    }

    fun nested(l: Any, m: Any, a: Int): Boolean {
        synchronized(l) {
            synchronized(m) {
                if (a > 0)
                    return true // nested
            }
        }
        return false // after nested
    }

    fun inlined(l: Any, a: String): Boolean {
        synchronized(l) {
            return a.isNotEmpty() // inlined
        }
    }

    fun finallyReturn(a: Int): Boolean {
        var seen = 0
        try {
            return a > 0 // finally return
        } finally {
            seen++
        }
    }

    fun stored(a: Int): Boolean {
        val x = if (a > 0) {
            a > 1
        } else {
            false
        }
        return x // stored
    }

    var cache: Set<String>? = null

    fun cached(l: Any, load: () -> Set<String>): Set<String> {
        synchronized(l) {
            cache?.let { return it } // cache hit
            val set = load()
            cache = set
            return set // cache miss
        }
    }
    """.trimIndent()

class ReturnLinesTest {
    private val bytes = compileKotlin(SOURCE).getValue("SourceKt")

    private fun lineOf(text: String) = SOURCE.lines().indexOfFirst { it.endsWith("// $text") } + 1

    private fun lines(method: String) =
        (discover(bytes, TrueReturnsOperator) + discover(bytes, FalseReturnsOperator))
            .filter { it.methodName == method }
            .mapNotNullTo(sortedSetOf()) { it.line }

    @Test
    fun `a return out of synchronized, withLock or use is reported on its own line`() {
        for (method in listOf("sync", "locked", "closing", "nested")) {
            val after = "after $method"
            assertEquals(sortedSetOf(lineOf(method), lineOf(after)), lines(method), method)
        }
    }

    @Test
    fun `a returned inline call keeps the line it is written on`() {
        assertEquals(sortedSetOf(lineOf("inlined")), lines("inlined"))
    }

    @Test
    fun `returns out of a let inside synchronized and of a local are reported on their own lines`() {
        val lines = discover(bytes, EmptyReturnsOperator).filter { it.methodName == "cached" }.map { it.line }

        assertEquals(listOf(lineOf("cache hit"), lineOf("cache miss")), lines)
    }

    @Test
    fun `returns with their own line number keep it`() {
        assertEquals(sortedSetOf(lineOf("finally return")), lines("finallyReturn"))
        assertEquals(sortedSetOf(lineOf("stored")), lines("stored"))
    }
}
