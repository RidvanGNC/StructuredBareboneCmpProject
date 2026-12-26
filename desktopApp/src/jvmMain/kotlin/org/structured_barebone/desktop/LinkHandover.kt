package org.structured_barebone.desktop

import java.io.File
import java.io.IOException
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import kotlin.concurrent.thread

/**
 * Windows starts a new process for every link with the app's own scheme. This gives the link to the window that is open
 * already. The two processes meet at a socket file in [directory], the data folder of the app, which only the same user can
 * reach. When that does not work, for example because the path is too long for a socket, the link opens a second window.
 */
class LinkHandover(private val directory: File) {
    private val file = File(directory, "links.sock")

    /** True when an open window has taken [link], so this process can end. */
    fun passOn(link: String): Boolean = unlessImpossible {
        SocketChannel.open(UnixDomainSocketAddress.of(file.toPath())).use { it.write(ByteBuffer.wrap(link.toByteArray())) }
    } != null

    /** Calls [onLink] on a thread of its own for every link of a later process, unless another window does that already. */
    fun listen(onLink: (String) -> Unit) {
        // The empty text only asks whether somebody listens; without one the file is left over from a crash.
        if (passOn("")) return
        val server = unlessImpossible {
            directory.mkdirs()
            file.delete()
            ServerSocketChannel.open(StandardProtocolFamily.UNIX).bind(UnixDomainSocketAddress.of(file.toPath()))
        } ?: return
        file.deleteOnExit()
        thread(isDaemon = true, name = "links") {
            while (true) {
                val link = try {
                    server.accept().use(::read)
                } catch (_: IOException) {
                    continue
                }
                if (link.isNotEmpty()) onLink(link)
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

    /** The app refuses a longer link anyway. */
    private fun read(channel: SocketChannel): String {
        val buffer = ByteBuffer.allocate(MAX_BYTES)
        while (buffer.hasRemaining() && channel.read(buffer) >= 0) Unit
        return String(buffer.array(), 0, buffer.position())
    }

    private companion object {
        const val MAX_BYTES = 10_000
    }
}
