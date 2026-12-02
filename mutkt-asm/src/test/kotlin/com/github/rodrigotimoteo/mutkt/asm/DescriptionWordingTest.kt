package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.asm.operators.ArithmeticOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.ConditionalsBoundaryOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.ExtremeOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.IncrementsOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.LogicalConnectivesOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.NegateConditionalsOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.NonVoidMethodCallsOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.NullReturnsOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.PreconditionRemovalOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.RemoveNegationOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.ReturnValsOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.TrueReturnsOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.VoidMethodCallsOperator
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

private val SOURCE =
    """
    fun greater(a: Int, b: Int) = if (a > b) a else b
    fun either(a: Int, b: Int) = a < 0 || b > 9
    fun countDown(n: Int): Int {
        var i = n
        do {
            i--
        } while (i > 0)
        return i
    }
    fun sum(a: Int, b: Int) = a + b
    fun same(s: String?): String? = s
    fun clear(list: MutableList<Int>) = list.clear()
    fun size(list: List<Int>) = list.size
    fun negate(a: Int) = -a
    fun yes(a: Int): Boolean = a > 1
    fun both(a: Int, b: Int) = a > 0 && b > 0
    fun need(a: Int?): Int = requireNotNull(a)
    """.trimIndent()

private val OPERATORS =
    listOf(
        NegateConditionalsOperator,
        ConditionalsBoundaryOperator,
        ArithmeticOperator,
        NullReturnsOperator,
        ReturnValsOperator,
        TrueReturnsOperator,
        IncrementsOperator,
        VoidMethodCallsOperator,
        NonVoidMethodCallsOperator,
        RemoveNegationOperator,
        ExtremeOperator,
        LogicalConnectivesOperator,
        PreconditionRemovalOperator,
    )

private val EXPECTED =
    listOf(
        "arithmetic sum: iadd -> isub",
        "conditionals-boundary both: ifle -> iflt",
        "conditionals-boundary both: ifle -> iflt",
        "conditionals-boundary countDown: ifgt -> ifge",
        "conditionals-boundary either: if_icmple -> if_icmplt",
        "conditionals-boundary either: iflt -> ifle",
        "conditionals-boundary greater: if_icmple -> if_icmplt",
        "conditionals-boundary yes: if_icmple -> if_icmplt",
        "extreme both: body -> return false",
        "extreme clear: body -> return",
        "extreme countDown: body -> return 0",
        "extreme either: body -> return false",
        "extreme greater: body -> return 0",
        "extreme need: body -> return 0",
        "extreme negate: body -> return 0",
        "extreme same: body -> return \"\"",
        "extreme size: body -> return 0",
        "extreme sum: body -> return 0",
        "extreme yes: body -> return false",
        "increments countDown: iinc -n -> +n",
        "logical-connectives both: replace && with ||",
        "logical-connectives either: replace || with &&",
        "negate-conditionals both: ifle -> ifgt",
        "negate-conditionals both: ifle -> ifgt",
        "negate-conditionals countDown: ifgt -> ifle",
        "negate-conditionals either: if_icmple -> if_icmpgt",
        "negate-conditionals either: iflt -> ifge",
        "negate-conditionals greater: if_icmple -> if_icmpgt",
        "negate-conditionals yes: if_icmple -> if_icmpgt",
        "non-void-method-calls need: replace call with default: Number.intValue",
        "non-void-method-calls need: replace call with default: Object.toString",
        "non-void-method-calls size: replace call with default: List.size",
        "null-returns same: areturn -> null",
        "precondition-removal need: remove precondition: requireNotNull",
        "remove-negation negate: ineg -> removed",
        "return-vals countDown: ireturn -> 0",
        "return-vals greater: ireturn -> 0",
        "return-vals need: ireturn -> 0",
        "return-vals negate: ireturn -> 0",
        "return-vals size: ireturn -> 0",
        "return-vals sum: ireturn -> 0",
        "true-returns both: ireturn -> true",
        "true-returns either: ireturn -> true",
        "true-returns yes: ireturn -> true",
        "void-method-calls clear: remove call List.clear",
    )

// The report reads these descriptions (ChangePhrase in mutkt-report, whose test uses the same strings): a change of
// wording here must change both.
class DescriptionWordingTest {
    private val bytes = compileKotlin(SOURCE).getValue("SourceKt")

    @Test
    fun `descriptions keep the wording the report parses, on real compiler output`() {
        val found =
            OPERATORS.flatMap { op -> discover(bytes, op).map { "${op.id} ${it.methodName}: ${it.description}" } }

        assertEquals(
            EXPECTED,
            found.sorted(),
        )
    }
}
