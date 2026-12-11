package com.github.rodrigotimoteo.mutkt.asm.filters

import com.github.rodrigotimoteo.mutkt.asm.LogFunctions
import com.github.rodrigotimoteo.mutkt.asm.discover
import com.github.rodrigotimoteo.mutkt.asm.operators.NegateConditionalsOperator
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

// A class reaches a private top-level property of its file through `access$getX$p`.
class LogOnlyAccessorTest {
    private val svc =
        compileKotlin(
            """
            package org.slf4j

            class Logger {
                fun debug(msg: String) {}
                fun isDebugEnabled() = true
            }
            private val log = Logger()
            private val prefix = "x="
            private var reads = 0
            private val counted: Int get() = reads++

            class Svc {
                fun guard(x: Int): Int { if (log.isDebugEnabled()) log.debug(prefix + x); return x * 2 }
                fun getter(x: Int): Int { if (x < 0) log.debug("n=" + counted); return x * 2 }
                fun facade(msg: String) { if (log.isDebugEnabled()) log.debug(msg) }
            }
            """.trimIndent(),
        ).getValue("org.slf4j.Svc")

    private fun skipped(method: String): Int {
        val count = { logs: LogOnlyFilter? ->
            discover(svc, NegateConditionalsOperator, logs = logs).count { it.methodName == method }
        }
        assertTrue(count(null) > 0, method)
        return count(null) - count(LogOnlyFilter(LogFunctions()))
    }

    @Test
    fun `a guard that logs through a private top-level property is dropped`() {
        assertEquals(1, skipped("guard"))
    }

    @Test
    fun `a guard that reads through a private custom getter stays`() {
        assertEquals(0, skipped("getter"))
    }

    @Test
    fun `a facade with a private top-level logger keeps its guard`() {
        assertEquals(0, skipped("facade"))
    }
}
