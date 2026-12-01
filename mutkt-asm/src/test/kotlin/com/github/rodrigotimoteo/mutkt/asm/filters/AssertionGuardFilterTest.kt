package com.github.rodrigotimoteo.mutkt.asm.filters

import com.github.rodrigotimoteo.mutkt.asm.NoClasses
import com.github.rodrigotimoteo.mutkt.asm.Operator
import com.github.rodrigotimoteo.mutkt.asm.discover
import com.github.rodrigotimoteo.mutkt.asm.mutate
import com.github.rodrigotimoteo.mutkt.asm.operators.ConstructorCallsOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.NegateConditionalsOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.StringsOperator
import com.github.rodrigotimoteo.mutkt.testing.compileJava
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import com.github.rodrigotimoteo.mutkt.testing.loadAndInvoke
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class AssertionGuardFilterTest {
    private val kotlin =
        """
        fun plain(x: Int): Int { assert(x > 0); return x }
        fun both(x: Int, y: Int): Int { assert(x > 0 && y < 3) { "bad " + x }; return x }
        fun branchy(x: Int): Int { assert(x != 0) { if (x > 5) "big" else "small" }; return x }
        fun manual(b: Boolean): Int { if (b) throw AssertionError("no"); return 1 }
        """.trimIndent()
    private val legacy = compileKotlin(kotlin)
    private val jvm = compileKotlin(kotlin, kotlincArguments = listOf("-Xassertions=jvm"))
    private val java =
        compileJava(
            """
            public class Foo {
                public int plain(int x) { assert x > 0; return x; }
                public int both(int x, int y) { assert x > 0 && y < 3 : "bad " + x; return x; }
                public static int wide(long x) { assert x > 0L : x; return 1; }
                class Inner { int f(int x) { assert x != 2 : x > 9 ? "a" : "b"; return x; } }
            }
            """.trimIndent(),
            "Foo.java",
        )

    private fun sites(
        classes: Map<String, ByteArray>,
        className: String,
        op: Operator,
        method: String,
    ) = discover(classes.getValue(className), op).filter { it.methodName == method }.map { it.description }

    @Test
    fun `kotlin assert's guard and throw block are noise, its re-test of the condition is not`() {
        assertEquals(
            listOf("IFEQ", "LDC", "ASTORE", "NEW", "DUP", "ALOAD", "INVOKESPECIAL AssertionError.<init>", "ATHROW"),
            AssertionGuardFilter.noiseIn(legacy, "SourceKt", "plain"),
        )
    }

    @Test
    fun `java assert's guard and throw block are noise`() {
        val throwing = listOf("NEW", "DUP", "ILOAD", "INVOKEDYNAMIC", "INVOKESPECIAL AssertionError.<init>", "ATHROW")

        assertEquals(listOf("IFNE") + throwing, AssertionGuardFilter.noiseIn(java, "Foo", "both"))
        assertEquals(
            listOf("IFNE", "NEW", "DUP", "LLOAD", "INVOKESPECIAL AssertionError.<init>", "ATHROW"),
            AssertionGuardFilter.noiseIn(java, "Foo", "wide"),
        )
    }

    @Test
    fun `the asserted condition keeps its sites, the guard does not`() {
        assertEquals(
            listOf("ifle -> ifgt", "ifne -> ifeq"),
            sites(legacy, "SourceKt", NegateConditionalsOperator, "plain"),
        )
        assertEquals(
            listOf("ifle -> ifgt", "if_icmpge -> if_icmplt", "ifne -> ifeq"),
            sites(legacy, "SourceKt", NegateConditionalsOperator, "both"),
        )
        assertEquals(
            listOf("ifle -> ifgt", "if_icmplt -> if_icmpge"),
            sites(jvm, "SourceKt", NegateConditionalsOperator, "both"),
        )
        assertEquals(listOf("ifgt -> ifle"), sites(java, "Foo", NegateConditionalsOperator, "plain"))
        assertEquals(listOf("ifgt -> ifle"), sites(java, "Foo", NegateConditionalsOperator, "wide"))
        assertEquals(listOf("if_icmpne -> if_icmpeq"), sites(java, "Foo\$Inner", NegateConditionalsOperator, "f"))
    }

    @Test
    fun `messages and the error, even with branches in the message, are no sites`() {
        listOf("plain", "both", "branchy").forEach {
            assertEquals(emptyList<String>(), sites(legacy, "SourceKt", StringsOperator, it), it)
            assertEquals(emptyList<String>(), sites(jvm, "SourceKt", StringsOperator, it), it)
            assertEquals(emptyList<String>(), sites(jvm, "SourceKt", ConstructorCallsOperator, it), it)
        }
        assertEquals(
            listOf("ifeq -> ifne", "ifne -> ifeq"),
            sites(legacy, "SourceKt", NegateConditionalsOperator, "branchy"),
        )
        assertEquals(emptyList<String>(), sites(java, "Foo", StringsOperator, "both"))
    }

    @Test
    fun `an AssertionError thrown without a guard is not noise`() {
        assertEquals(emptyList<String>(), AssertionGuardFilter.noiseIn(legacy, "SourceKt", "manual"))
        assertEquals(listOf("\"no\" -> \"\""), sites(legacy, "SourceKt", StringsOperator, "manual"))
    }

    // Test JVMs enable assertions, so a mutant of the asserted condition fails the assertion.
    @Test
    fun `a mutant of the asserted condition is killed through the assertion`() {
        val bytes = legacy.getValue("SourceKt")
        val condition = discover(bytes, NegateConditionalsOperator).first { it.methodName == "plain" }
        val mutant = mutate(bytes, NegateConditionalsOperator, condition, NoClasses)

        assertEquals(5, loadAndInvoke(legacy, "SourceKt", "plain", 5))
        assertThrows<AssertionError> { loadAndInvoke(legacy + ("SourceKt" to mutant), "SourceKt", "plain", 5) }
    }
}
