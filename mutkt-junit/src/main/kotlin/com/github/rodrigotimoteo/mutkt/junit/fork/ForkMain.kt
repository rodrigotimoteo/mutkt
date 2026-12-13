@file:JvmName("ForkMain")

package com.github.rodrigotimoteo.mutkt.junit.fork

import com.github.rodrigotimoteo.mutkt.application.ClassFilters
import com.github.rodrigotimoteo.mutkt.application.Glob
import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.application.port.Instrumented
import com.github.rodrigotimoteo.mutkt.junit.JUnitTestExecutor
import com.github.rodrigotimoteo.mutkt.junit.servedProjectClass
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.FileDescriptor
import java.io.FileOutputStream
import java.io.IOException
import java.io.PrintStream
import java.net.InetAddress
import java.net.Socket
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlin.system.exitProcess
import kotlin.time.Duration.Companion.milliseconds

private const val EXIT_PROTOCOL = 2
internal const val EXIT_UNEXPECTED = 3
private const val EXIT_ORPHANED = 5
private const val PARENT_POLL_MILLIS = 1_000L
private const val MAX_CAUSES = 100
private const val MAX_SUMMARY = 1_000

/**
 * Child JVM entry point; `args` are the startup file and the host and port the parent listens on for the frames.
 * Exit 0: shutdown or EOF, 2: protocol, 3: failure or out of memory (told to the parent as a frame, so that a mutant's
 * `System.exit(3)` is not mistaken for it), 5: the parent is gone,
 * [EXIT_OUT_OF_MEMORY]: out of memory and unable to tell the parent so.
 */
@Suppress("TooGenericExceptionCaught")
internal fun main(args: Array<String>) {
    exitWithParent()
    subclassStandardStreams()
    var frames: DataOutputStream? = null
    val status =
        try {
            val (startupFile, host, port) = args
            val startup = ForkStartup.parse(Path.of(startupFile))
            // A socket, not stdout: native code writes to file descriptor 1 past System.setOut. The exit closes it,
            // after a failure is sent on it.
            val socket = Socket(InetAddress.getByName(host), port.toInt()).apply { tcpNoDelay = true }
            val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream())).also { frames = it }
            writeReply(output, ForkReply.Hello(startup.token))
            // In the startup file's directory, which the parent deletes when it closes.
            val mutantDir = Files.createTempDirectory(Path.of(startupFile).parent, "mutant-")
            serve(startup, mutantDir, DataInputStream(BufferedInputStream(socket.getInputStream())), output)
            0
        } catch (e: ForkProtocolException) {
            report(e)
            EXIT_PROTOCOL
        } catch (e: OutOfMemoryError) {
            outOfMemoryStatus {
                report(e)
                frames?.let { send(it, ForkReply.OutOfMemory) }
            }
        } catch (e: Throwable) {
            report(e)
            frames?.let { send(it, ForkReply.Failed(failureSummary(e))) }
            EXIT_UNEXPECTED
        }
    // With the heap full, exitProcess could throw as well; halt allocates nothing.
    if (status == EXIT_OUT_OF_MEMORY) Runtime.getRuntime().halt(status)
    // Abandoned mutant threads are daemons, but exiting explicitly keeps the guarantee independent of that.
    exitProcess(status)
}

// A child busy running tests reads no frames, so it would not see the channel end when the parent dies.
// It halts, as the parent's kill would: a shutdown hook a test or mutant left behind must not keep it alive.
private fun exitWithParent() =
    ProcessHandle.current().parent().ifPresent { parent ->
        thread(isDaemon = true, name = "mutkt-fork-watchdog") {
            while (parent.isAlive) Thread.sleep(PARENT_POLL_MILLIS)
            Runtime.getRuntime().halt(EXIT_ORPHANED)
        }
    }

// Under Gradle's test task both are subclasses of PrintStream, and a library can tell the two apart: Rhino's class
// shutter can hide java.io.PrintStream from scripts.
private fun subclassStandardStreams() {
    System.setOut(subclassStream(FileDescriptor.out))
    System.setErr(subclassStream(FileDescriptor.err))
}

// Unbuffered, so a partial line is out before the child is killed; in the default charset, as Gradle's test worker.
private fun subclassStream(descriptor: FileDescriptor): PrintStream =
    object : PrintStream(FileOutputStream(descriptor)) {}

private fun serve(
    startup: ForkStartup,
    mutantDir: Path,
    input: DataInputStream,
    output: DataOutputStream,
) {
    val classpath = loaderClasspath(startup.projectClassDir, startup.testClassDir, startup.classpath)
    val classPath = ChildClassPath(classpath, mutantDir)
    JUnitTestExecutor(
        readClassFiles(startup.projectClassDir),
        readClassFiles(startup.testClassDir),
        // The class directories answer package scans (getResources("a/b/")); their classes still come from memory.
        classpath,
        startup.engines,
        startup.includeTags,
        startup.excludeTags,
        startup.codeSources,
        ClassFilters(startup.includeTests.map(::Glob), startup.excludeTests.map(::Glob)),
        startup.testNameFilter,
    ).use { runForkLoop(input, output, it, classPath::expose) { servedProjectClass() || needsRetirement() } }
}

// With the heap still full, [tell] can throw again; escaping main would exit with code 1, a kill by the mutant.
// Inline, so that no lambda is allocated.
@Suppress("TooGenericExceptionCaught", "SwallowedException")
internal inline fun outOfMemoryStatus(tell: () -> Unit): Int =
    try {
        tell()
        EXIT_UNEXPECTED
    } catch (e: Throwable) {
        EXIT_OUT_OF_MEMORY
    }

// The parent learns from the channel why this child ends: its output tail may be cut, and exit code 3 alone reads as a
// mutant's System.exit(3).
private fun send(
    output: DataOutputStream,
    reply: ForkReply,
) {
    try {
        writeReply(output, reply)
    } catch (_: IOException) {
        // The parent closed the channel; the exit code still tells it the child failed.
    }
}

/** [e] and its root cause, as `SimpleName: message` on one line: the parent's first line, which a report shows. */
internal fun failureSummary(e: Throwable): String {
    // A cause chain can loop.
    val root = generateSequence(e) { it.cause }.take(MAX_CAUSES).last()
    return listOf(e, root)
        .distinct()
        .joinToString("; caused by ") { listOfNotNull(it.javaClass.simpleName, it.message).joinToString(": ") }
        .replace(Regex("\\s+"), " ")
        .take(MAX_SUMMARY)
}

// Stderr is the child's diagnostic channel; the parent captures it.
@Suppress("PrintStackTrace")
private fun report(e: Throwable) = e.printStackTrace()

/**
 * Announces readiness, then answers each run request until shutdown or a clean end of input; a result asks the parent
 * to retire this child when [retire] says so after the run. [exposeMutant] gets each run's mutated class, then null.
 */
internal fun runForkLoop(
    input: DataInputStream,
    output: DataOutputStream,
    executor: JUnitTestExecutor,
    exposeMutant: (ClassFile?) -> Unit,
    retire: () -> Boolean = ::needsRetirement,
) {
    writeReply(output, ForkReply.Ready())
    while (true) {
        when (val request = readRequest(input)) {
            is ForkRequest.Run -> {
                val deadline = request.timeoutMillis.milliseconds
                val started = { writeReply(output, ForkReply.Started) }
                val skipped = CopyOnWriteArrayList<String>()
                // Before the run adds its own loader, and before Started: the collection is not on the deadline.
                val dirty = executor.earlierLoaders.anyReachable()
                exposeMutant(ClassFile(request.mutant.className, request.bytes))
                val result =
                    try {
                        executor.run(request.mutant, request.bytes, deadline, request.tests, skipped::add, started)
                    } finally {
                        exposeMutant(null)
                    }
                val elapsed = result.elapsed.inWholeMilliseconds
                val reply = ForkReply.Result(result.outcome, elapsed, retire(), skipped = skipped, dirty = dirty)
                writeReply(output, reply)
            }
            is ForkRequest.Baseline -> {
                val started = { writeReply(output, ForkReply.Started) }
                // The parent locates each probe already; the child only reads the arrays.
                val probed = request.probed?.let { Instrumented(readClassFiles(it.dir), emptyMap()) }
                val skipped = CopyOnWriteArrayList<String>()
                val result = executor.baseline(request.timeoutMillis.milliseconds, probed, skipped::add, started)
                val elapsed = result.elapsed.inWholeMilliseconds
                val reply =
                    ForkReply
                        .Result(result.outcome, elapsed, retire(), null, result.failures, result.traces, skipped)
                        .copy(aborted = result.aborted)
                // A red probed baseline's coverage still serves the test classes that passed; the failures and their
                // traces take their room in the frame first.
                val coverage = result.coverage?.fitting(MAX_FRAME_BYTES - encodedSize(reply))
                writeReply(output, reply.copy(coverage = coverage))
            }
            ForkRequest.Shutdown, null -> return
        }
    }
}
