package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.Baseline
import com.github.rodrigotimoteo.mutkt.application.port.Instrumented
import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.application.port.TestExecutor
import com.github.rodrigotimoteo.mutkt.application.port.TestId
import com.github.rodrigotimoteo.mutkt.domain.KillKind
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val KAPT_POINTER =
    "kapt in a test cannot run under MutKt: " +
        "https://github.com/rodrigotimoteo/mutkt/blob/master/docs/faq.md" +
        "#why-do-tests-pass-with-the-test-task-but-fail-in-mutkt"

class RunMutationAnalysisRedBaselineTest {
    private fun failure(index: Int) =
        Outcome.Killed("a.Test$index.fails", KillKind.ASSERTION, "AssertionError: red $index", TestId("a.Test$index"))

    private fun message(
        failures: List<Outcome.Killed>,
        outcome: Outcome = failures.first(),
    ): String = rejection(failures, outcome).message.orEmpty()

    private fun rejection(
        failures: List<Outcome.Killed>,
        outcome: Outcome = failures.first(),
        traces: Map<String, String> = emptyMap(),
    ): BaselineFailedException {
        val executor =
            object : TestExecutor {
                override fun run(
                    mutant: Mutant,
                    bytes: ByteArray,
                    deadline: Duration,
                    tests: List<TestId>?,
                ): Outcome = error("no mutant runs after a red baseline")

                override fun runIsolated(
                    mutant: Mutant,
                    bytes: ByteArray,
                    deadline: Duration,
                    tests: List<TestId>?,
                ): Outcome = error("no mutant runs after a red baseline")

                override fun baseline(
                    deadline: Duration,
                    instrumented: Instrumented?,
                ) = Baseline(outcome, 1.seconds, failures = failures, traces = traces)
            }
        val analysis =
            RunMutationAnalysis(
                FakeClassSource(listOf(classFile("a.Foo"))),
                FakeGenerator(listOf(mutant())),
                FakeInstrumenter(emptyMap()),
                executor,
                RecordingWriter(),
                AnalysisConfig(ClassFilters(), TimeoutSetting(20.seconds), 1),
            )
        return assertThrows(BaselineFailedException::class.java) { analysis.run() }
    }

    @Test
    fun `a red baseline lists the first failure of every failing test class`() {
        val message = message((1..3).map(::failure))
        assertTrue("3 test classes fail" in message, message)
        (1..3).forEach { assertTrue("\n  a.Test$it.fails: AssertionError: red $it" in message, message) }
    }

    @Test
    fun `the list stops at 20 classes and counts the rest`() {
        val message = message((1..23).map(::failure))
        assertTrue("23 test classes fail" in message, message)
        assertTrue("a.Test20.fails" in message, message)
        assertFalse("a.Test21.fails" in message, message)
        assertTrue(message.endsWith("\n  ... and 3 more"), message)
    }

    @Test
    fun `a baseline that times out lists the classes that failed before it`() {
        val message = message(listOf(failure(1)), Outcome.Timeout)
        assertTrue("did not finish within" in message, message)
        assertTrue("before that, 1 test class fails, each with its first failure:" in message, message)
        assertTrue(message.endsWith("\n  a.Test1.fails: AssertionError: red 1"), message)
    }

    @Test
    fun `a single failing class keeps the one-line message`() {
        val message = message(listOf(failure(1)))
        assertTrue("the first failure is a.Test1.fails: AssertionError: red 1" in message, message)
        assertFalse('\n' in message, message)
    }

    @Test
    fun `the traces name every failing class with its stack trace, or its cause when there is none`() {
        val failures = (1..23).map(::failure)
        val traces =
            (1..22).associate {
                "a.Test$it" to
                    "java.lang.AssertionError: red $it\n\tat a.Test$it.fails(Test.kt:3)"
            }
        val rejection = rejection(failures, traces = traces)
        val text = rejection.traces.orEmpty()
        assertTrue(
            text.startsWith("a.Test1.fails\njava.lang.AssertionError: red 1\n\tat a.Test1.fails(Test.kt:3)\n\n"),
            text,
        )
        assertTrue(
            "\n\na.Test22.fails\njava.lang.AssertionError: red 22\n\tat a.Test22.fails(Test.kt:3)\n" in text,
            text,
        )
        assertTrue(text.endsWith("\n\na.Test23.fails\nAssertionError: red 23\n"), text)
        assertFalse("\tat " in rejection.message.orEmpty(), rejection.message)
    }

    @Test
    fun `a kapt failure points to the FAQ entry on the class loader limit`() {
        val kapt = "[kapt] Can't load annotation processor class a.KaptTestDelegateAP0: Required value was null"
        val failure = Outcome.Killed("a.Test1.fails", KillKind.EXCEPTION, kapt, TestId("a.Test1"))
        val message = message(listOf(failure))
        assertTrue(message.endsWith("\n$KAPT_POINTER"), message)
        val trace = "java.lang.IllegalStateException\n$kapt"
        val traced = rejection(listOf(failure(1)), traces = mapOf("a.Test1" to trace))
        assertTrue(traced.message.orEmpty().endsWith("\n$KAPT_POINTER"), traced.message)
    }

    @Test
    fun `a failure that does not mention kapt has no pointer`() {
        assertFalse("faq.md" in message(listOf(failure(1))))
    }

    @Test
    fun `a baseline that cannot run has no traces`() {
        assertNull(rejection(emptyList(), Outcome.LoadError("java.lang.VerifyError: bad")).traces)
    }
}
