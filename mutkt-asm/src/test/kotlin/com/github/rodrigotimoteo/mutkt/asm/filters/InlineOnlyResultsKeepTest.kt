package com.github.rodrigotimoteo.mutkt.asm.filters

import com.github.rodrigotimoteo.mutkt.asm.Operator
import com.github.rodrigotimoteo.mutkt.asm.discover
import com.github.rodrigotimoteo.mutkt.asm.operators.NegateConditionalsOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.NonVoidMethodCallsOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.VoidMethodCallsOperator
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

// The receiver of a call chained on runCatching sits in an unnamed local, as the receiver of an inlined body does.
class InlineOnlyResultsKeepTest {
    private val file =
        compileKotlin(
            """
            fun failed(x: () -> Int): Int { if (runCatching { x() }.isFailure) return 1; return 2 }
            fun failedLines(x: () -> Int): Int {
                if (
                    runCatching {
                        x()
                    }.isFailure
                ) return 1
                return 2
            }
            fun failedOrNull(x: () -> Int): String? = if (runCatching { x() }.isFailure) null else "ok"
            fun failedOrArgument(x: () -> Int, s: String): String = if (runCatching { x() }.isFailure) s else "ok"
            fun thrown(r: Result<String>): String = r.getOrThrow()
            fun thrownCatching(x: () -> String): String = runCatching { x() }.getOrThrow()
            fun succeeded(x: String): Result<String> = Result.success(x)
            """.trimIndent(),
        ).getValue("SourceKt")

    private val inspected: List<Operator> =
        listOf(NegateConditionalsOperator, NonVoidMethodCallsOperator, VoidMethodCallsOperator)

    private fun sites(method: String) =
        inspected.flatMap { op -> discover(file, op).filter { it.methodName == method }.map { it.description } }

    @ParameterizedTest
    @ValueSource(strings = ["failed", "failedLines", "failedOrNull", "failedOrArgument"])
    fun `the user's if on isFailure of a chained runCatching stays`(method: String) {
        assertEquals(
            listOf("ifeq -> ifne", "replace call with default: Result.isFailure-impl"),
            sites(method).filter { it.startsWith("ifeq") || "isFailure" in it },
        )
    }

    // What these compile to are calls and tests of the standard library's own body.
    @Test
    fun `getOrThrow and Result success have no sites of their own`() {
        assertEquals(emptyList<String>(), sites("thrown"))
        assertEquals(listOf("replace call with default: Function0.invoke"), sites("thrownCatching"))
        assertEquals(emptyList<String>(), sites("succeeded"))
    }
}
