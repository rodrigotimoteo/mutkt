package com.github.rodrigotimoteo.mutkt.junit.fork

import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.HexFormat
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

private const val TOKEN_BYTES = 32
private const val BACKLOG = 8
private const val HELLO_WAIT_MILLIS = 10_000

// IPv4 by address (a literal needs no lookup): the child may prefer IPv6 or the IPv4 stack (the test task's -D), and
// must reach the same socket.
private val LOOPBACK = InetAddress.getByName("127.0.0.1")

/** A new secret for the startup file; a child presents it so that no other local process takes its frame socket. */
internal fun newToken(): String = HexFormat.of().formatHex(ByteArray(TOKEN_BYTES).also(SecureRandom()::nextBytes))

/**
 * The parent's end of one child's frames: a loopback socket taken by the first connection whose [ForkReply.Hello]
 * carries [token]; any other connection is closed. Replies are read as they come, so none is lost between two waits.
 */
internal class FrameChannel(
    private val token: String,
) : Closeable {
    private val server = ServerSocket(0, BACKLOG, LOOPBACK)
    private val events = LinkedBlockingQueue<Event>()

    @Volatile private var socket: Socket? = null

    // A connection that has not yet presented the token: close() must not wait for its hello timeout.
    @Volatile private var candidate: Socket? = null

    // Used only after the handshake, which needs the child connected.
    private val output by lazy {
        DataOutputStream((socket ?: throw IOException("Child not connected")).getOutputStream().buffered())
    }

    /** The child's arguments that name this socket: host, then port. */
    val address: List<String> = listOf(server.inetAddress.hostAddress, server.localPort.toString())

    /** True once a result asked not to reuse the child (its memory is past the limits) or it reported OutOfMemory. */
    @Volatile var retiring: Boolean = false
        private set

    init {
        thread(isDaemon = true, name = "mutkt-fork-reader") { read() }
    }

    fun send(request: ForkRequest) = writeRequest(output, request)

    /** The next reply, or null after [timeoutMillis] of silence; throws once the channel has ended. */
    fun await(timeoutMillis: Long): ForkReply? =
        when (val event = events.poll(timeoutMillis, TimeUnit.MILLISECONDS)) {
            null -> null
            is Event.Reply -> event.reply
            is Event.Closed -> throw event.cause ?: IOException("Child closed its output")
        }

    /** Takes no further connection; one already taken is still read to its end. */
    fun stopAccepting() = closeQuietly(server)

    override fun close() {
        listOfNotNull(server, socket, candidate).forEach(::closeQuietly)
    }

    private fun read() {
        val end =
            try {
                val input = accept()
                while (true) {
                    val reply = readReply(input) ?: break
                    // A child that ran out of memory exits after its frame.
                    if (reply is ForkReply.OutOfMemory || (reply is ForkReply.Result && reply.retire)) retiring = true
                    events.put(Event.Reply(reply))
                }
                Event.Closed(null)
            } catch (e: IOException) {
                Event.Closed(e)
            } catch (e: ForkProtocolException) {
                Event.Closed(e)
            } finally {
                socket?.let(::closeQuietly)
            }
        events.put(end)
    }

    private fun accept(): DataInputStream {
        while (true) {
            val next = server.accept()
            candidate = next
            val input = DataInputStream(next.getInputStream().buffered())
            if (presentsToken(next, input)) {
                stopAccepting()
                next.tcpNoDelay = true
                socket = next
                candidate = null
                return input
            }
            candidate = null
            closeQuietly(next)
        }
    }

    // Silent, garbage or another token: not this channel's child.
    private fun presentsToken(
        candidate: Socket,
        input: DataInputStream,
    ): Boolean =
        try {
            candidate.soTimeout = HELLO_WAIT_MILLIS
            val hello = readReply(input) as? ForkReply.Hello
            candidate.soTimeout = 0
            hello != null && MessageDigest.isEqual(hello.token.toByteArray(), token.toByteArray())
        } catch (_: IOException) {
            false
        } catch (_: ForkProtocolException) {
            false
        }

    private sealed interface Event {
        data class Reply(
            val reply: ForkReply,
        ) : Event

        data class Closed(
            val cause: Exception?,
        ) : Event
    }
}

internal fun closeQuietly(resource: Closeable) {
    try {
        resource.close()
    } catch (_: IOException) {
        // Nothing left to release.
    }
}
