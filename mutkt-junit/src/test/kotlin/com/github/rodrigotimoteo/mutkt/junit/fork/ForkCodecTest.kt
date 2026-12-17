package com.github.rodrigotimoteo.mutkt.junit.fork

import com.github.rodrigotimoteo.mutkt.application.port.Coverage
import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.application.port.Probe
import com.github.rodrigotimoteo.mutkt.application.port.RunSteps
import com.github.rodrigotimoteo.mutkt.application.port.TestCoverage
import com.github.rodrigotimoteo.mutkt.application.port.TestId
import com.github.rodrigotimoteo.mutkt.domain.KillKind
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantId
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.file.Path
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Duration.Companion.seconds

class ForkCodecTest {
    private val operator = OperatorId("math")

    private fun mutant(
        line: Int? = 7,
        description: String = "a + b to a - b",
        className: String = "a.Calc",
        sourceFile: String? = "Calc.kt",
    ) = Mutant(
        MutantId(operator, className, "add", "(II)I", 3),
        operator,
        className,
        "add",
        "(II)I",
        line,
        description,
        sourceFile,
    )

    private fun roundTrip(request: ForkRequest): ForkRequest? =
        readRequest(DataInputStream(ByteArrayInputStream(encode { writeRequest(it, request) })))

    private fun roundTrip(reply: ForkReply): ForkReply? =
        readReply(DataInputStream(ByteArrayInputStream(encode { writeReply(it, reply) })))

    @Test
    fun `run request round-trips with a line`() {
        val request = ForkRequest.Run(mutant(), byteArrayOf(1, 2, 3), 1500L)
        assertEquals(request, roundTrip(request))
    }

    @Test
    fun `run request round-trips with null line empty strings and unicode`() {
        val plain = ForkRequest.Run(mutant(line = null, description = "", sourceFile = null), ByteArray(0), 1L)
        val unicode =
            ForkRequest.Run(
                mutant(description = "é中😀", className = "a.Çalc"),
                byteArrayOf(0),
                Long.MAX_VALUE,
            )
        assertEquals(plain, roundTrip(plain))
        assertEquals(unicode, roundTrip(unicode))
    }

    @Test
    fun `run request carries one mebibyte of class bytes`() {
        val bytes = ByteArray(1 shl 20) { it.toByte() }
        val decoded = roundTrip(ForkRequest.Run(mutant(), bytes, 1L)) as ForkRequest.Run
        assertArrayEquals(bytes, decoded.bytes)
    }

    @Test
    fun `baseline request round-trips`() {
        assertEquals(ForkRequest.Baseline(1500L), roundTrip(ForkRequest.Baseline(1500L)))
    }

    @Test
    fun `baseline request with instrumented classes round-trips`() {
        val request = ForkRequest.Baseline(1500L, ProbedClasses(Path.of("/tmp/probed é")))
        assertEquals(request, roundTrip(request))
    }

    @Test
    fun `run request with a test subset round-trips, an empty one too`() {
        listOf(listOf(TestId("b.BTest"), TestId("a.ATest", "[engine:e]/[m:a()]")), emptyList()).forEach {
            val request = ForkRequest.Run(mutant(), byteArrayOf(1), 5L, it)
            assertEquals(request, roundTrip(request))
        }
    }

    @Test
    fun `a result with coverage round-trips`() {
        val probes = listOf(Probe("a.Calc", 0), Probe("a.Calc", 70), Probe("b.Other", 3))
        val tests =
            listOf(
                TestCoverage(
                    TestId("a.CalcTest"),
                    setOf(probes[1], probes[2]),
                    1234567.nanoseconds,
                    setOf("a.Calc", "c.Plain"),
                ),
                TestCoverage(TestId("a.CalcTest", "[method:adds()]"), setOf(probes[1]), 2.nanoseconds, setOf("a.Calc")),
                TestCoverage(TestId("b.Empty"), emptySet(), 0.nanoseconds),
            )
        val reply =
            ForkReply.Result(
                Outcome.Survived,
                7L,
                coverage = Coverage(tests, setOf(probes[0]), setOf("d.Discovery")),
            )
        assertEquals(reply, roundTrip(reply))
    }

    @Test
    fun `coverage that would not fit in a frame is dropped`() {
        val coverage =
            Coverage(listOf(TestCoverage(TestId("a.CalcTest"), setOf(Probe("a.Calc", 3)), 1.nanoseconds)), setOf())
        val size = ByteArrayOutputStream().also { DataOutputStream(it).writeCoverage(coverage) }.size()
        assertEquals(coverage, coverage.fitting(size))
        assertNull(coverage.fitting(size - 1))
        assertEquals(coverage, coverage.fitting())
    }

    @Test
    fun `coverage whose methods would not fit in a frame folds them into their classes`() {
        val a = Probe("a.Calc", 1)
        val b = Probe("a.Calc", 2)
        val coverage =
            Coverage(
                listOf(
                    TestCoverage(TestId("a.CalcTest"), setOf(a), 3.nanoseconds, setOf("a.Calc")),
                    TestCoverage(TestId("a.CalcTest", "[method:adds()]"), setOf(b), 1.nanoseconds, setOf("a.Other")),
                    TestCoverage(TestId("b.Empty"), emptySet(), 1.nanoseconds),
                ),
                setOf(),
            )
        val byClass =
            Coverage(
                listOf(
                    TestCoverage(TestId("a.CalcTest"), setOf(a, b), 3.nanoseconds, setOf("a.Calc", "a.Other")),
                    TestCoverage(TestId("b.Empty"), emptySet(), 1.nanoseconds),
                ),
                setOf(),
            )
        val size = { encoded: Coverage ->
            ByteArrayOutputStream().also { DataOutputStream(it).writeCoverage(encoded) }.size()
        }
        assertEquals(byClass, coverage.fitting(size(coverage) - 1))
        assertNull(coverage.fitting(size(byClass) - 1))
    }

    @Test
    fun `a class index outside the coverage table is rejected`() {
        val input =
            frame {
                writeByte(2)
                writeByte(2)
                writeLong(0)
                writeBoolean(false)
                writeBoolean(true)
                writeInt(0)
                writeInt(1)
                writeInt(0)
                writeInt(1)
                writeByte(1)
                writeInt(0)
            }
        assertThrows<ForkProtocolException> { readReply(input) }
    }

    @Test
    fun `baseline request rejects a non-positive timeout`() {
        assertThrows<IllegalArgumentException> { ForkRequest.Baseline(0) }
    }

    @Test
    fun `shutdown request, ready and started replies round-trip`() {
        assertEquals(ForkRequest.Shutdown, roundTrip(ForkRequest.Shutdown))
        assertEquals(ForkReply.Ready(), roundTrip(ForkReply.Ready()))
        assertEquals(ForkReply.Started, roundTrip(ForkReply.Started))
    }

    @Test
    fun `hello round-trips with its token`() {
        assertEquals(ForkReply.Hello("0a1b"), roundTrip(ForkReply.Hello("0a1b")))
    }

    @Test
    fun `failed round-trips with its summary`() {
        val failed = ForkReply.Failed("IllegalStateException: x")
        assertEquals(failed, roundTrip(failed))
    }

    @Test
    fun `out of memory round-trips`() {
        assertEquals(ForkReply.OutOfMemory, roundTrip(ForkReply.OutOfMemory))
    }

    @Test
    fun `every outcome round-trips`() {
        listOf(
            Outcome.Killed("a.CalcTest.adds", KillKind.EXCEPTION),
            Outcome.Killed("", KillKind.EXCEPTION),
            Outcome.Killed("a.CalcTest.adds", KillKind.ASSERTION, "java.lang.AssertionError: expected: <5>"),
            Outcome.Killed("a.CalcTest.adds", KillKind.ASSERTION),
            Outcome.Killed("a.CalcTest.adds", KillKind.ASSERTION, null, TestId("a.CalcTest")),
            Outcome.Killed("a.CalcTest", KillKind.EXCEPTION, discoveryFailure = "x".repeat(100_000)),
            Outcome.Killed("a.CalcTest.adds", KillKind.EXCEPTION, "java.lang.ClassNotFoundException: a.B", null, true),
            Outcome.Survived,
            Outcome.Aborted(mapOf("a.CalcTest" to 2, "a.BTest" to 1)),
            Outcome.Aborted(mapOf("a.CalcTest" to 1), ran = false),
            Outcome.NoTests,
            Outcome.LoadError("bad é class"),
            Outcome.Timeout,
        ).forEach { assertEquals(ForkReply.Result(it, 1234L), roundTrip(ForkReply.Result(it, 1234L))) }
    }

    @Test
    fun `a baseline result with the failure of every class round-trips`() {
        val failures =
            listOf(
                Outcome.Killed("a.ATest.a", KillKind.ASSERTION, "java.lang.AssertionError: a", TestId("a.ATest")),
                Outcome.Killed("a.BTest", KillKind.EXCEPTION),
            )
        val reply = ForkReply.Result(failures.first(), 5L, failures = failures)
        assertEquals(reply, roundTrip(reply))
    }

    @Test
    fun `a baseline result with the trace of each failing class round-trips`() {
        val failure = Outcome.Killed("a.ATest.a", KillKind.ASSERTION, "java.lang.AssertionError: a", TestId("a.ATest"))
        val reply = ForkReply.Result(failure, 5L, failures = listOf(failure), traces = mapOf("a.ATest" to "é\n\tat a"))
        assertEquals(reply, roundTrip(reply))
    }

    @Test
    fun `a baseline result with skipped launcher extensions round-trips`() {
        val reply = ForkReply.Result(Outcome.Survived, 5L, skipped = listOf("Provider a.Listener not found"))
        assertEquals(reply, roundTrip(reply))
    }

    @Test
    fun `a baseline result with the tests cut short by assumptions round-trips`() {
        val reply = ForkReply.Result(Outcome.Survived, 5L, aborted = mapOf("a.ATest" to 3))
        assertEquals(reply, roundTrip(reply))
    }

    @Test
    fun `traces without failures are rejected`() {
        val reply = ForkReply.Result(Outcome.Survived, 5L, traces = mapOf("a.ATest" to "trace"))
        assertThrows<IllegalArgumentException> { encode { writeReply(it, reply) } }
    }

    @Test
    fun `a result that retires its child or reports it dirty round-trips`() {
        val dirty = ForkReply.Result(Outcome.Survived, 7L, dirty = true)
        assertEquals(dirty, roundTrip(dirty))
        val reply = ForkReply.Result(Outcome.Survived, 7L, retire = true)
        assertEquals(reply, roundTrip(reply))
    }

    @Test
    fun `the steps of a run round-trip to the nanosecond`() {
        val steps = RunSteps(1.nanoseconds, 2_000_003.nanoseconds, 3.seconds, 4.milliseconds)
        val reply = ForkReply.Result(Outcome.Survived, 7L, steps = steps)
        assertEquals(reply, roundTrip(reply))
    }

    @Test
    fun `several frames can be read from one stream`() {
        val bytes =
            encode {
                writeRequest(it, ForkRequest.Shutdown)
                writeRequest(it, ForkRequest.Run(mutant(), byteArrayOf(9), 5L))
            }
        val input = DataInputStream(ByteArrayInputStream(bytes))
        assertEquals(ForkRequest.Shutdown, readRequest(input))
        assertEquals(ForkRequest.Run(mutant(), byteArrayOf(9), 5L), readRequest(input))
    }

    @Test
    fun `ready with another protocol version is incompatible`() {
        ForkReply.Ready().requireCompatible()
        assertThrows<ForkProtocolException> { ForkReply.Ready(6).requireCompatible() }
        val reply = roundTrip(ForkReply.Ready(PROTOCOL_VERSION + 1)) as ForkReply.Ready
        val error = assertThrows<ForkProtocolException> { reply.requireCompatible() }
        assertTrue("protocol" in error.message.orEmpty())
    }
}
