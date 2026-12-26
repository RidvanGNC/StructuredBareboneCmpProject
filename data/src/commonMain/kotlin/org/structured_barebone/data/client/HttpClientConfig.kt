package org.structured_barebone.data.client

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.DefaultRequest
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.plugins.HttpResponseValidator
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logger
import io.ktor.client.plugins.logging.Logging
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import org.structured_barebone.data.model.ProblemDetails
import org.structured_barebone.data.model.ServerException

internal const val STATUS_UPGRADE_REQUIRED = 426

internal val apiJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
    encodeDefaults = true
}

/** Only these methods are repeated after a transient failure; a repeated POST could duplicate its effect. */
private val idempotentMethods = setOf(HttpMethod.Get, HttpMethod.Head, HttpMethod.Options, HttpMethod.Put, HttpMethod.Delete)

/**
 * A request that names a version ([ifMatch]) is not repeated either: when only the answer was lost, the repetition
 * would report a conflict with the user's own change.
 */
private fun mayRepeat(method: HttpMethod, version: String?): Boolean = method in idempotentMethods && version == null

/** JSON, timeouts and the client version header. Also used by the plain client that performs the token refresh. */
fun HttpClientConfig<*>.installBasePlugins(options: HttpClientOptions) {
    install(ContentNegotiation) {
        json(apiJson)
    }
    install(HttpTimeout) {
        connectTimeoutMillis = options.connectTimeoutMillis
        socketTimeoutMillis = options.socketTimeoutMillis
        requestTimeoutMillis = options.requestTimeoutMillis
    }
    install(DefaultRequest) {
        header(HttpDefaults.VERSION_HEADER, AppInfo.headerVersion())
    }
}

/**
 * Full plugin set: base plugins, retry, the session token with its refresh, logging and the response
 * validator that turns problem documents into [ServerException].
 *
 * @param refreshClient builds a client without the session token; see [TokenRefresher].
 */
fun HttpClientConfig<*>.installCommonPlugins(options: HttpClientOptions, refreshClient: () -> HttpClient) {
    installBasePlugins(options)

    install(HttpRequestRetry) {
        maxRetries = options.maxRetries
        retryIf { request, response ->
            mayRepeat(request.method, request.headers[HttpHeaders.IfMatch]) && response.status.value in 502..504
        }
        retryOnExceptionIf { request, cause ->
            mayRepeat(request.method, request.headers[HttpHeaders.IfMatch]) && cause.isNetworkFailure()
        }
        exponentialDelay(base = 2.0, baseDelayMs = options.retryBaseDelayMillis, maxDelayMs = HttpDefaults.RETRY_MAX_DELAY_MS, randomizationMs = options.retryJitterMillis)
    }

    HttpResponseValidator {
        validateResponse { response ->
            if (!response.status.isSuccess()) {
                if (response.status.value == STATUS_UPGRADE_REQUIRED) options.updateGate?.markRequired()
                throw response.toServerException()
            }
        }
        // Wrapped until here so that the retry above does not repeat the refresh.
        handleResponseExceptionWithRequest { cause, _ -> if (cause is RefreshFailedException) throw cause.reason }
    }

    val tokens = options.tokenProvider
    if (tokens != null && options.apiBaseUrl != null && options.sessionMethod != null) {
        install(
            sessionAuth(tokens, ApiRoot(options.apiBaseUrl), options.sessionHeaders) { client ->
                TokenRefresher(tokens, options.sessionMethod, options.updateGate, scope = client, client = refreshClient)
            },
        )
    }

    if (options.enableNetworkLogging) {
        install(Logging) {
            logger = object : Logger {
                override fun log(message: String) {
                    AppLog.d("HTTP: $message")
                }
            }
            level = LogLevel.INFO
            sanitizeHeader { it.equals(HttpHeaders.Authorization, ignoreCase = true) }
        }
    }
}

internal suspend fun HttpResponse.toServerException() =
    ServerException(status.value, parseProblem(bodyAsText()), parseRetryAfter(headers[HttpHeaders.RetryAfter]))

/** Returns the problem document, or null when the body is empty or is not a problem document. */
internal fun parseProblem(body: String): ProblemDetails? {
    if (body.isBlank()) return null
    return try {
        apiJson.decodeFromString<ProblemDetails>(body)
    } catch (e: Exception) {
        null
    }
}

/** Builds a client on the given engine; the refresh client shares the engine. Used by tests. */
fun createHttpClient(engine: HttpClientEngine, options: HttpClientOptions = HttpClientOptions()): HttpClient =
    HttpClient(engine) {
        installCommonPlugins(options) { HttpClient(engine) { installBasePlugins(options) } }
    }

expect fun createHttpClient(options: HttpClientOptions = HttpClientOptions()): HttpClient
