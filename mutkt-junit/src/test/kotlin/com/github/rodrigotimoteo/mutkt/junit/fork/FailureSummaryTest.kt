package com.github.rodrigotimoteo.mutkt.junit.fork

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class FailureSummaryTest {
    @Test
    fun `names the throwable and its root cause on one line`() {
        val failure = IllegalStateException("outer\nfailure", RuntimeException("middle", NoSuchFieldError("root")))
        assertEquals("IllegalStateException: outer failure; caused by NoSuchFieldError: root", failureSummary(failure))
    }

    @Test
    fun `a throwable without a message is named by its class`() {
        assertEquals("UnsupportedOperationException", failureSummary(UnsupportedOperationException()))
    }

    @Test
    fun `a cause chain that loops still ends`() {
        val a = IllegalStateException("a")
        a.initCause(IllegalArgumentException("b", a))
        assertEquals(true, failureSummary(a).startsWith("IllegalStateException: a; caused by "))
    }
}
