package com.github.rodrigotimoteo.mutkt.report

import com.github.rodrigotimoteo.mutkt.domain.Mutant

private const val ARROW = " -> "

// A jump's own test. The compiler emits either the source condition or its negation: an `if` or `while` jumps over
// its body on the negation, a `||` operand or a `do-while` jumps on the condition itself, so a phrase names both forms.
private val JUMP_TESTS =
    mapOf(
        "iflt" to "<",
        "ifge" to ">=",
        "ifgt" to ">",
        "ifle" to "<=",
        "if_icmpeq" to "==",
        "if_icmpne" to "!=",
        "if_icmplt" to "<",
        "if_icmpge" to ">=",
        "if_icmpgt" to ">",
        "if_icmple" to "<=",
        "if_acmpeq" to "===",
        "if_acmpne" to "!==",
        "ifnull" to "== null",
        "ifnonnull" to "!= null",
    )

// The comparison one step along the same axis: the boundary moves, equal values change sides.
private val BOUNDARY = mapOf("<" to "<=", "<=" to "<", ">" to ">=", ">=" to ">")

private val NEGATIONS =
    listOf("<" to ">=", ">" to "<=", "==" to "!=", "===" to "!==", "== null" to "!= null")
        .flatMap { (a, b) -> listOf(a to b, b to a) }
        .toMap()

// A test against zero is usually a Boolean, whose source shows no operator.
private val ZERO_TESTS = setOf("ifeq", "ifne")

private val ARITHMETIC = mapOf("add" to "+", "sub" to "-", "mul" to "*", "div" to "/", "rem" to "%")

private val ARITHMETIC_OPCODE = Regex("[ilfd](add|sub|mul|div|rem)")

private val RETURN_OPCODE = Regex("[ilfda]return")

// Descriptions of the method-call operators name the call after a fixed prefix.
private val CALLS =
    listOf(
        "remove call " to { call: String -> "the call to `$call` was removed" },
        "replace call with default: " to { call -> "`$call` is not called: its result is a default value" },
        "replace copy with its receiver: " to { call -> "`$call` returns its receiver unchanged" },
        "skip coroutine call: " to { call -> "the coroutine call `$call` is skipped" },
        "remove precondition: " to
            { name -> "the `$name` check was removed: the code after it runs whatever it tested" },
        "replace && with ||" to { _ -> "`&&` in the condition became `||`: one true operand now suffices" },
        "replace || with &&" to { _ -> "`||` in the condition became `&&`: both operands must now be true" },
    )

/**
 * What [mutant] changed, for people, in source terms where its description allows; a description of unknown shape is
 * its own phrase.
 */
internal fun changePhrase(mutant: Mutant): String {
    val description = mutant.description
    if (ARROW !in description) {
        return CALLS.firstNotNullOfOrNull { (prefix, phrase) ->
            description.removePrefix(prefix).takeIf { it != description }?.let(phrase)
        } ?: description
    }
    // The last arrow, since a mutated string literal may hold one.
    val from = description.substringBeforeLast(ARROW)
    val to = description.substringAfterLast(ARROW)
    val phrase = condition(from, to) ?: value(from, to)
    return when {
        phrase == null -> "`$from` became `$to`"
        RETURN_OPCODE.matches(from) && mutant.isLambda() -> "in a lambda body, $phrase"
        else -> phrase
    }
}

// kotlinc names the static method of an invokedynamic lambda `f$lambda$0`; a lambda class is `Outer$f$1` with `invoke`.
private fun Mutant.isLambda() =
    "\$lambda" in methodName || (methodName == "invoke" && LAMBDA_CLASS.containsMatchIn(className))

private val LAMBDA_CLASS = Regex("\\$\\d+$")

private fun condition(
    from: String,
    to: String,
): String? {
    val test = JUMP_TESTS[from]
    val replaced = JUMP_TESTS[to]
    return when {
        test != null && replaced != null -> {
            // The negated form first: it is the one an `if` or `while` in the source shows.
            val forms = "`${NEGATIONS.getValue(test)}` / `$test`"
            val now = "`${NEGATIONS.getValue(replaced)}` / `$replaced`"
            when (replaced) {
                NEGATIONS[test] -> "the $forms test was negated"
                BOUNDARY[test] -> "the boundary of the $forms test moved to $now: equal values take the other branch"
                else -> "the $forms test became $now"
            }
        }
        from in ZERO_TESTS && to in ZERO_TESTS -> "the condition was inverted"
        else -> null
    }
}

private fun value(
    from: String,
    to: String,
): String? =
    when {
        ARITHMETIC_OPCODE.matches(from) && ARITHMETIC_OPCODE.matches(to) ->
            "`${ARITHMETIC.getValue(from.drop(1))}` became `${ARITHMETIC.getValue(to.drop(1))}`"
        RETURN_OPCODE.matches(from) && to == "empty" -> "returns an empty value instead of the computed one"
        RETURN_OPCODE.matches(from) -> "returns $to instead of the computed value"
        from == "body" && to == "return" -> "the whole body was removed"
        from == "body" -> "the whole body became `$to`"
        else -> statement(from, to)
    }

private fun statement(
    from: String,
    to: String,
): String? =
    when {
        from == "iinc +n" -> "the increment became a decrement"
        from == "iinc -n" -> "the decrement became an increment"
        from.endsWith("neg") && to == "removed" -> "the unary minus was removed"
        from.startsWith("new ") -> "`${from.removePrefix("new ")}` is not constructed: the expression is null"
        else -> null
    }
