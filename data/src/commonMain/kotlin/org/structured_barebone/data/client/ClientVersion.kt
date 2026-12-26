package org.structured_barebone.data.client

import io.ktor.client.plugins.api.Send
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.http.HttpStatusCode

/**
 * Tells the [api] which version of the app asks, and opens [updateGate] when the API no longer serves it (HTTP 426).
 * Another server, also one that a redirect names, neither gets the version nor can block the app.
 */
internal fun clientVersion(api: ApiRoot, updateGate: UpdateGate?) = createClientPlugin("ClientVersion") {
    // Runs for every attempt: retries and redirects pass here again, each checked by its own address.
    on(Send) { request ->
        if (!api.covers(request.url)) return@on proceed(request)
        request.headers[HttpDefaults.VERSION_HEADER] = AppInfo.headerVersion()
        try {
            proceed(request).also { if (it.response.status == HttpStatusCode.UpgradeRequired) updateGate?.markRequired() }
        } finally {
            // Nothing that copies the request later may carry it on.
            request.headers.remove(HttpDefaults.VERSION_HEADER)
        }
    }
}
