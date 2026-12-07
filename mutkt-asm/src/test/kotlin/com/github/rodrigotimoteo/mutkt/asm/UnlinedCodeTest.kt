package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.asm.operators.NullReturnsOperator
import com.github.rodrigotimoteo.mutkt.testing.buildClass
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.objectweb.asm.Label
import org.objectweb.asm.Opcodes.IADD
import org.objectweb.asm.Opcodes.ICONST_1
import org.objectweb.asm.Opcodes.ICONST_2
import org.objectweb.asm.Opcodes.IRETURN

class UnlinedCodeTest {
    private val classes =
        compileKotlin(
            """
            import kotlinx.coroutines.Dispatchers
            import kotlinx.coroutines.withContext
            import kotlinx.coroutines.yield
            var top = 3
            class Q {
                suspend fun h(x: Int): String { yield(); return "s" + x }
            }
            suspend fun lam(): List<String> = withContext(Dispatchers.IO) { listOf("a") }
            suspend fun lam2(): Int = withContext(Dispatchers.IO) { 1 + top }
            fun maybe(x: Int): Any? = if (x > 0) "a" else Any()
            """.trimIndent(),
            inheritClassPath = true,
        )

    private val classpath: Hierarchy = {
        ClassLoader.getSystemResourceAsStream("$it.class")?.use { s -> s.readBytes() }
    }

    private fun found(op: Operator? = null) =
        classes.values.flatMap { bytes ->
            (op?.let(::listOf) ?: Operators.all).flatMap { discover(bytes, it, hierarchy = classpath) }
        }

    // The prologue of a suspend function builds its continuation before the first line number.
    @Test
    fun `no site is reported without a line when its class has lines`() {
        assertEquals(emptyList<Found>(), found().filter { it.line == null })
    }

    @Test
    fun `the continuation set-up and the create and invoke of a suspend lambda have no sites`() {
        val methods = found().map { it.className + "." + it.methodName }.toSet()

        assertEquals(
            setOf(
                "Q.h",
                "SourceKt.lam",
                "SourceKt.lam2",
                "SourceKt\$lam\$2.invokeSuspend",
                "SourceKt\$lam2\$2.invokeSuspend",
                "SourceKt.maybe",
            ),
            methods,
        )
    }

    // Both lambdas return Object whatever their block's type; a list from a Kotlin callee and a boxed Int
    // are never null.
    @Test
    fun `a suspend lambda's result that cannot be null is not replaced by null`() {
        val nullReturns = found(NullReturnsOperator).map { it.className + "." + it.methodName }

        assertEquals(listOf("SourceKt.maybe"), nullReturns)
    }

    @Test
    fun `a method that is not a suspend function keeps its sites before the first line`() {
        val plain =
            buildClass("Plain", "sum") {
                visitInsn(ICONST_1)
                visitInsn(ICONST_2)
                visitInsn(IADD)
                val line = Label()
                visitLabel(line)
                visitLineNumber(7, line)
                visitInsn(IRETURN)
            }

        assertTrue(Operators.all.flatMap { discover(plain, it) }.any { it.methodName == "sum" })
    }

    @Test
    fun `the lambda's own code stays mutable`() {
        val sites = found().filter { it.className == "SourceKt\$lam2\$2" && it.methodName == "invokeSuspend" }

        assertTrue(sites.any { "getTop" in it.description })
    }
}
