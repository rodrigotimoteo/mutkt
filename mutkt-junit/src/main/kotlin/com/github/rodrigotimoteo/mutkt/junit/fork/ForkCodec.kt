package com.github.rodrigotimoteo.mutkt.junit.fork

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.file.Path

// Frame = marker + int length + payload; payload starts with a one-byte tag. No Java serialization.
internal const val MAX_FRAME_BYTES: Int = 64 * 1024 * 1024

// Bytes that are not a frame fail on the marker at once, instead of being read as a length and awaiting its payload.
internal const val FRAME_MARKER: Int = 0x4D4B4652

private const val REQUEST_RUN: Int = 1
private const val REQUEST_SHUTDOWN: Int = 2
private const val REQUEST_BASELINE: Int = 3
private const val REPLY_READY: Int = 1
private const val REPLY_RESULT: Int = 2
private const val REPLY_STARTED: Int = 3
private const val REPLY_HELLO: Int = 4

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
        is ForkReply.Result -> {
            writeByte(REPLY_RESULT)
            writeOutcome(reply.outcome)
            writeLong(reply.elapsedMillis)
            writeBoolean(reply.retire)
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
            else -> throw ForkProtocolException("Unknown reply tag $tag")
        }
    }

private fun DataInputStream.readResult(): ForkReply.Result {
    val outcome = readOutcome()
    val elapsed = readLong()
    val retire = readBoolean()
    val coverage = readOptional { readCoverage() }
    val failures =
        readList { readOutcome() as? Outcome.Killed ?: throw ForkProtocolException("A failure must be a kill") }
    val traces = if (failures.isEmpty()) emptyMap() else readList { readString() to readString() }.toMap()
    return ForkReply.Result(outcome, elapsed, retire, coverage, failures, traces, readList { readString() })
}

private fun writeFrame(
    out: DataOutputStream,
    body: DataOutputStream.() -> Unit,
) {
    val buffer = ByteArrayOutputStream()
    DataOutputStream(buffer).apply(body).flush()
    require(buffer.size() <= MAX_FRAME_BYTES) { "Frame of ${buffer.size()} bytes exceeds the $MAX_FRAME_BYTES limit" }
    out.writeInt(FRAME_MARKER)
    out.writeInt(buffer.size())
    buffer.writeTo(out)
    out.flush()
}

private fun <T> readFrame(
    input: DataInputStream,
    sender: String,
    body: DataInputStream.() -> T,
): T? {
    try {
        val stream = ByteArrayInputStream(readPayload(input, sender) ?: return null)
        val result = DataInputStream(stream).body()
        require(stream.available() == 0) { "Frame has ${stream.available()} unexpected trailing bytes" }
        return result
    } catch (e: EOFException) {
        throw ForkProtocolException("Connection closed mid-frame", e)
    } catch (e: IllegalArgumentException) {
        throw ForkProtocolException("Invalid message: ${e.message}", e)
    }
}

private fun readPayload(
    input: DataInputStream,
    sender: String,
): ByteArray? {
    val length = readLength(input, sender) ?: return null
    if (length !in 1..MAX_FRAME_BYTES) throw outsideProtocol(sender, "frame length $length (max $MAX_FRAME_BYTES)")
    return ByteArray(length).also(input::readFully)
}

// Null on a clean end of stream at a frame boundary.
private fun readLength(
    input: DataInputStream,
    sender: String,
): Int? {
    val header = ByteArray(Int.SIZE_BYTES)
    val read = input.readNBytes(header, 0, header.size)
    if (read == 0) return null
    if (read < header.size) throw EOFException()
    val marker = ByteBuffer.wrap(header).int
    if (marker != FRAME_MARKER) throw outsideProtocol(sender, "frame marker 0x%08X".format(marker))
    return input.readInt()
}

private fun outsideProtocol(
    sender: String,
    detail: String,
) = ForkProtocolException("$sender wrote to the frame channel outside the protocol: invalid $detail")
