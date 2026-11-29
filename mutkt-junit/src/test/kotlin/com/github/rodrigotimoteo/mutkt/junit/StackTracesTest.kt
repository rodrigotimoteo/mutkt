package com.github.rodrigotimoteo.mutkt.junit

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class StackTracesTest {
    private fun frames(count: Int) = Array(count) { StackTraceElement("a.B", "m$it", "B.kt", it + 1) }

    @Test
    fun `a trace has the throwable, its frames and its causes, as printStackTrace`() {
        val root = IllegalArgumentException("root").apply { stackTrace = frames(1) }
        val top = IllegalStateException("top", root).apply { stackTrace = frames(2) }
        assertEquals(
            "java.lang.IllegalStateException: top\n\tat a.B.m0(B.kt:1)\n\tat a.B.m1(B.kt:2)\n" +
                "Caused by: java.lang.IllegalArgumentException: root\n\tat a.B.m0(B.kt:1)",
            top.boundedTrace(),
        )
    }

    @Test
    fun `frames are capped per throwable`() {
        val trace = RuntimeException("deep").apply { stackTrace = frames(100) }.boundedTrace()
        assertTrue("\tat a.B.m39(B.kt:40)\n\t... 60 frames omitted" in trace, trace)
        assertTrue("m40(" !in trace, trace)
    }

    @Test
    fun `suppressed throwables follow the frames of the one that holds them, indented`() {
        val closing = IllegalStateException("close").apply { stackTrace = frames(41) }
        val top = RuntimeException("top").apply { stackTrace = frames(1) }
        top.addSuppressed(closing)
        val trace = top.boundedTrace()
        assertTrue(
            trace.startsWith(
                "java.lang.RuntimeException: top\n\tat a.B.m0(B.kt:1)\n" +
                    "\tSuppressed: java.lang.IllegalStateException: close\n\t\tat a.B.m0(B.kt:1)\n",
            ),
            trace,
        )
        assertTrue(trace.endsWith("\t\tat a.B.m39(B.kt:40)\n\t\t... 1 frames omitted"), trace)
    }

    @Test
    fun `a cause loop ends at the first repeat`() {
        val first = RuntimeException("first")
        val second = RuntimeException("second", first)
        first.initCause(second)
        val headers = second.boundedTrace().lines().filterNot { it.startsWith("\t") }
        assertEquals(
            listOf("java.lang.RuntimeException: second", "Caused by: java.lang.RuntimeException: first"),
            headers,
        )
    }

    @Test
    fun `the whole trace is capped`() {
        val trace = RuntimeException("x".repeat(20_000)).boundedTrace()
        assertEquals(8_000, trace.length)
        assertTrue(trace.endsWith("…"), trace.takeLast(10))
    }
}
