package org.structured_barebone.data.contract

import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.Serializable
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.RecordVersion
import org.structured_barebone.data.client.Versioned
import org.structured_barebone.data.client.idempotencyKey
import org.structured_barebone.data.client.ifMatch
import org.structured_barebone.data.client.versioned
import org.structured_barebone.data.implementation.BaseRepository
import org.structured_barebone.shared.model.Result

@Serializable
data class CatalogItem(val id: String, val sku: String, val name: String, val price: Double, val currency: String)

@Serializable
data class NewCatalogItem(val sku: String, val name: String, val price: Double, val currency: String)

@Serializable
data class CatalogItemChange(val name: String, val price: Double, val currency: String)

/** The sample module of the backend as a product would use it: the pattern for a record with a version. */
class CatalogItemRepository(private val httpClient: HttpClient, private val config: AppConfig) : BaseRepository() {
    suspend fun create(item: NewCatalogItem, key: String): Result<Versioned<CatalogItem>> = safeCall {
        httpClient.post(config.url("/catalog/items")) {
            idempotencyKey(key)
            contentType(ContentType.Application.Json)
            setBody(item)
        }.versioned()
    }

    suspend fun load(id: String): Result<Versioned<CatalogItem>> = safeCall {
        httpClient.get(config.url("/catalog/items/$id")).versioned()
    }

    suspend fun update(id: String, change: CatalogItemChange, seen: RecordVersion): Result<Versioned<CatalogItem>> = safeCall {
        httpClient.put(config.url("/catalog/items/$id")) {
            ifMatch(seen)
            contentType(ContentType.Application.Json)
            setBody(change)
        }.versioned()
    }

    suspend fun delete(id: String, seen: RecordVersion): Result<Unit> = safeCall {
        httpClient.delete(config.url("/catalog/items/$id")) { ifMatch(seen) }
    }
}
