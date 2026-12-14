package com.github.rodrigotimoteo.mutkt.asm.filters

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.asm.AsmMutantGenerator
import com.github.rodrigotimoteo.mutkt.asm.LogFunctions
import com.github.rodrigotimoteo.mutkt.asm.Operator
import com.github.rodrigotimoteo.mutkt.asm.Operators
import com.github.rodrigotimoteo.mutkt.asm.discover
import com.github.rodrigotimoteo.mutkt.asm.operators.ArithmeticOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.NegateConditionalsOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.NullReturnsOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.VoidMethodCallsOperator
import com.github.rodrigotimoteo.mutkt.domain.LOG_ONLY_RULE
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class LogOnlyFilterTest {
    // The stubs sit in the package of the real slf4j; KLogger and the helpers are listed by the user.
    private val classes =
        compileKotlin(
            """
            package org.slf4j

            class Logger {
                fun info(msg: String) {}
                fun warn(msg: String) {}
                fun debug(msg: String, value: Any?) {}
                fun isDebugEnabled() = true
                fun error(msg: String, vararg args: Any?) {}
            }
            interface KLogger { fun info(msg: () -> Any?) }
            interface Other { fun info(msg: () -> Any?) }
            val global = Logger()
            inline fun audit(msg: () -> String) { global.info(msg()) }
            inline fun log(tag: String, block: () -> Any?) { block() }
            class Next { var n = 0; fun getNext(): Int = n++ }

            class Svc(private val log: Logger, private val klog: KLogger, private val other: Other) {
                var count = 0
                val counter = java.util.concurrent.atomic.AtomicInteger()
                val next = Next()
                val sb = StringBuilder()
                fun sideEffect(): Int = count++

                fun lambdaLog(x: Int): Int { klog.info { "x=" + (x + 1) }; return x * 2 }
                fun lambdaKept(x: Int): String { val f = { "v" + (x + 1) }; klog.info(f); return f() }
                fun lambdaUnlisted(x: Int): Int { other.info { "x=" + (x + 1) }; return x * 2 }
                fun helper(x: Int): Int { audit { "x=" + (x + 1) }; return x * 2 }
                fun inlineLog(x: Int): Int { org.slf4j.log("t") { x * 2 + 1 }; return x }
                fun lambdaWrites(x: Int): Int { klog.info { count = count + 1; "x" }; return x * 2 }
                fun lambdaArray(x: Int, errs: IntArray): Int { klog.info { errs[0] = x + 1; "x" }; return x * 2 }
                fun lambdaCalls(x: Int): Int { klog.info { "n=" + (x + sideEffect()) }; return x * 2 }
                fun lambdaCaptured(x: Int): Int { var n = 0; klog.info { n = n + 1; "x" }; return x * 2 + n }

                fun guard(x: Int): Int { if (x == 0) log.warn("zero"); return if (x > 5) 1 else x }
                fun guardBoth(x: Int, y: Int): Int { if (x > 0 && y > 0) log.warn("both"); return x * 2 }
                fun guardText(x: Int): Int { if (x < 0) log.warn("n=" + (x + 1) + count); return x * 2 }
                fun guardEnabled(x: Int): Int { if (log.isDebugEnabled()) log.debug("x", x); return x * 2 }
                fun guardVarargs(x: Int): Int { if (x < 0) log.error("a {} {}", x, x + 1); return x * 2 }
                fun guardArray(x: Int, errs: IntArray): Int { if (x < 0) { errs[0] = x; log.warn("n") }; return x * 2 }
                fun guardAtomic(x: Int): Int { if (x < 0) log.warn("n=" + counter.getAndIncrement()); return x * 2 }
                fun guardGetter(x: Int): Int { if (x < 0) log.warn("n=" + next.getNext()); return x * 2 }
                fun guardBuilder(x: Int): Int { if (x < 0) log.warn(sb.append("a").toString()); return x * 2 }
                fun guardParse(x: Int): Int { if (x < 0) log.warn("n=" + "5".toInt()); return x * 2 }
                fun guardWork(x: Int): Int { if (x < 0) { log.warn("neg"); count++ }; return x * 2 }
                fun guardElse(x: Int): Int { if (x < 0) log.warn("neg") else count++; return x * 2 }
                fun guardCall(x: Int): Int { if (x < 0) log.warn("n=" + sideEffect()); return x * 2 }
            }
            """.trimIndent(),
        )
    private val svc = classes.getValue("org.slf4j.Svc")

    private fun sites(
        method: String,
        op: Operator,
        logs: LogOnlyFilter?,
    ) = discover(svc, op, logs = logs).count { it.methodName == method }

    // How many sites of [op] the filter takes from [method]; [extra] are the user's entries.
    private fun skipped(
        method: String,
        op: Operator,
        extra: List<String> = emptyList(),
    ) = sites(method, op, null) - sites(method, op, LogOnlyFilter(LogFunctions(extra)))

    private val listed = listOf("org.slf4j.KLogger")

    @Test
    fun `the message lambda of a listed logger has no sites, the call that passes it keeps its own`() {
        assertEquals(1, skipped("lambdaLog\$lambda\$0", ArithmeticOperator, listed))
        assertEquals(1, skipped("lambdaLog\$lambda\$0", NullReturnsOperator, listed))
        assertEquals(0, skipped("lambdaLog", ArithmeticOperator, listed))
        assertEquals(0, skipped("lambdaLog\$lambda\$0", ArithmeticOperator))
    }

    @Test
    fun `a lambda that is also stored, or passed to an unlisted function, is still mutated`() {
        assertEquals(1, sites("lambdaKept\$lambda\$0", ArithmeticOperator, null))
        assertEquals(0, skipped("lambdaKept\$lambda\$0", ArithmeticOperator, listed))
        assertEquals(0, skipped("lambdaUnlisted\$lambda\$0", ArithmeticOperator, listed))
    }

    @Test
    fun `a lambda goes once the user lists the class of the function it is passed to`() {
        assertEquals(1, skipped("lambdaUnlisted\$lambda\$0", ArithmeticOperator, listOf("org.slf4j.Other")))
        assertEquals(0, skipped("lambdaUnlisted\$lambda\$0", ArithmeticOperator, listOf("org.slf4j.Other#debug")))
    }

    @Test
    fun `the lambda of a listed inline helper is dropped by its name, an unlisted one is not`() {
        assertEquals(0, skipped("helper", ArithmeticOperator))
        assertEquals(1, skipped("helper", ArithmeticOperator, listOf("org.slf4j.SourceKt#audit")))
    }

    @Test
    fun `a guard whose block only logs loses the sites of the jump and of the message`() {
        // The jump over the `if (x > 5)` stays.
        assertEquals(1, skipped("guard", NegateConditionalsOperator))
        // Both jumps of the &&.
        assertEquals(2, skipped("guardBoth", NegateConditionalsOperator))
        assertEquals(1, skipped("guardEnabled", NegateConditionalsOperator))
        // The jump, and the + 1 of the message that only runs under it.
        assertEquals(1, skipped("guardText", NegateConditionalsOperator))
        assertEquals(1, skipped("guardText", ArithmeticOperator))
        assertEquals(1, skipped("guardText", VoidMethodCallsOperator))
    }

    @Test
    fun `a listed logger's varargs array is built by the guard, so the guard goes`() {
        assertEquals(1, skipped("guardVarargs", NegateConditionalsOperator))
        assertEquals(1, skipped("guardVarargs", ArithmeticOperator))
    }

    @Test
    fun `a builder the guard creates is allowed, which is what string concatenation compiles to before JVM 9`() {
        val inline =
            compileKotlin(
                """
                package org.slf4j
                class Logger { fun warn(msg: String) {} }
                class Old(private val log: Logger) {
                    fun guard(x: Int, y: String): Int { if (x < 0) log.warn("n=" + x + y); return x * 2 }
                }
                """.trimIndent(),
                kotlincArguments = listOf("-Xstring-concat=inline"),
            ).getValue("org.slf4j.Old")
        val count = { logs: LogOnlyFilter? -> discover(inline, NegateConditionalsOperator, logs = logs).size }

        assertEquals(1, count(null) - count(LogOnlyFilter(LogFunctions())))
    }

    @Test
    fun `a message lambda that writes state or calls code keeps its sites`() {
        listOf("lambdaWrites", "lambdaArray", "lambdaCalls", "lambdaCaptured").forEach {
            assertTrue(sites("$it\$lambda\$0", ArithmeticOperator, null) > 0, it)
            assertEquals(0, skipped("$it\$lambda\$0", ArithmeticOperator, listed), it)
        }
    }

    @Test
    fun `an inline function of a default name is not a logger unless the user lists it`() {
        assertTrue(sites("inlineLog", ArithmeticOperator, null) > 0)
        assertEquals(0, skipped("inlineLog", ArithmeticOperator))
        assertEquals(2, skipped("inlineLog", ArithmeticOperator, listOf("org.slf4j.SourceKt#log")))
    }

    @Test
    fun `a guard that writes an array, advances a counter, calls a getter or a builder it did not create stays`() {
        listOf("guardArray", "guardAtomic", "guardGetter", "guardBuilder", "guardParse").forEach {
            assertTrue(sites(it, NegateConditionalsOperator, null) > 0, it)
            assertEquals(0, skipped(it, NegateConditionalsOperator), it)
        }
    }

    @Test
    fun `a guard that also does real work, or calls user code, is still mutated`() {
        listOf("guardWork", "guardElse", "guardCall").forEach {
            assertTrue(sites(it, NegateConditionalsOperator, null) > 0, it)
            assertEquals(0, skipped(it, NegateConditionalsOperator), it)
        }
    }

    private val facades =
        compileKotlin(
            """
            package org.slf4j

            class Logger {
                fun warn(msg: String) {}
                fun debug(msg: String, value: Any?) {}
            }
            enum class Level { DEBUG, WARN }

            object Facade {
                var level = Level.WARN
                var count = 0
                private val log = Logger()
                fun work() { count++ }
                fun compute(x: Int): Int = x * 2

                fun d(tag: String, msg: String) { if (level == Level.DEBUG) { log.debug(tag, msg) } }
                fun w(tag: String, msg: String) { if (listOf(Level.DEBUG, Level.WARN).contains(level)) { log.warn(msg) } }
                fun levels(msg: String) {
                    if (level == Level.DEBUG) log.debug(msg, null)
                    if (level == Level.WARN) log.warn(msg)
                }
                fun withMessage(x: Int) { if (level == Level.DEBUG) log.warn("n=" + (x + 1)) }

                fun mixedField(x: Int) { if (x < 0) log.warn("n"); count++ }
                fun mixedCall(x: Int) { if (x < 0) log.warn("n"); work() }
                fun mixedResult(x: Int): Int { if (x < 0) log.warn("n"); return compute(x) }
                fun mixedThrow(x: Int) { if (x < 0) log.warn("n"); if (x > 9) throw IllegalStateException() }
                fun mixedArray(x: Int, out: IntArray) { if (x < 0) log.warn("n"); out[0] = x }
            }
            """.trimIndent(),
        ).getValue("org.slf4j.Facade")

    private fun facadeSkipped(method: String) =
        discover(facades, NegateConditionalsOperator, logs = null).count { it.methodName == method } -
            discover(facades, NegateConditionalsOperator, logs = LogOnlyFilter(LogFunctions())).count {
                it.methodName == method
            }

    @Test
    fun `a logging facade keeps its guards, since the gate is what the method does`() {
        listOf("d", "w", "levels", "withMessage").forEach {
            assertTrue(discover(facades, NegateConditionalsOperator, logs = null).any { s -> s.methodName == it }, it)
            assertEquals(0, facadeSkipped(it), it)
        }
    }

    @Test
    fun `a guard in a method that also writes, calls, throws or returns a result is still dropped`() {
        listOf("mixedField", "mixedCall", "mixedResult", "mixedThrow", "mixedArray").forEach {
            assertEquals(1, facadeSkipped(it), it)
        }
    }

    @Test
    fun `the generator counts the dropped sites and materialises the sites that stay`() {
        val files = classes.map { (name, bytes) -> ClassFile(name, bytes) }
        val generator = AsmMutantGenerator(Operators.all.map { it.id.value }.toSet(), ::error, listed) { null }

        val mutants = generator.discover(files, files)
        mutants.forEach { generator.materialize(it) }

        val names = files.mapTo(HashSet()) { it.name }
        assertTrue(generator.skippedIn(names).getValue(LOG_ONLY_RULE) > 0)
        val idle = AsmMutantGenerator(setOf("arithmetic"), ::error) { null }
        assertEquals(emptyMap<String, Int>(), idle.skippedIn(names))
    }

    @Test
    fun `entries name a class and optionally a method`() {
        val functions = LogFunctions(listOf("a.B", "c.D#run", "c.D#walk", "E\$F#go"))

        assertEquals(true, functions.isLog("a/B", "anything"))
        assertEquals(true, functions.isLog("c/D", "walk"))
        assertEquals(false, functions.isLog("c/D", "stop"))
        assertEquals(true, functions.isLog("E\$F", "go"))
        assertEquals(true, functions.isLog("org/slf4j/Logger", "warn"))
        assertEquals(false, functions.isLog("org/slf4j/Logger", "isDebugEnabled"))
        assertThrows<IllegalArgumentException> { LogFunctions(listOf("#warn")) }
        assertThrows<IllegalArgumentException> { LogFunctions(listOf("a.B#")) }.also {
            assertEquals("logFunctions entry 'a.B#' names no method: write 'a.B' to list every method", it.message)
        }
    }
}
