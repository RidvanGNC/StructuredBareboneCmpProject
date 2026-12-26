package org.structured_barebone.data.client

import io.ktor.client.request.HttpRequestBuilder
import io.ktor.util.AttributeKey

/**
 * A header that belongs to the session like the token does: it goes with every request of the signed-in user to the
 * API and to no other address; [withoutSessionHeaders] marks the exceptions. A feature registers its own in Koin, under a name of its own:
 * `single<SessionHeader>(named("notes")) { NotesHeader() }`. It must not need the `HttpClient`, which reads the list.
 */
interface SessionHeader {
    val name: String

    /**
     * Asked once, when a request starts; every repetition of the request carries the same value. Null sends no header.
     *
     * @param sessionId the session the request belongs to.
     */
    fun valueFor(sessionId: Long): String?

    /** The server answered 403 to a request that carried [value]. Must return at once. */
    fun onForbidden(value: String) {}
}

internal val WithoutSessionHeadersKey = AttributeKey<Unit>("WithoutSessionHeaders")

/** For a request that must succeed whatever the headers say, such as the one that ends the session. The token stays. */
fun HttpRequestBuilder.withoutSessionHeaders() = attributes.put(WithoutSessionHeadersKey, Unit)
