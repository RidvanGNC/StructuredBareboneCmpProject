package org.structured_barebone.packages.images

import com.sun.net.httpserver.HttpServer
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import javax.imageio.ImageIO

/** @property missingBytes the answer promises that many bytes more than it sends, as when the connection breaks. */
class Answer(
    val status: Int = 200,
    val body: ByteArray = ByteArray(0),
    val headers: Map<String, String> = emptyMap(),
    val missingBytes: Int = 0,
)

class ReceivedRequest(val path: String, val query: String?, val headers: Map<String, List<String>>) {
    fun header(name: String): String? = headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value?.first()
}

/** A real server on this computer; [answer] decides, and every request is kept in [requests]. */
class ImageServer(var answer: (ReceivedRequest) -> Answer) : AutoCloseable {
    val requests = CopyOnWriteArrayList<ReceivedRequest>()
    private val threads = Executors.newCachedThreadPool()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = threads
        createContext("/") { exchange ->
            val request = ReceivedRequest(exchange.requestURI.path, exchange.requestURI.rawQuery, exchange.requestHeaders.toMap())
            requests += request
            val answer = answer(request)
            answer.headers.forEach { (name, value) -> exchange.responseHeaders[name] = value }
            exchange.sendResponseHeaders(answer.status, if (answer.body.isEmpty()) -1 else answer.body.size + answer.missingBytes.toLong())
            // Closing an answer that is too short makes the server drop the connection.
            runCatching { exchange.responseBody.use { it.write(answer.body) } }
        }
        start()
    }

    val url = "http://127.0.0.1:${server.address.port}"

    override fun close() {
        server.stop(0)
        threads.shutdownNow()
    }
}

fun png(color: Color, width: Int = 40, height: Int = 20): ByteArray {
    val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
    image.createGraphics().apply { this.color = color; fillRect(0, 0, width, height); dispose() }
    return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
}

fun image(color: Color, width: Int = 40, height: Int = 20) = Answer(body = png(color, width, height), headers = mapOf("Content-Type" to "image/png"))
