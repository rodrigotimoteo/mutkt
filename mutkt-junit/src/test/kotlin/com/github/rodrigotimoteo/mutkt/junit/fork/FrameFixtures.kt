package com.github.rodrigotimoteo.mutkt.junit.fork

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

/** One frame around the payload [block] writes, as a stream to read it from. */
internal fun frame(block: DataOutputStream.() -> Unit): DataInputStream {
    val payload = ByteArrayOutputStream()
    DataOutputStream(payload).apply(block).flush()
    val bytes = ByteArrayOutputStream()
    DataOutputStream(bytes).apply {
        writeInt(FRAME_MARKER)
        writeInt(payload.size())
        payload.writeTo(this)
    }
    return DataInputStream(ByteArrayInputStream(bytes.toByteArray()))
}

/** The bytes [write] puts on a stream. */
internal fun encode(write: (DataOutputStream) -> Unit): ByteArray =
    ByteArrayOutputStream().also { write(DataOutputStream(it)) }.toByteArray()
