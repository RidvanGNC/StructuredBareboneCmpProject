package org.structured_barebone.packages.images

import coil3.network.NetworkClient
import coil3.network.NetworkHeaders
import coil3.network.NetworkRequest
import coil3.network.NetworkResponse
import coil3.network.NetworkResponseBody
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.HttpSendPipeline
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.URLProtocol
import io.ktor.util.AttributeKey
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.cancel
import io.ktor.utils.io.readAvailable
import okio.BufferedSink
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.buffer
import okio.use
import org.structured_barebone.data.client.ApiRoot
import org.structured_barebone.data.client.AppConfig

/**
 * Loads images with the HTTP client of the app, so an image of the own backend gets the session token and its refresh.
 *
 * The rule of [ImageServers] is applied in the send pipeline because every attempt passes there, also each step of a
 * redirect; a header set earlier would otherwise travel on to the server a redirect names.
 */
internal class ImageNetworkClient(private val client: HttpClient, servers: ImageServers) : NetworkClient {
    init {
        client.sendPipeline.intercept(HttpSendPipeline.Before) {
            if (ImageRequestKey in context.attributes) servers.prepare(context)
        }
    }

    override suspend fun <T> executeRequest(request: NetworkRequest, block: suspend (NetworkResponse) -> T): T =
        client.prepareGet(request.url) { attributes.put(ImageRequestKey, Unit) }.execute { block(it.toNetworkResponse()) }

    private suspend fun HttpResponse.toNetworkResponse(): NetworkResponse {
        val headers = NetworkHeaders.Builder()
        this.headers.forEach { name, values -> headers[name] = values }
        return NetworkResponse(
            code = status.value,
            requestMillis = requestTime.timestamp,
            responseMillis = responseTime.timestamp,
            headers = headers.build(),
            body = LimitedBody(bodyAsChannel(), MAX_DOWNLOAD_BYTES),
        )
    }

    private companion object {
        val ImageRequestKey = AttributeKey<Unit>("ImageRequest")
        const val MAX_DOWNLOAD_BYTES = 20L * 1024 * 1024
    }
}

/** Which servers an image may come from, and what they learn about the app. */
internal class ImageServers(config: AppConfig) {
    private val backend = config.apiBaseUrl?.takeIf { config.hasBackend }?.let(::ApiRoot)

    /** Plain http is for development: only an app whose own backend uses it may load images over it. */
    private val allowsHttp = config.apiBaseUrl.orEmpty().startsWith("http://", ignoreCase = true)

    /** Only the own backend gets the headers of the app (token, client version, tenant); see [ApiRoot]. */
    fun prepare(request: HttpRequestBuilder) {
        val protocol = request.url.protocol
        require(protocol == URLProtocol.HTTPS || protocol == URLProtocol.HTTP && allowsHttp) { "Images need an https address" }
        if (backend?.covers(request.url) != true) request.headers.clear()
        request.headers[HttpHeaders.Accept] = "image/*"
    }
}

internal class LimitedBody(private val channel: ByteReadChannel, private val maxBytes: Long) : NetworkResponseBody {
    override suspend fun writeTo(sink: BufferedSink) {
        val chunk = ByteArray(CHUNK_BYTES)
        var total = 0L
        while (true) {
            val count = channel.readAvailable(chunk)
            if (count == -1) break
            total += count
            if (total > maxBytes) throw IOException("The image has more than $maxBytes bytes")
            sink.write(chunk, 0, count)
        }
    }

    override suspend fun writeTo(fileSystem: FileSystem, path: Path) {
        fileSystem.sink(path).buffer().use { writeTo(it) }
    }

    override fun close() = channel.cancel()

    private companion object {
        const val CHUNK_BYTES = 8 * 1024
    }
}
