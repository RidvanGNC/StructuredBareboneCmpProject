package org.structured_barebone.packages.images

import com.sun.net.httpserver.HttpServer
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import javax.imageio.ImageIO

/**
 * @property missingBytes the answer promises that many bytes more than it sends, as when the connection breaks.
 * @property midway runs when the first half of the body has been sent.
 */
class Answer(
    val status: Int = 200,
    val body: ByteArray = ByteArray(0),
    val headers: Map<String, String> = emptyMap(),
    val missingBytes: Int = 0,
    val midway: () -> Unit = {},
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
            runCatching {
                exchange.responseBody.use {
                    val half = answer.body.size / 2
                    it.write(answer.body, 0, half)
                    it.flush()
                    answer.midway()
                    it.write(answer.body, half, answer.body.size - half)
                }
            }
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

/** A photo whose EXIF data says that it has to be turned by 90 degrees, as phones write it. */
fun turnedJpeg(width: Int, height: Int): ByteArray {
    val jpeg = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "jpg", it) }.toByteArray()
    val orientation = byteArrayOf(0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, 6, 0, 0)
    val tiff = "MM".encodeToByteArray() + byteArrayOf(0, 42, 0, 0, 0, 8, 0, 1) + orientation + ByteArray(4)
    val exif = "Exif".encodeToByteArray() + ByteArray(2) + tiff
    val start = byteArrayOf(0xFF.toByte(), 0xD8.toByte())
    return start + byteArrayOf(0xFF.toByte(), 0xE1.toByte(), 0, (exif.size + 2).toByte()) + exif + jpeg.drop(2)
}
