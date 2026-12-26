package org.structured_barebone.data.client

import io.ktor.client.call.body
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpHeaders
import kotlin.jvm.JvmInline

/** The state of a record the user has seen, as the server named it. Only the server knows what the text means. */
@JvmInline
value class RecordVersion(val etag: String)

/** A record together with the version a later change of it has to name. */
data class Versioned<out T>(val value: T, val version: RecordVersion)

/**
 * Reads the record of a GET, POST or PUT answer with its version (`ETag`).
 *
 * @throws IllegalStateException when the answer has no version: a change of this record could not be protected.
 */
suspend inline fun <reified T> HttpResponse.versioned(): Versioned<T> = Versioned(body<T>(), recordVersion())

@PublishedApi
internal fun HttpResponse.recordVersion(): RecordVersion {
    val etag = checkNotNull(headers[HttpHeaders.ETag]) { "The answer has no ETag header." }
    // A proxy that compresses the answer marks the tag as weak. The server accepts only the strong form it sent.
    return RecordVersion(etag.removePrefix("W/"))
}

/**
 * Makes a PUT, PATCH or DELETE fail with [org.structured_barebone.shared.model.ErrorKind.VERSION_CONFLICT] when the
 * record is no longer the one the user has seen. Such a request is never repeated automatically.
 */
fun HttpRequestBuilder.ifMatch(version: RecordVersion) = header(HttpHeaders.IfMatch, version.etag)
