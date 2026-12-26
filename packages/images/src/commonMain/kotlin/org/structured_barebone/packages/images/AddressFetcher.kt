package org.structured_barebone.packages.images

import coil3.ImageLoader
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.request.Options
import org.structured_barebone.data.model.ServerException

/** Loads an [ImageAddress]; when the server refuses it, the owner is asked for a new one, once. */
internal class AddressFetcher(
    private val address: ImageAddress,
    private val fetcherFor: (url: String) -> Fetcher,
) : Fetcher {
    override suspend fun fetch(): FetchResult? = try {
        fetcherFor(address.url).fetch()
    } catch (refused: ServerException) {
        if (refused.status != STATUS_FORBIDDEN) throw refused
        val renewed = address.renew?.invoke() ?: throw refused
        fetcherFor(renewed).fetch()
    }

    class Factory(private val fetcherFor: (url: String, options: Options) -> Fetcher) : Fetcher.Factory<ImageAddress> {
        override fun create(data: ImageAddress, options: Options, imageLoader: ImageLoader): Fetcher =
            AddressFetcher(data) { url -> fetcherFor(url, options) }
    }

    private companion object {
        const val STATUS_FORBIDDEN = 403
    }
}
