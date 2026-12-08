package com.github.rodrigotimoteo.mutkt.asm.filters

import com.github.rodrigotimoteo.mutkt.asm.LogFunctions
import com.github.rodrigotimoteo.mutkt.asm.discover
import com.github.rodrigotimoteo.mutkt.asm.operators.NegateConditionalsOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.NullReturnsOperator
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

// A getter name promises nothing: only the user knows that a call is safe to skip, and says so in logFunctions.
class LogOnlyGetterTest {
    private val svc =
        compileKotlin(
            """
            package org.slf4j

            interface KLogger { fun info(msg: () -> Any?) }
            open class Worker { var stops = 0; val stopReason: Int get() = stops++ }
            class App(val packageName: String)

            class Svc(private val log: KLogger) : Worker() {
                val counter = java.util.concurrent.atomic.AtomicInteger()

                fun inherited(sdk: Int) { log.info { if (sdk >= 31) "r " + this.stopReason else "r" } }
                fun property(app: App) { log.info { "p " + app.packageName } }
                fun atomic() { log.info { "n " + counter.getAndIncrement() } }
            }
            """.trimIndent(),
        ).getValue("org.slf4j.Svc")

    private fun skipped(
        method: String,
        vararg listed: String,
    ): Int {
        val logs = LogOnlyFilter(LogFunctions(listOf("org.slf4j.KLogger", *listed)))
        return listOf(NegateConditionalsOperator, NullReturnsOperator).sumOf { op ->
            val own = { filter: LogOnlyFilter? ->
                discover(svc, op, logs = filter).count { it.methodName.startsWith("$method\$") }
            }
            own(null) - own(logs)
        }
    }

    @Test
    fun `a message lambda that calls a getter keeps its sites, as a getter may change state`() {
        assertEquals(0, skipped("inherited"))
        assertEquals(0, skipped("property"))
        assertEquals(0, skipped("atomic"))
    }

    @Test
    fun `a getter listed on the class the call is made on lets the lambda go`() {
        assertEquals(2, skipped("inherited", "org.slf4j.Svc#getStopReason"))
        assertEquals(1, skipped("property", "org.slf4j.App#getPackageName"))
        assertEquals(0, skipped("inherited", "org.slf4j.Worker#getStopReason"))
    }
}
