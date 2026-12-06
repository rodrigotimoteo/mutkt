package com.github.rodrigotimoteo.mutkt.report

import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantId
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

class ChangePhraseTest {
    private fun change(description: String): String {
        val op = OperatorId("any")
        return changePhrase(Mutant(MutantId(op, "a.Foo", "f", "()I", 0), op, "a.Foo", "f", "()I", 3, description))
    }

    private fun change(
        description: String,
        className: String,
        method: String,
    ): String {
        val op = OperatorId("any")
        return changePhrase(
            Mutant(MutantId(op, className, method, "()I", 0), op, className, method, "()I", 3, description),
        )
    }

    // `#` stands for the `$` of the compiler's names, which a raw string would read as a template.
    @ParameterizedTest(name = "{0} in {1}.{2}")
    @CsvSource(
        delimiter = '|',
        textBlock = """
        areturn -> null | a.Foo | run#lambda#0 | in a lambda body, returns null instead of the computed value
        areturn -> empty | a.Foo#run#1 | invoke | in a lambda body, returns an empty value instead of the computed one
        areturn -> null | a.Foo | invoke | returns null instead of the computed value
        iadd -> isub | a.Foo | run#lambda#0 | `+` became `-`""",
    )
    fun `a return in a lambda is named as such`(
        description: String,
        className: String,
        method: String,
        phrase: String,
    ) = assertEquals(phrase, change(description, className.replace('#', '$'), method.replace('#', '$')))

    // Descriptions as the operators write them on real compiler output (DescriptionWordingTest in mutkt-asm pins
    // them). A condition compiles to a jump on its negation (`if`) or on itself (`||` operand, `do-while`), so both
    // forms are named.
    @ParameterizedTest(name = "{0}")
    @CsvSource(
        delimiter = '|',
        quoteCharacter = '\'',
        textBlock = """
        if_icmpge -> if_icmpgt | the boundary of the `<` / `>=` test moved to `<=` / `>`: equal values take the other branch
        ifle -> iflt | the boundary of the `>` / `<=` test moved to `>=` / `<`: equal values take the other branch
        iflt -> ifle | the boundary of the `>=` / `<` test moved to `>` / `<=`: equal values take the other branch
        if_icmpne -> if_icmplt | the `==` / `!=` test became `>=` / `<`
        if_icmple -> if_icmpgt | the `>` / `<=` test was negated
        if_acmpne -> if_acmpeq | the `===` / `!==` test was negated
        ifeq -> ifne | the condition was inverted
        iflt -> ifge | the `>=` / `<` test was negated
        ifgt -> ifle | the `<=` / `>` test was negated
        ifgt -> ifge | the boundary of the `<=` / `>` test moved to `<` / `>=`: equal values take the other branch
        ifnonnull -> ifnull | the `== null` / `!= null` test was negated
        iadd -> isub | `+` became `-`
        drem -> dmul | `%` became `*`
        areturn -> null | returns null instead of the computed value
        lreturn -> 0 | returns 0 instead of the computed value
        areturn -> empty | returns an empty value instead of the computed one
        ireturn -> true | returns true instead of the computed value
        body -> return null | the whole body became `return null`
        body -> return | the whole body was removed
        iinc +n -> -n | the increment became a decrement
        iinc -n -> +n | the decrement became an increment
        ineg -> removed | the unary minus was removed
        new a.Bar -> null | `a.Bar` is not constructed: the expression is null
        remove call Log.info | the call to `Log.info` was removed
        replace call with default: Foo.size | `Foo.size` is not called: its result is a default value
        replace copy with its receiver: P.copy | `P.copy` returns its receiver unchanged
        skip coroutine call: K.launch | the coroutine call `K.launch` is skipped
        remove precondition: requireNotNull | the `requireNotNull` check was removed: the code after it runs whatever it tested
        'replace && with ||' | '`&&` in the condition became `||`: one true operand now suffices'
        'replace || with &&' | '`||` in the condition became `&&`: both operands must now be true'
        CollectionsKt.first -> last | `CollectionsKt.first` became `last`
        '"a -> b" -> ""' | `"a -> b"` became `""`
        something odd | something odd""",
    )
    fun `a description reads as the change it made`(
        description: String,
        phrase: String,
    ) = assertEquals(phrase, change(description))
}
