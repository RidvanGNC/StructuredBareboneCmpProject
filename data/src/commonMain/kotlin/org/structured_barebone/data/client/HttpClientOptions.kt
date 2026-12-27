package org.structured_barebone.data.client

/** Fixed values of the HTTP client. */
object HttpDefaults {
    const val VERSION_HEADER = "X-Client-Version"
    const val CONNECT_TIMEOUT_MS = 15_000L
    const val SOCKET_TIMEOUT_MS = 30_000L
    const val REQUEST_TIMEOUT_MS = 60_000L

    /** How long a request waits for the token refresh; the refresh itself continues and may take longer. */
    const val REFRESH_WAIT_MS = 10_000L

    /** The probe has a tiny answer, so it gives up long before other requests; the offline notice waits for it. */
    const val PROBE_TIMEOUT_MS = 10_000L
    const val QUICK_PROBE_TIMEOUT_MS = 3_000L
    const val MAX_RETRIES = 2
    const val RETRY_BASE_DELAY_MS = 500L
    const val RETRY_MAX_DELAY_MS = 4_000L
    const val RETRY_JITTER_MS = 1_000L
    const val PROBE_INTERVAL_MS = 30_000L
    const val PROBE_MAX_INTERVAL_MS = 120_000L
}

/**
 * Configuration of the shared HTTP client.
 *
 * @property tokenProvider source of the session token; used together with [apiBaseUrl] and [sessionMethod].
 * @property apiBaseUrl root of the API. The token is sent only to addresses with the same scheme, host and port below
 * this path, whatever another server or a redirect asks for; so is the client version, which needs only this address.
 * @property sessionMethod exchanges a refresh token for a new token pair.
 * @property updateGate receives the "client version no longer supported" signal (HTTP 426) of the API.
 * @property sessionHeaders more headers that go where the token goes.
 * @property enableNetworkLogging logs request lines through [AppLog]; the Authorization header is masked.
 */
data class HttpClientOptions(
    val tokenProvider: TokenProvider? = null,
    val apiBaseUrl: String? = null,
    val sessionMethod: SessionMethod? = null,
    val updateGate: UpdateGate? = null,
    val enableNetworkLogging: Boolean = false,
    val connectTimeoutMillis: Long = HttpDefaults.CONNECT_TIMEOUT_MS,
    val socketTimeoutMillis: Long = HttpDefaults.SOCKET_TIMEOUT_MS,
    val requestTimeoutMillis: Long = HttpDefaults.REQUEST_TIMEOUT_MS,
    val maxRetries: Int = HttpDefaults.MAX_RETRIES,
    val retryBaseDelayMillis: Long = HttpDefaults.RETRY_BASE_DELAY_MS,
    val retryJitterMillis: Long = HttpDefaults.RETRY_JITTER_MS,
    val sessionHeaders: List<SessionHeader> = emptyList(),
)
