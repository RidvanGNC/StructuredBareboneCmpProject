package org.structured_barebone.packages.images

import coil3.ImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.disk.DiskCache
import coil3.intercept.Interceptor
import coil3.memory.MemoryCache
import coil3.network.ConcurrentRequestStrategy
import coil3.network.ConnectivityChecker
import coil3.network.NetworkFetcher
import coil3.request.CachePolicy
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.serviceLoaderEnabled
import io.ktor.client.HttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.SessionHeader
import org.structured_barebone.data.client.TokenProvider

/** The one image loader of the app with its caches. */
@OptIn(ExperimentalCoilApi::class)
internal class RemoteImages(
    private val platform: ImagePlatform,
    client: HttpClient,
    config: AppConfig,
    tokens: TokenProvider,
    headers: List<SessionHeader>,
) : AutoCloseable {
    private val names = CacheNames(tokens, headers)

    private val network = lazyOf(ImageNetworkClient(client, ImageServers(config)))
    private val cacheStrategy = lazyOf(ImageCacheStrategy(names))
    private val diskCache = platform.folder?.let { DiskCache.Builder().directory(it).maxSizeBytes(MAX_DISK_BYTES).build() }

    val loader: ImageLoader = ImageLoader.Builder(platform.context)
        .serviceLoaderEnabled(false)
        .components {
            add(
                AddressFetcher.Factory { url, options ->
                    NetworkFetcher(
                        url, options, network, lazyOf(diskCache), cacheStrategy,
                        connectivityChecker = lazyOf(ConnectivityChecker.ONLINE),
                        concurrentRequestStrategy = lazyOf(ConcurrentRequestStrategy.UNCOORDINATED),
                    )
                },
            )
            platformDecoders.forEach { add(it) }
            add(Interceptor { chain -> chain.proceed().also { if (it is ErrorResult) forget(it.request) } })
        }
        .memoryCache(::memoryCache)
        .diskCache(diskCache)
        .build()

    fun request(address: ImageAddress, fade: Boolean): ImageRequest {
        val name = names.of(address)
        return ImageRequest.Builder(platform.context)
            .data(address)
            .memoryCacheKey(name.text)
            .diskCacheKey(name.text)
            .diskCachePolicy(if (name.mayBeStored) CachePolicy.ENABLED else CachePolicy.DISABLED)
            .crossfade(fade)
            .build()
    }

    /** Deletes every image from memory and from the device. */
    suspend fun clear() {
        loader.memoryCache?.clear()
        withContext(Dispatchers.IO) { diskCache?.clear() }
    }

    /** What was stored may be no image, for example the sign-in page of a hotel network; the next try asks the server. */
    private suspend fun forget(request: ImageRequest) {
        val name = request.diskCacheKey ?: return
        withContext(Dispatchers.IO) { diskCache?.remove(name) }
    }

    override fun close() {
        loader.shutdown()
        diskCache?.shutdown()
        platform.release()
    }

    /** A share of what the device gives the app, but never more than a few screens full of images need. */
    private fun memoryCache(): MemoryCache {
        val share = MemoryCache.Builder().maxSizePercent(platform.context, MEMORY_SHARE).build()
        return if (share.maxSize <= MAX_MEMORY_BYTES) share else MemoryCache.Builder().maxSizeBytes(MAX_MEMORY_BYTES).build()
    }

    private companion object {
        const val MAX_DISK_BYTES = 100L * 1024 * 1024
        const val MAX_MEMORY_BYTES = 128L * 1024 * 1024
        const val MEMORY_SHARE = 0.15
    }
}
