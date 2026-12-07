package com.github.rodrigotimoteo.mutkt.junit.fork

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.application.port.TestId
import com.github.rodrigotimoteo.mutkt.domain.KillKind
import com.github.rodrigotimoteo.mutkt.junit.CALC
import com.github.rodrigotimoteo.mutkt.junit.CALC_MUTANT
import com.github.rodrigotimoteo.mutkt.junit.IMPORTS
import com.github.rodrigotimoteo.mutkt.junit.JUnitTestExecutor
import com.github.rodrigotimoteo.mutkt.junit.executorFor
import com.github.rodrigotimoteo.mutkt.junit.mutantBytes
import com.github.rodrigotimoteo.mutkt.junit.mutantOf
import com.github.rodrigotimoteo.mutkt.junit.withoutCause
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.assertThrows
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

private val KILLED = Outcome.Killed("CalcTest.adds", KillKind.ASSERTION, test = TestId("CalcTest"))

@Timeout(30)
class ForkLoopTest {
    private val executors = mutableListOf<JUnitTestExecutor>()

    @AfterEach
    fun closeExecutors() = executors.forEach { it.close() }

    private val addsTest = "class CalcTest { @Test fun adds() { assertEquals(5, Calc().add(2, 3)) } }"

    private fun executor() = executorFor("$IMPORTS$CALC\n$addsTest").also { executors += it }

    private fun run(bytes: ByteArray) = ForkRequest.Run(mutantOf(), bytes, 10_000)

    private fun input(vararg requests: ForkRequest): DataInputStream {
        val buffer = ByteArrayOutputStream()
        val out = DataOutputStream(buffer)
        requests.forEach { writeRequest(out, it) }
        return DataInputStream(ByteArrayInputStream(buffer.toByteArray()))
    }

    private fun replies(
        vararg requests: ForkRequest,
        retire: Boolean = false,
    ): List<ForkReply> {
        val buffer = ByteArrayOutputStream()
        runForkLoop(input(*requests), DataOutputStream(buffer), executor(), exposeMutant = {}) { retire }
        val stream = DataInputStream(ByteArrayInputStream(buffer.toByteArray()))
        // Elapsed times vary; the baseline's own is checked through the executor.
        return generateSequence { readReply(stream) }
            .map { if (it is ForkReply.Result) it.copy(outcome = it.outcome.withoutCause(), elapsedMillis = 0) else it }
            .toList()
    }

    @Test
    fun `announces readiness, then answers a killed mutant`() {
        assertEquals(
            listOf(ForkReply.Ready(), ForkReply.Started, ForkReply.Result(KILLED, 0)),
            replies(run(mutantBytes(CALC_MUTANT)), ForkRequest.Shutdown),
        )
    }

    @Test
    fun `answers a surviving mutant and keeps serving requests`() {
        assertEquals(
            listOf(
                ForkReply.Ready(),
                ForkReply.Started,
                ForkReply.Result(Outcome.Survived, 0),
                ForkReply.Started,
                ForkReply.Result(KILLED, 0),
            ),
            replies(run(mutantBytes(CALC)), run(mutantBytes(CALC_MUTANT)), ForkRequest.Shutdown),
        )
    }

    @Test
    fun `answers a baseline with the original classes, between mutants`() {
        assertEquals(
            listOf(
                ForkReply.Ready(),
                ForkReply.Started,
                ForkReply.Result(Outcome.Survived, 0),
                ForkReply.Started,
                ForkReply.Result(KILLED, 0),
            ),
            replies(ForkRequest.Baseline(10_000), run(mutantBytes(CALC_MUTANT)), ForkRequest.Shutdown),
        )
    }

    @Test
    fun `a child past its memory limit asks to be retired with its result`() {
        assertEquals(
            listOf(ForkReply.Ready(), ForkReply.Started, ForkReply.Result(Outcome.Survived, 0, retire = true)),
            replies(run(mutantBytes(CALC)), ForkRequest.Shutdown, retire = true),
        )
    }

    @Test
    fun `shutdown stops the loop without reading further requests`() {
        assertEquals(listOf(ForkReply.Ready()), replies(ForkRequest.Shutdown, run(mutantBytes(CALC))))
    }

    @Test
    fun `clean end of input ends the loop`() {
        assertEquals(listOf(ForkReply.Ready()), replies())
    }

    @Test
    fun `a truncated frame is a protocol error`() {
        val truncated = DataInputStream(ByteArrayInputStream(byteArrayOf(0, 0, 0, 9, 1)))
        assertThrows<ForkProtocolException> {
            runForkLoop(truncated, DataOutputStream(ByteArrayOutputStream()), executor(), exposeMutant = {})
        }
    }

    private val brokenDiscovery =
        "abstract class Broken(x: Int) : org.junit.jupiter.api.DisplayNameGenerator\n" +
            "@DisplayNameGeneration(Broken::class) class CalcTest " +
            "{ @Test fun adds() { assertEquals(5, Calc().add(2, 3)) } }"

    @Test
    fun `a test class that fails discovery is answered as a load error, and the child keeps serving`() {
        val broken = executorFor("$IMPORTS$CALC\n$brokenDiscovery").also { executors += it }
        val buffer = ByteArrayOutputStream()
        val requests = input(run(mutantBytes(CALC)), run(mutantBytes(CALC)), ForkRequest.Shutdown)
        runForkLoop(requests, DataOutputStream(buffer), broken, exposeMutant = {}) { false }
        val stream = DataInputStream(ByteArrayInputStream(buffer.toByteArray()))
        val loads =
            generateSequence { readReply(stream) }
                .filterIsInstance<ForkReply.Result>()
                .map { it.outcome }
                .toList()
        assertEquals(2, loads.size)
        loads.forEach { load ->
            val message = (load as Outcome.LoadError).message
            assertTrue(message.contains("CalcTest"), message)
            assertTrue(message.split("caused by").size > 2, message)
        }
    }
}
