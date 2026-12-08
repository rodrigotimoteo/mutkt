package com.github.rodrigotimoteo.mutkt.asm.operators

import com.github.rodrigotimoteo.mutkt.asm.Hierarchy
import com.github.rodrigotimoteo.mutkt.asm.discover
import com.github.rodrigotimoteo.mutkt.asm.mutate
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import com.github.rodrigotimoteo.mutkt.testing.loadAndInvoke
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource

// Every lambda below compiles to a class of its own whose invokeSuspend returns Object.
private val SOURCE =
    """
    import kotlin.coroutines.*

    typealias Maybe = String?

    fun hi(): String = "hi"
    fun <T> block(f: suspend () -> T): suspend () -> T = f

    val constant: suspend () -> String? = { "s" }
    val callee: suspend () -> String? = { hi() }
    val boxed: suspend () -> Int? = { 1 }
    val aliased: suspend () -> Maybe = { "s" }
    fun inferred() = block { hi().takeIf { it.isNotEmpty() } }
    fun platform() = block { java.lang.String.valueOf(1) }
    fun <T> generic(v: T): suspend () -> T = { v }

    val strictConstant: suspend () -> String = { "s" }
    val strictCallee: suspend () -> String = { hi() }
    val strictBoxed: suspend () -> Int = { 1 }
    val strictPlatform: suspend () -> String = { java.lang.String.valueOf(1) }
    val strictReceiver: suspend String.(Int) -> String = { this + it }
    suspend fun work() {}
    val unit: suspend () -> Unit = { hi() }
    val unitTail: suspend () -> Unit = { work() }
    val unitBranches: suspend (Boolean) -> Unit = { if (it) work() else hi() }

    private fun <T> run(f: suspend () -> T): T {
        var result: Result<T>? = null
        f.startCoroutine(Continuation(EmptyCoroutineContext) { result = it })
        return result!!.getOrThrow()
    }
    fun readConstant(): String? = run(constant)
    fun readCallee(): String? = run(callee)
    fun readBoxed(): Int? = run(boxed)
    """.trimIndent()

class SuspendLambdaReturnsTest {
    private val classes = compileKotlin(SOURCE)

    private val classpath: Hierarchy = { name ->
        classes[name] ?: ClassLoader.getSystemResourceAsStream("$name.class")?.use { it.readBytes() }
    }

    private fun lambdaClass(declaration: String) =
        classes.keys.single { it.startsWith("SourceKt\$$declaration\$") && it.endsWith("1") }

    private fun sites(className: String) =
        discover(classes.getValue(className), NullReturnsOperator, hierarchy = classpath)
            .filter { it.methodName == "invokeSuspend" }

    @ParameterizedTest
    @CsvSource("constant, readConstant", "callee, readCallee", "boxed, readBoxed")
    fun `a lambda declared nullable returns null once mutated`(
        declaration: String,
        reader: String,
    ) {
        val name = lambdaClass(declaration)
        val bytes = mutate(classes.getValue(name), NullReturnsOperator, sites(name).single(), classpath)

        assertNull(loadAndInvoke(classes + (name to bytes), "SourceKt", reader))
    }

    @ParameterizedTest
    @ValueSource(strings = ["aliased", "inferred", "platform", "generic"])
    fun `a lambda whose return may be null is a site`(declaration: String) {
        assertEquals(1, sites(lambdaClass(declaration)).size)
    }

    @ParameterizedTest
    @ValueSource(strings = ["strictConstant", "strictCallee", "strictBoxed", "strictPlatform", "strictReceiver"])
    fun `a lambda declared non-null has no site`(declaration: String) {
        assertEquals(emptyList<Any>(), sites(lambdaClass(declaration)))
    }

    @ParameterizedTest
    @ValueSource(strings = ["unit", "unitTail", "unitBranches"])
    fun `a lambda declared to return Unit has no site`(declaration: String) {
        assertEquals(emptyList<Any>(), sites(lambdaClass(declaration)))
    }
}
