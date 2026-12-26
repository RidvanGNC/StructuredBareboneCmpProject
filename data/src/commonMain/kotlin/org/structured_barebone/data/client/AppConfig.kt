package org.structured_barebone.data.client

/** Whether the app has user accounts. Independent of where its data comes from, see [AppConfig.apiBaseUrl]. */
enum class AccountMode {
    /** Nobody signs in and the app sends no token. */
    NONE,

    /** The app opens without an account ([SessionState.GUEST]); signing in is possible but not demanded. */
    OPTIONAL,

    /** Without an account the user sees only the sign-in screen. */
    REQUIRED;

    companion object {
        /** Reads the build setting `accountMode`: the name of a mode in any case, or blank for the default (null). */
        fun fromSetting(text: String): AccountMode? = text.trim().ifEmpty { null }?.let { name ->
            requireNotNull(entries.find { it.name.equals(name, ignoreCase = true) }) { "Unknown account mode: '$name'" }
        }
    }
}

/**
 * Deployment settings supplied by the host application. Every API address is built here, from these values.
 *
 * @property apiBaseUrl root of the backend, for example `https://api.example.invalid`. When it is null or blank the
 * app runs without a backend and screens show fixture data.
 * @property apiPrefix versioned prefix of the API below the root.
 * @property identityPath path of the identity module below the prefix. Both paths start with a slash or are empty.
 * @property accountMode the wanted account mode; null means [AccountMode.REQUIRED] with a backend and
 * [AccountMode.NONE] without one. Read [accounts], the mode that applies.
 * @property debugBuild true only for a build that is never given to users. Accounts without a backend are sample
 * accounts with public passwords, so they exist in such a build only.
 */
data class AppConfig(
    val apiBaseUrl: String? = null,
    val apiPrefix: String = "/api/v1",
    val identityPath: String = "/identity",
    val accountMode: AccountMode? = null,
    val debugBuild: Boolean = false,
) {
    init {
        // Without the slash the prefix would become part of the host name, which then receives the credentials.
        require(listOf(apiPrefix, identityPath).all { it.isEmpty() || it.startsWith('/') }) {
            "apiPrefix and identityPath must start with '/': '$apiPrefix', '$identityPath'"
        }
    }

    val hasBackend: Boolean get() = !apiBaseUrl.isNullOrBlank()

    /** The account mode that applies. A release build without a backend has no accounts, whatever [accountMode] says. */
    val accounts: AccountMode
        get() = when {
            hasBackend -> accountMode ?: AccountMode.REQUIRED
            debugBuild -> accountMode ?: AccountMode.NONE
            else -> AccountMode.NONE
        }

    /** True when the app has user accounts, required or optional. */
    val authEnabled: Boolean get() = accounts != AccountMode.NONE

    /** True when the accounts are the made-up ones of `SampleAccounts`. */
    val usesSampleAccounts: Boolean get() = authEnabled && !hasBackend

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
