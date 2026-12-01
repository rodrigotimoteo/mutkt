package com.github.rodrigotimoteo.mutkt.junit.fork

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.nio.ByteBuffer

// Frame = marker + int length + payload.
internal const val MAX_FRAME_BYTES: Int = 64 * 1024 * 1024

// Bytes that are not a frame fail on the marker at once, instead of being read as a length and awaiting its payload.
internal const val FRAME_MARKER: Int = 0x4D4B4652

/** Writes the payload [body] writes as one frame and flushes. */
internal fun writeFrame(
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

/** Reads one frame and decodes its payload with [body]; null on a clean end of stream at a frame boundary. */
internal fun <T> readFrame(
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
