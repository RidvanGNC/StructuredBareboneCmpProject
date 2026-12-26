package org.structured_barebone.packages.images

import coil3.annotation.ExperimentalCoilApi
import coil3.network.CacheStrategy
import coil3.network.CacheStrategy.ReadResult
import coil3.network.CacheStrategy.WriteResult
import coil3.network.NetworkHeaders
import coil3.network.NetworkRequest
import coil3.network.NetworkResponse
import coil3.request.Options
import io.ktor.http.HttpHeaders
import okio.ByteString.Companion.encodeUtf8
import org.structured_barebone.data.client.TokenProvider

/**
 * The names under which images are cached. Each begins with the number of the session, which is never used twice, so
 * a user cannot get an image of the previous one even when the app was killed before it could delete them.
 */
internal class CacheNames(private val tokens: TokenProvider) {
    class Name(val text: String, val mayBeStored: Boolean)

    fun of(address: ImageAddress): Name = when {
        address.key != null -> Name("${session()}key:${address.key}", mayBeStored = true)
        '?' !in address.url -> Name("${session()}url:${address.url}", mayBeStored = true)
        // A signature must not be a cache key, not even in memory.
        else -> Name("${session()}sha:${address.url.encodeUtf8().sha256().hex()}", mayBeStored = false)
    }

    /** False for an image whose download began in a session that is over. */
    fun belongsToCurrentSession(name: String): Boolean = name.startsWith(session())

    private fun session() = "${tokens.sessionId.value ?: "guest"}|"
}

/**
 * Stores complete images only. (Coil's own strategy also keeps a 404, which would then hide the image for good.) Of the
 * headers only the content type is kept; cookies and addresses do not belong on the disk.
 */
@OptIn(ExperimentalCoilApi::class)
internal class ImageCacheStrategy(private val names: CacheNames) : CacheStrategy {
    override suspend fun read(cacheResponse: NetworkResponse, networkRequest: NetworkRequest, options: Options) =
        ReadResult(cacheResponse)

    override suspend fun write(
        cacheResponse: NetworkResponse?,
        networkRequest: NetworkRequest,
        networkResponse: NetworkResponse,
        options: Options,
    ): WriteResult {
        val forbidden = networkResponse.headers[HttpHeaders.CacheControl].orEmpty().contains("no-store", ignoreCase = true)
        val name = options.diskCacheKey
        if (networkResponse.code != STATUS_OK || forbidden || name == null || !names.belongsToCurrentSession(name)) {
            return WriteResult.DISABLED
        }
        val headers = NetworkHeaders.Builder()
        networkResponse.headers[HttpHeaders.ContentType]?.let { headers[HttpHeaders.ContentType] = it }
        return WriteResult(networkResponse.copy(headers = headers.build()))
    }

    private companion object {
        const val STATUS_OK = 200
    }
}
