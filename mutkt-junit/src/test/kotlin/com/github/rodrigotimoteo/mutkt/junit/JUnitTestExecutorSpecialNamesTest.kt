package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

// Every kind of character a Kotlin test name may hold that a unique id or a method selector gives a meaning to.
private val NAMES =
    listOf(
        "adds # one",
        "a##b",
        "(x) # y(z)",
        "paren (x)",
        "open ( only",
        "close ) only",
        "empty ()",
        "comma, (two)",
        "brace {x}",
        "dollar \$x",
        "percent %5B %2F",
        "at @ ? * ! = & | ^ ~ +",
    )

private const val SUBTRACTING = "class Calc { fun add(a: Int, b: Int) = a - b\nfun sub(a: Int, b: Int) = a - b }"

// The bundled Platform selects all of these by unique id; ForkedHashNameTest covers one that cannot.
class JUnitTestExecutorSpecialNamesTest {
    @Test
    fun `each test with special characters in its name is selected alone and gives its own result`() {
        val tests = NAMES.joinToString("\n") { "@Test fun `$it`() { assertEquals(5, Calc().add(2, 3)) }" }
        val fixture = coverageFixture("class ATest {\n$tests\n}")
        JUnitTestExecutor(fixture.project, fixture.tests, runtimeJars()).use { executor ->
            val methods =
                executor
                    .baseline(deadline, fixture.instrumented)
                    .coverage!!
                    .tests
                    .filterNot { it.test.isClass }
            assertEquals(NAMES.size, methods.size)

            val killers =
                methods.map {
                    val selected = listOf(it.test)
                    val original = mutantBytes(PLAIN_CALC)
                    assertEquals(Outcome.Survived, executor.run(mutantOf(), original, deadline, selected), "$selected")
                    val outcome = executor.run(mutantOf(), mutantBytes(SUBTRACTING), deadline, selected)
                    (outcome as Outcome.Killed).by
                }
            assertEquals(NAMES.map { "ATest.$it" }.sorted(), killers.sorted())
        }
    }
}
