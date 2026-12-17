package com.github.rodrigotimoteo.mutkt.junit.fork

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.application.port.RunSteps
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.OutputStream
import java.nio.file.Path
import kotlin.time.Duration.Companion.nanoseconds

// Messages inside frames (ForkFraming.kt); a payload starts with a one-byte tag. No Java serialization.
private const val REQUEST_RUN: Int = 1
private const val REQUEST_SHUTDOWN: Int = 2
private const val REQUEST_BASELINE: Int = 3
private const val REPLY_READY: Int = 1
private const val REPLY_RESULT: Int = 2
private const val REPLY_STARTED: Int = 3
private const val REPLY_HELLO: Int = 4
private const val REPLY_FAILED: Int = 5
private const val REPLY_OUT_OF_MEMORY: Int = 6

internal fun writeRequest(
    out: DataOutputStream,
    request: ForkRequest,
) = writeFrame(out) {
    when (request) {
        is ForkRequest.Run -> {
            writeByte(REQUEST_RUN)
            writeMutant(request.mutant)
            writeByteArray(request.bytes)
            writeLong(request.timeoutMillis)
            writeOptional(request.tests) { tests -> writeList(tests) { writeTestId(it) } }
        }
        is ForkRequest.Baseline -> {
            writeByte(REQUEST_BASELINE)
            writeLong(request.timeoutMillis)
            writeOptional(request.probed) { writeString(it.dir.toString()) }
        }
        ForkRequest.Shutdown -> writeByte(REQUEST_SHUTDOWN)
    }
}

/** Returns null on a clean end of stream at a frame boundary. */
internal fun readRequest(input: DataInputStream): ForkRequest? =
    readFrame(input, "the parent JVM") {
        when (val tag = readUnsignedByte()) {
            REQUEST_RUN ->
                ForkRequest.Run(
                    readMutant(),
                    readByteArray(),
                    readLong(),
                    readOptional { readList { readTestId() } },
                )
            REQUEST_BASELINE ->
                ForkRequest.Baseline(
                    readLong(),
                    readOptional {
                        ProbedClasses(Path.of(readString()))
                    },
                )
            REQUEST_SHUTDOWN -> ForkRequest.Shutdown
            else -> throw ForkProtocolException("Unknown request tag $tag")
        }
    }

internal fun writeReply(
    out: DataOutputStream,
    reply: ForkReply,
) = writeFrame(out) { writeReplyBody(reply) }

/** The bytes [reply] takes in its frame. */
internal fun encodedSize(reply: ForkReply): Int =
    DataOutputStream(OutputStream.nullOutputStream()).apply { writeReplyBody(reply) }.size()

private fun DataOutputStream.writeReplyBody(reply: ForkReply) {
    when (reply) {
        is ForkReply.Hello -> {
            writeByte(REPLY_HELLO)
            writeString(reply.token)
        }
        is ForkReply.Ready -> {
            writeByte(REPLY_READY)
            writeInt(reply.protocolVersion)
        }
        ForkReply.Started -> writeByte(REPLY_STARTED)
        is ForkReply.Failed -> {
            writeByte(REPLY_FAILED)
            writeString(reply.summary)
        }
        ForkReply.OutOfMemory -> writeByte(REPLY_OUT_OF_MEMORY)
        is ForkReply.Result -> {
            writeByte(REPLY_RESULT)
            writeOutcome(reply.outcome)
            writeLong(reply.elapsedMillis)
            writeBoolean(reply.retire)
            writeBoolean(reply.dirty)
            writeOptional(reply.coverage) { writeCoverage(it) }
            writeList(reply.failures) { writeOutcome(it) }
            require(reply.failures.isNotEmpty() || reply.traces.isEmpty()) { "Traces travel only with failures" }
            // Only a red baseline has failures, so a mutant's result spends no bytes on traces.
            if (reply.failures.isNotEmpty()) {
                writeList(reply.traces.entries) {
                    writeString(it.key)
                    writeString(it.value)
                }
            }
            writeList(reply.skipped) { writeString(it) }
            writeCounts(reply.aborted)
            writeSteps(reply.steps)
        }
    }
}

/** Returns null on a clean end of stream at a frame boundary. */
internal fun readReply(input: DataInputStream): ForkReply? =
    readFrame(input, "the test JVM") {
        when (val tag = readUnsignedByte()) {
            REPLY_READY -> ForkReply.Ready(readInt())
            REPLY_RESULT -> readResult()
            REPLY_STARTED -> ForkReply.Started
            REPLY_HELLO -> ForkReply.Hello(readString())
            REPLY_FAILED -> ForkReply.Failed(readString())
            REPLY_OUT_OF_MEMORY -> ForkReply.OutOfMemory
            else -> throw ForkProtocolException("Unknown reply tag $tag")
        }
    }

private fun DataInputStream.readResult(): ForkReply.Result {
    val outcome = readOutcome()
    val elapsed = readLong()
    val retire = readBoolean()
    val dirty = readBoolean()
    val coverage = readOptional { readCoverage() }
    val failures =
        readList { readOutcome() as? Outcome.Killed ?: throw ForkProtocolException("A failure must be a kill") }
    val traces = if (failures.isEmpty()) emptyMap() else readList { readString() to readString() }.toMap()
    val skipped = readList { readString() }
    val aborted = readCounts()
    return ForkReply.Result(outcome, elapsed, retire, coverage, failures, traces, skipped, aborted, dirty, readSteps())
}

// Nanoseconds, so that the parent's sums are not off by a truncated millisecond per run.
private fun DataOutputStream.writeSteps(steps: RunSteps) {
    writeLong(steps.childStart.inWholeNanoseconds)
    writeLong(steps.loader.inWholeNanoseconds)
    writeLong(steps.discovery.inWholeNanoseconds)
    writeLong(steps.execute.inWholeNanoseconds)
}

private fun DataInputStream.readSteps() =
    RunSteps(readLong().nanoseconds, readLong().nanoseconds, readLong().nanoseconds, readLong().nanoseconds)
