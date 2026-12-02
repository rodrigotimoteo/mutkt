package com.github.rodrigotimoteo.mutkt.junit.fork

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.Socket

@Timeout(value = 30, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class FrameChannelTest {
    private fun FrameChannel.connect() = Socket(address[0], address[1].toInt())

    @Test
    fun `listens on the IPv4 loopback address, which a child reaches whatever its IPv6 settings`() {
        FrameChannel("t").use { assertEquals("127.0.0.1", it.address[0]) }
    }

    @Test
    fun `closing the channel closes a connection that has not yet presented the token`() {
        val channel = FrameChannel("secret")
        channel.connect().use { silent ->
            silent.soTimeout = 3_000
            // Let the reader take the connection and wait for its hello.
            Thread.sleep(300)

            channel.close()

            // Without the close, the parent keeps it until the 10 s hello wait ends.
            assertEquals(-1, silent.getInputStream().read())
        }
    }

    @Test
    fun `only the connection that presents the token is the child's`() {
        FrameChannel("secret").use { channel ->
            channel.connect().use { other ->
                writeReply(DataOutputStream(other.getOutputStream()), ForkReply.Hello("guess"))
                // Dropped: the parent closes it.
                assertEquals(-1, other.getInputStream().read())
            }
            channel.connect().use { it.getOutputStream().write("GET / HTTP/1.1\r\n\r\n".toByteArray()) }
            channel.connect().use { child ->
                val out = DataOutputStream(child.getOutputStream())
                writeReply(out, ForkReply.Hello("secret"))
                writeReply(out, ForkReply.Ready())
                assertEquals(ForkReply.Ready(), channel.await(10_000))
                channel.send(ForkRequest.Shutdown)
                assertEquals(ForkRequest.Shutdown, readRequest(DataInputStream(child.getInputStream())))
            }
        }
    }
}
