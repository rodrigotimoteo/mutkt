package com.github.rodrigotimoteo.mutkt.junit.fork

import com.github.rodrigotimoteo.mutkt.junit.mutantOf
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.assertTimeoutPreemptively
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.time.Duration

// Frames that are torn, malformed or not frames at all.
class ForkFramingTest {
    @Test
    fun `truncated frame is a protocol error`() {
        val bytes = encode { writeRequest(it, ForkRequest.Run(mutantOf(), byteArrayOf(1, 2), 1L)) }
        val input = DataInputStream(ByteArrayInputStream(bytes.copyOf(bytes.size - 1)))
        val error = assertThrows<ForkProtocolException> { readRequest(input) }
        assertTrue("mid-frame" in error.message.orEmpty())
    }

    @Test
    fun `clean end of stream at a frame boundary yields null`() {
        assertNull(readReply(DataInputStream(ByteArrayInputStream(ByteArray(0)))))
        assertNull(readRequest(DataInputStream(ByteArrayInputStream(ByteArray(0)))))
    }

    @Test
    fun `end of stream inside the length header is a torn frame`() {
        val error =
            assertThrows<ForkProtocolException> { readReply(DataInputStream(ByteArrayInputStream(byteArrayOf(0, 0)))) }
        assertTrue("mid-frame" in error.message.orEmpty())
    }

    @Test
    fun `non-positive timeout is rejected on read and construction`() {
        assertThrows<IllegalArgumentException> { ForkRequest.Run(mutantOf(), ByteArray(0), 0L) }
        val input =
            frame {
                writeByte(1)
                repeat(4) { writeInt(1) }
                repeat(4) { writeByte(0) }
                writeInt(0)
            }
        assertThrows<ForkProtocolException> { readRequest(input) }
    }

    @Test
    fun `oversized negative and zero lengths are rejected`() {
        listOf(MAX_FRAME_BYTES + 1, -1, 0).forEach { length ->
            val header =
                encode {
                    it.writeInt(FRAME_MARKER)
                    it.writeInt(length)
                }
            val error = assertThrows<ForkProtocolException> { readReply(DataInputStream(ByteArrayInputStream(header))) }
            assertTrue("the test JVM wrote to the frame channel" in error.message.orEmpty(), error.message)
            assertTrue("frame length $length" in error.message.orEmpty(), error.message)
        }
    }

    // A stream that stays open after the bytes, as a child's does: an unchecked length would wait for its payload.
    @Test
    fun `bytes that are not a frame fail at once on an open stream`() {
        listOf("native noise\n".toByteArray(), byteArrayOf(0, 0, 0, 5, 1, 2, 3, 4)).forEach { bytes ->
            val sink = PipedOutputStream()
            val input = DataInputStream(PipedInputStream(sink))
            sink.write(bytes)
            sink.flush()
            val error =
                assertTimeoutPreemptively(Duration.ofSeconds(5)) {
                    assertThrows<ForkProtocolException> { readReply(input) }
                }
            assertTrue("the test JVM wrote to the frame channel" in error.message.orEmpty(), error.message)
            sink.close()
        }
    }

    @Test
    fun `the parent's bad bytes are named as its own`() {
        val input = DataInputStream(ByteArrayInputStream("noise...".toByteArray()))
        val error = assertThrows<ForkProtocolException> { readRequest(input) }
        assertTrue("the parent JVM wrote to the frame channel" in error.message.orEmpty(), error.message)
    }

    @Test
    fun `unknown tags are rejected`() {
        assertThrows<ForkProtocolException> { readRequest(frame { writeByte(99) }) }
        assertThrows<ForkProtocolException> { readReply(frame { writeByte(99) }) }
        assertThrows<ForkProtocolException> {
            readReply(
                frame {
                    writeByte(2)
                    writeByte(99)
                },
            )
        }
    }

    @Test
    fun `inner length beyond the frame is rejected`() {
        listOf(1000, -5).forEach { length ->
            val input =
                frame {
                    writeByte(2)
                    writeByte(1)
                    writeInt(length)
                }
            assertThrows<ForkProtocolException> { readReply(input) }
        }
    }

    @Test
    fun `trailing bytes are rejected`() {
        assertThrows<ForkProtocolException> {
            readRequest(
                frame {
                    writeByte(2)
                    writeByte(0)
                },
            )
        }
    }

    @Test
    fun `blank operator fails the domain check as a protocol error`() {
        val input =
            frame {
                writeByte(1)
                repeat(4) { writeInt(0) }
            }
        val error = assertThrows<ForkProtocolException> { readRequest(input) }
        assertTrue("Invalid message" in error.message.orEmpty())
    }
}
