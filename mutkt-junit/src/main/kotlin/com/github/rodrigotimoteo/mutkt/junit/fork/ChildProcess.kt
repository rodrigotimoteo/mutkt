package com.github.rodrigotimoteo.mutkt.junit.fork

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.domain.KillKind
import java.io.Closeable
import java.io.IOException
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.time.Duration
import kotlin.time.Duration.Companion.nanoseconds

private const val OUTPUT_TAIL_BYTES = 4096
private const val STDERR_TAIL_BYTES = 2048
private const val READY_WAIT_MILLIS = 60_000L
private const val EXIT_WAIT_MILLIS = 2_000L
private const val KILL_WAIT_MILLIS = 5_000L

// A POSIX shell convention the JVM follows: a process ended by signal N exits with 128 + N.
private const val SIGNAL_EXIT_BASE = 128

/** The ERROR reason when an [OutOfMemoryError] ended the child: allocating without bound is no detection. */
internal const val OUT_OF_MEMORY: String = "the test JVM ran out of memory"

/** The exit code of a child that ran out of memory and could not send [ForkReply.OutOfMemory]. */
internal const val EXIT_OUT_OF_MEMORY: Int = 117

/** One forked JVM speaking the frame protocol on its [FrameChannel]; used by one thread at a time. */
internal class ChildProcess private constructor(
    val process: Process,
    private val channel: FrameChannel,
    private val tmpDir: Path?,
) : Closeable {
    // Stdout and stderr, merged (interleaved by read-sized chunk); stderr alone for the reason, since a test's stdout
    // says nothing about a crash. That one starts over with each request, so a reused child shows only its last run.
    private val lastOutput = OutputTail(OUTPUT_TAIL_BYTES)
    private val lastStderr = OutputTail(STDERR_TAIL_BYTES)
    private val drains =
        listOf(
            thread(isDaemon = true, name = "mutkt-fork-output") { process.inputStream.drainInto(lastOutput) },
            thread(
                isDaemon = true,
                name = "mutkt-fork-stderr",
            ) { process.errorStream.drainInto(lastOutput, lastStderr) },
        )

    init {
        // A child that exits before it connects must not leave the channel waiting for it.
        process.onExit().thenRun { channel.stopAccepting() }
    }

    val isAlive: Boolean get() = process.isAlive

    /** From launching the process until it reported Ready. */
    var startTime: Duration = Duration.ZERO
        private set

    /** True once a result asked not to reuse this child: its memory is past the limits. */
    val retiring: Boolean get() = channel.retiring

    /**
     * Sends [request]. Silence for [prepareMillis] before the child reports Started throws [PreparationStalled] (a
     * stuck child is not a detection); silence for [timeoutMillis] + [graceMillis] after it is a [Outcome.Timeout] of
     * [timeoutMillis].
     * A child that dies before Started throws, unless it ran out of memory ([EXIT_OUT_OF_MEMORY], answered like
     * [ForkReply.OutOfMemory]); one that dies after it was killed by the mutant ([Outcome.Killed]), unless it reported
     * a failure of its own ([ForkReply.Failed]), which throws.
     */
    fun exchange(
        request: ForkRequest,
        context: String,
        timeoutMillis: Long,
        graceMillis: Long,
        prepareMillis: Long,
    ): ForkReply.Result =
        try {
            lastStderr.clear()
            channel.send(request)
            // A mutant or test class that cannot link answers Result without a Started.
            val first =
                channel.await(prepareMillis)
                    ?: throw PreparationStalled(
                        failure(
                            "$context, no Started within $prepareMillis ms",
                            IOException("Silent while preparing"),
                        ),
                        lastOutput.shown(),
                    )
            if (first !is ForkReply.Started) {
                first.asResult(context, request)
            } else {
                val start = System.nanoTime()
                try {
                    channel.await(timeoutMillis + graceMillis)?.asResult(context, request)
                        ?: ForkReply.Result(Outcome.Timeout, timeoutMillis)
                } catch (e: IOException) {
                    exitedWhileTesting(request, context, e, start)
                }
            }
        } catch (e: IOException) {
            val code = awaitExit()
            if (code != EXIT_OUT_OF_MEMORY) throw failure(context, e, code)
            ForkReply.OutOfMemory.asResult(context, request)
        } catch (e: ForkProtocolException) {
            throw failure(context, e)
        }

    // System.exit while the tests run: the mutant did it, so it is a kill. A signal (the OS OOM killer, a user) usually
    // is not the mutant's doing.
    private fun exitedWhileTesting(
        request: ForkRequest,
        context: String,
        cause: IOException,
        start: Long,
    ): ForkReply.Result {
        val code = awaitExit()
        if (code == null || code > SIGNAL_EXIT_BASE) throw failure(context, cause, code)
        if (code == EXIT_OUT_OF_MEMORY) return ForkReply.OutOfMemory.asResult(context, request)
        if (request is ForkRequest.Baseline) {
            val classes = if (request.probed == null) "original" else "probed"
            error("the test JVM exited with code $code on the $classes classes. Last output: ${lastOutput.shown()}")
        }
        val outcome = Outcome.Killed("JVM exit $code", KillKind.EXCEPTION)
        return ForkReply.Result(outcome, (System.nanoTime() - start).nanoseconds.inWholeMilliseconds)
    }

    // A child that fails on its own says why before it exits: MutKt's failure, never the mutant's doing. One that ran
    // out of memory says so too: the heap's limit says nothing about the tests, so a mutant's run is an ERROR (outside
    // the score), not a kill or a TIMEOUT, and a baseline's fails the run.
    private fun ForkReply.asResult(
        context: String,
        request: ForkRequest,
    ): ForkReply.Result =
        when {
            this is ForkReply.Result -> this
            this is ForkReply.Failed -> fail(context)
            this is ForkReply.OutOfMemory && request is ForkRequest.Baseline ->
                throw ChildFailed(failure("$context: $OUT_OF_MEMORY", IOException("The test JVM failed")))
            this is ForkReply.OutOfMemory -> ForkReply.Result(Outcome.LoadError(OUT_OF_MEMORY), 0)
            else -> throw ForkProtocolException("Unexpected reply $this")
        }

    private fun ForkReply.Failed.fail(context: String): Nothing =
        throw ChildFailed(failure("$context: $summary", IOException("The test JVM failed")))

    fun requestShutdown() {
        try {
            channel.send(ForkRequest.Shutdown)
        } catch (_: IOException) {
            // Already gone; kill() finishes the job.
        }
    }

    /** Idempotent: destroys the process tree, waits for it, releases the pipes and deletes its temp directory. */
    fun kill() {
        process.destroyTree()
        close()
        // Never under a live child; one that outlived the kill wait is left to the executor's close.
        if (!process.isAlive) tmpDir?.toFile()?.deleteRecursively()
    }

    override fun close() {
        channel.close()
        closeQuietly(process.inputStream)
        closeQuietly(process.errorStream)
    }

    // [exitCode] null: the child was still running and is now killed.
    private fun failure(
        context: String,
        cause: Throwable,
        exitCode: Int? = awaitExit(),
    ): IllegalStateException {
        val state =
            when {
                exitCode == null -> "still running, killed"
                exitCode > SIGNAL_EXIT_BASE -> "killed by signal ${exitCode - SIGNAL_EXIT_BASE}"
                else -> "exit code $exitCode"
            }
        // A protocol error says what the child sent; an I/O error only that the channel ended.
        val detail = if (cause is ForkProtocolException) ": ${cause.message}" else ""
        val stderr = lastStderr.stderrBlock()?.let { ". Last stderr: $it" }.orEmpty()
        return IllegalStateException(
            "Forked test JVM failed ($state) while $context$detail$stderr. Last output: ${lastOutput.shown()}",
            cause,
        )
    }

    // The child may still be exiting (System.exit in a mutant); give it a moment so the exit code is real.
    // Returns the exit code, or null when it did not exit and was killed; either way the pipes are released.
    private fun awaitExit(): Int? {
        val exited = process.waitFor(EXIT_WAIT_MILLIS, TimeUnit.MILLISECONDS)
        if (!exited) process.destroyTree()
        drains.forEach { it.join(EXIT_WAIT_MILLIS) }
        close()
        return if (exited) process.exitValue() else null
    }

    companion object {
        /**
         * Starts the JVM with the channel's host and port after [command] and completes the handshake; fails with the
         * exit code and output when it cannot. [token] is the startup file's. The child owns [tmpDir] and deletes it.
         */
        fun start(
            command: List<String>,
            environment: Map<String, String>,
            workingDir: Path?,
            tmpDir: Path?,
            token: String,
        ): ChildProcess {
            val began = System.nanoTime()
            val child = spawn(command, environment, workingDir, tmpDir, token)
            var ready = false
            try {
                child.handshake()
                child.startTime = (System.nanoTime() - began).nanoseconds
                ready = true
            } catch (e: IOException) {
                throw child.failure("starting", e)
            } catch (e: ForkProtocolException) {
                throw child.failure("starting", e)
            } finally {
                // Whatever ends the start, an interrupt (a cancelled build) too, must not leave a child behind.
                if (!ready) child.kill()
            }
            return child
        }

        private fun ChildProcess.handshake() {
            val ready = channel.await(READY_WAIT_MILLIS) ?: throw IOException("No Ready within $READY_WAIT_MILLIS ms")
            if (ready is ForkReply.Failed) ready.fail("starting")
            if (ready !is ForkReply.Ready) throw ForkProtocolException("Expected Ready, got $ready")
            ready.requireCompatible()
        }

        // Whatever fails before the child exists releases the socket, the process and the temp directory.
        private fun spawn(
            command: List<String>,
            environment: Map<String, String>,
            workingDir: Path?,
            tmpDir: Path?,
            token: String,
        ): ChildProcess {
            var channel: FrameChannel? = null
            var process: Process? = null
            var spawned = false
            try {
                val opened = FrameChannel(token).also { channel = it }
                // Stdin ends at once, as under Gradle's test task.
                val builder = ProcessBuilder(command + opened.address)
                builder.environment().putAll(environment)
                builder.directory(workingDir?.toFile())
                val started = builder.start().also { process = it }
                started.outputStream.close()
                return ChildProcess(started, opened, tmpDir).also { spawned = true }
            } catch (e: IOException) {
                throw IllegalStateException("Cannot start forked test JVM ${command.first()}: ${e.message}", e)
            } finally {
                if (!spawned) {
                    process?.destroyTree()
                    channel?.close()
                    if (process?.isAlive != true) tmpDir?.toFile()?.deleteRecursively()
                }
            }
        }
    }
}

// Descendants first: a mutant or test may have forked helpers that would otherwise outlive the child.
private fun Process.destroyTree() {
    descendants().forEach { it.destroyForcibly() }
    destroyForcibly().waitFor(KILL_WAIT_MILLIS, TimeUnit.MILLISECONDS)
}
