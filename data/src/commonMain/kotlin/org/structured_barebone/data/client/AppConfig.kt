package org.structured_barebone.data.client

import org.structured_barebone.shared.model.AppLanguage

/** Whether the app has user accounts. Independent of where its data comes from, see [AppConfig.apiBaseUrl]. */
enum class AccountMode {
    /** Nobody signs in and the app sends no token. */
    NONE,

    /**
     * The app opens without an account when the server allows it ([GuestAccess], [SessionState.GUEST]); signing in is
     * possible but not demanded. While the server does not allow it, the same as [REQUIRED].
     */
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
 * @property updateUrl store or download page of this build, opened by the "update required" screen; https only.
 * @property accountMode the wanted account mode; null means [AccountMode.REQUIRED] with a backend and
 * [AccountMode.NONE] without one. Read [accounts], the mode that applies.
 * @property debugBuild true only for a build that is never given to users. Accounts without a backend are sample
 * accounts with public passwords, so they exist in such a build only.
 * @property sessionCheckWaitMillis how long the start waits for the server to confirm a stored session. After that the
 * app opens and the check goes on; a session the server refuses then ends as any other. Also how long the start and a
 * sign-out wait for the guest setting, at the same time; after that guest access counts as closed.
 * @property offlineNotice whether the app says so while the server cannot be reached. It costs a small request every
 * 30 seconds while the app is on the screen.
 * @property linkHost the host name whose `https` links open pages of the app, such as `app.example.invalid`.
 * @property linkScheme a scheme of the app's own, whose links do the same. Any other app can claim the same one, so it is
 * for development and the desktop. Without both the app takes no links.
 * @property defaultLanguage the language until the user picks one.
 */
data class AppConfig(
    val apiBaseUrl: String? = null,
    val apiPrefix: String = "/api/v1",
    val identityPath: String = "/identity",
    val updateUrl: String? = null,
    val accountMode: AccountMode? = null,
    val debugBuild: Boolean = false,
    val sessionCheckWaitMillis: Long = 3_000,
    val offlineNotice: Boolean = false,
    val linkHost: String? = null,
    val linkScheme: String? = null,
    val defaultLanguage: AppLanguage = AppLanguage.SYSTEM,
) {
    init {
        // Without the slash the prefix would become part of the host name, which then receives the credentials.
        require(listOf(apiPrefix, identityPath).all { it.isEmpty() || it.startsWith('/') }) {
            "apiPrefix and identityPath must start with '/': '$apiPrefix', '$identityPath'"
        }
        require(updateUrl == null || updateUrl.startsWith("https://", ignoreCase = true)) { "updateUrl must be https: '$updateUrl'" }
        require(linkHost == null || HOST.matches(linkHost)) { "linkHost must be a host name in lower case and nothing else: '$linkHost'" }
        require(linkScheme == null || SCHEME.matches(linkScheme) && linkScheme !in WEB_SCHEMES) {
            "linkScheme must be a scheme of the app's own in lower case: '$linkScheme'"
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

    val showsOfflineNotice: Boolean get() = offlineNotice && hasBackend

    /** Address of the reachability probe; it lies outside [apiPrefix]. */
    val healthUrl: String get() = root() + "/health/live"

    /** Absolute URL of an API [path] below [apiPrefix], such as `/catalog/items`. */
    fun url(path: String): String = root() + apiPrefix + path

    /** Absolute URL of an endpoint of the identity module; see [IdentityPaths]. */
    fun identityUrl(path: String): String = url(identityPath + path)

    private fun root(): String =
        requireNotNull(apiBaseUrl?.takeIf { it.isNotBlank() }) { "The API base URL is not configured." }.trimEnd('/')

    companion object {
        private val HOST = Regex("[a-z0-9-]+(\\.[a-z0-9-]+)+")
        private val SCHEME = Regex("[a-z][a-z0-9+.-]*")
        private val WEB_SCHEMES = setOf("http", "https")

        /** Reads the build setting `defaultLanguage`: the tag of an [AppLanguage], or blank for the system language. */
        fun languageFromSetting(text: String): AppLanguage = if (text.isBlank()) AppLanguage.SYSTEM else {
            requireNotNull(AppLanguage.entries.find { it.tag == text.trim() }) { "Unknown language: '$text'" }
        }
    }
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
