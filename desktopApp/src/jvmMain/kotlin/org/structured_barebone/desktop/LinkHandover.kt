package org.structured_barebone.desktop

import org.structured_barebone.data.client.AppLog
import java.io.File
import java.io.IOException
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import kotlin.concurrent.thread
import kotlin.time.TimeMark

/**
 * How a later start of the app reaches the window that is open already: it asks the window to come to the front and gives
 * it the link that Windows started the process with, if any. The two processes meet at a socket file in [directory], the
 * data folder of the app, which only the same user can reach.
 */
class LinkHandover(private val directory: File) {
    private val file = File(directory, "links.sock")

    /**
     * True when the open window is in front and has taken [link], so this process can end. False when nobody listens, the
     * window is closing, or it does not answer before [end].
     */
    fun passOn(link: String?, end: TimeMark): Boolean = unlessImpossible {
        SocketChannel.open(UnixDomainSocketAddress.of(file.toPath())).use { channel ->
            val text = link.orEmpty().toByteArray()
            // The app refuses a link of this length anyway.
            channel.write(ByteBuffer.wrap(text, 0, minOf(text.size, MAX_BYTES)))
            channel.shutdownOutput()
            channel.configureBlocking(false)
            val answer = ByteBuffer.allocate(1)
            while (channel.read(answer) == 0 && end.hasNotPassedNow()) Thread.sleep(ANSWER_POLL_MILLIS)
            answer.position() > 0
        }
    } ?: false

    /**
     * Calls [onStart] with the link, if any, for every later start, on a thread of its own. It returns whether the window
     * is in front now. Only the process that holds the lock of [SingleWindow] listens.
     */
    fun listen(onStart: (link: String?) -> Boolean) {
        val server = unlessImpossible {
            directory.mkdirs()
            // Left over from a crash.
            file.delete()
            ServerSocketChannel.open(StandardProtocolFamily.UNIX).bind(UnixDomainSocketAddress.of(file.toPath()))
        } ?: return
        file.deleteOnExit()
        thread(isDaemon = true, name = "links") {
            while (true) {
                try {
                    server.accept().use { if (onStart(read(it).ifEmpty { null })) it.write(ByteBuffer.wrap(byteArrayOf(1))) }
                } catch (e: Exception) {
                    // The next start must still find somebody who listens.
                    AppLog.w("A later start of the app got no answer", e)
                }
            }
        }
    }

    /** Null when it fails, also because an older Windows (before 10 version 1803) has no socket files at all. */
    private fun <T> unlessImpossible(action: () -> T): T? = try {
        action()
    } catch (_: IOException) {
        null
    } catch (_: UnsupportedOperationException) {
        null
    }

    private fun read(channel: SocketChannel): String {
        val buffer = ByteBuffer.allocate(MAX_BYTES)
        while (buffer.hasRemaining() && channel.read(buffer) >= 0) Unit
        return String(buffer.array(), 0, buffer.position())
    }

    private companion object {
        const val MAX_BYTES = 10_000
        const val ANSWER_POLL_MILLIS = 20L
    }
}
