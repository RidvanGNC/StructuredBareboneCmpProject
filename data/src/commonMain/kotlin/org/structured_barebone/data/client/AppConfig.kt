package org.structured_barebone.data.client

/**
 * Deployment settings supplied by the host application. Every API address is built here, from these values.
 *
 * @property apiBaseUrl root of the backend, for example `https://api.example.invalid`. When it is null or blank the
 * app runs without a backend: the sign-in gate is off and screens show fixture data.
 * @property apiPrefix versioned prefix of the API below the root.
 * @property identityPath path of the identity module below the prefix. Both paths start with a slash or are empty.
 * @property updateUrl store or download page of this build, opened by the "update required" screen; https only.
 */
data class AppConfig(
    val apiBaseUrl: String? = null,
    val apiPrefix: String = "/api/v1",
    val identityPath: String = "/identity",
    val updateUrl: String? = null,
) {
    init {
        // Without the slash the prefix would become part of the host name, which then receives the credentials.
        require(listOf(apiPrefix, identityPath).all { it.isEmpty() || it.startsWith('/') }) {
            "apiPrefix and identityPath must start with '/': '$apiPrefix', '$identityPath'"
        }
        require(updateUrl == null || updateUrl.startsWith("https://", ignoreCase = true)) { "updateUrl must be https: '$updateUrl'" }
    }

    val authEnabled: Boolean get() = !apiBaseUrl.isNullOrBlank()

    /** Absolute URL of an API [path] below [apiPrefix], such as `/catalog/items`. */
    fun url(path: String): String {
        val base = requireNotNull(apiBaseUrl?.takeIf { it.isNotBlank() }) { "The API base URL is not configured." }
        return base.trimEnd('/') + apiPrefix + path
    }

    /** Absolute URL of an endpoint of the identity module; see [IdentityPaths]. */
    fun identityUrl(path: String): String = url(identityPath + path)
}

/**
 * Identity endpoints for native clients; see `contracts/backend/v1.json`. The `/browser` variants keep the refresh
 * token in a cookie and are for web pages only.
 */
object IdentityPaths {
    const val LOGIN = "/login"
    const val REFRESH = "/refresh"
    const val LOGOUT = "/logout"
    const val ME = "/me"
}
