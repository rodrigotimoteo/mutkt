package com.github.rodrigotimoteo.mutkt.junit.fork

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.junit.CALC
import com.github.rodrigotimoteo.mutkt.junit.CALC_MUTANT
import com.github.rodrigotimoteo.mutkt.junit.IMPORTS
import com.github.rodrigotimoteo.mutkt.junit.assertKilledBy
import com.github.rodrigotimoteo.mutkt.junit.mutantBytes
import com.github.rodrigotimoteo.mutkt.junit.mutantOf
import com.github.rodrigotimoteo.mutkt.junit.runtimeJars
import com.github.rodrigotimoteo.mutkt.junit.splitClasses
import com.github.rodrigotimoteo.mutkt.junit.writeClasses
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

// Runs the real entry point in a child JVM, as the parent pool will.
@Timeout(value = 30, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ForkMainProcessTest {
    @TempDir
    lateinit var dir: Path

    private var process: Process? = null
    private val server = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).apply { soTimeout = 20_000 }

    @AfterEach
    fun killChild() {
        process?.destroyForcibly()?.waitFor(5, TimeUnit.SECONDS)
        server.close()
    }

    private val noisyTest =
        "class CalcTest { @Test fun adds() { println(\"noise\"); assertEquals(5, Calc().add(2, 3)) } }"

    private fun startup(lines: List<String>): Path = Files.write(dir.resolve("startup.properties"), lines)

    private fun validStartup(): Path {
        val (project, tests) = splitClasses("$IMPORTS$CALC\n$noisyTest")
        val projectDir = writeClasses(dir.resolve("main"), project)
        val testDir = writeClasses(dir.resolve("test"), tests)
        return startup(
            listOf("projectClassDir=$projectDir", "testClassDir=$testDir", "engine=junit-jupiter", "token=t") +
                runtimeJars().map { "classpath=$it" },
        )
    }

    private fun launch(startupFile: Path): Process {
        val java = Path.of(System.getProperty("java.home"), "bin", "java").toString()
        return ProcessBuilder(
            java,
            "-cp",
            System.getProperty("java.class.path"),
            "com.github.rodrigotimoteo.mutkt.junit.fork.ForkMain",
            startupFile.toString(),
            server.inetAddress.hostAddress,
            server.localPort.toString(),
        ).redirectError(dir.resolve("child.err").toFile())
            .redirectOutput(dir.resolve("child.out").toFile())
            .start()
            .also { process = it }
    }

    // The child presents its startup file's token, then announces it is ready.
    private fun Socket.handshake(): DataInputStream {
        val input = DataInputStream(getInputStream().buffered())
        assertEquals(ForkReply.Hello("t"), readReply(input))
        assertEquals(ForkReply.Ready(), readReply(input))
        return input
    }

    private fun Process.exit(): Int {
        check(waitFor(20, TimeUnit.SECONDS)) { "child did not exit" }
        return exitValue()
    }

    @Test
    fun `serves a run with noisy tests, then exits 0 on shutdown`() {
        val child = launch(validStartup())
        val channel = server.accept()
        val out = DataOutputStream(channel.getOutputStream().buffered())
        val input = channel.handshake()

        writeRequest(out, ForkRequest.Run(mutantOf(), mutantBytes(CALC_MUTANT), 20_000))
        assertEquals(ForkReply.Started, readReply(input))
        val killed = readReply(input) as ForkReply.Result
        assertKilledBy("CalcTest.adds", killed.outcome)
        assertTrue(killed.elapsedMillis >= 0, "elapsed ${killed.elapsedMillis}")
        writeRequest(out, ForkRequest.Run(mutantOf(), mutantBytes(CALC), 20_000))
        assertEquals(ForkReply.Started, readReply(input))
        assertEquals(Outcome.Survived, (readReply(input) as ForkReply.Result).outcome)

        writeRequest(out, ForkRequest.Shutdown)
        assertEquals(0, child.exit())
        // The tests' output is plain output on stdout, apart from the frames.
        assertTrue("noise" in Files.readString(dir.resolve("child.out")))
    }

    @Test
    fun `closing the frame channel ends the child with 0`() {
        val child = launch(validStartup())
        server.accept().use { it.handshake() }
        assertEquals(0, child.exit())
    }

    @Test
    fun `a malformed frame exits 2`() {
        val child = launch(validStartup())
        val channel = server.accept()
        channel.handshake()
        channel.getOutputStream().write(ByteArray(8))
        channel.getOutputStream().flush()
        assertEquals(2, child.exit())
    }

    @Test
    fun `a failure once connected is sent as the last frame, then exits 3`() {
        val missing = dir.resolve("missing")
        val lines = listOf("projectClassDir=$missing", "testClassDir=$missing", "engine=junit-jupiter", "token=t")
        val child = launch(startup(lines))
        val input = DataInputStream(server.accept().getInputStream().buffered())
        assertEquals(ForkReply.Hello("t"), readReply(input))
        assertEquals(ForkReply.Failed("NoSuchFileException: $missing"), readReply(input))
        assertEquals(3, child.exit())
    }

    @Test
    fun `a bad startup file exits 3`() {
        assertEquals(3, launch(startup(listOf("unknown=1"))).exit())
    }
}
