package org.structured_barebone.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.shared.model.AppMessage
import org.structured_barebone.shared.model.AppMessages
import org.structured_barebone.shared.model.CodedText
import org.structured_barebone.shared.model.MessageSeverity
import org.structured_barebone.shared.model.TextCodes

/**
 * A link to a page around the sign-in, see [AppFeature.signInLinks].
 *
 * @property text the whole link. It can contain a secret, for example a token to reset a password: keep it in memory only
 * and never log it.
 */
class SignInLink internal constructor(val path: String, val text: String) {
    override fun toString() = path
}

/**
 * The link that opened the app, until something shows its page. There is at most one; a new link replaces it.
 *
 * A link can come from anybody, so it is checked before it is kept: it must have the host or the scheme of [AppConfig]
 * and a path that an installed feature declares, with values of the right type. Anything else gives the user a message
 * that does not say why. A link only opens a page. What the page does with it is up to the user.
 *
 * It waits while nobody is let in and while an [AppGate] is closed. Who signs in next gets it, unless somebody signs out
 * on purpose before: then it is forgotten. The page survives a restarted process, a [SignInLink] does not.
 */
class AppLinks(
    private val features: AppFeatures,
    private val config: AppConfig,
    private val messages: AppMessages,
) {
    private val mutablePage = MutableStateFlow<Any?>(null)
    private val mutableSignIn = MutableStateFlow<SignInLink?>(null)

    /** The route of the page to open. */
    internal val page: StateFlow<Any?> = mutablePage.asStateFlow()

    /** The link for the sign-in screen, which takes it over with [takeSignInLink]. */
    val signIn: StateFlow<SignInLink?> = mutableSignIn.asStateFlow()

    /** Takes a link from the system. The host calls it once for every link, on the main thread. */
    fun open(link: String) {
        if (config.linkHost == null && config.linkScheme == null) return
        val path = pathOf(link) ?: return refuse(TextCodes.LINK_NOT_OPENED)
        // The bare address opens the app, and that has happened.
        if (path.isEmpty()) return
        val signInPath = features.signInPath(path)
        // Only a server can have sent such a link.
        val signInLink = signInPath?.takeIf { config.hasBackend && config.authEnabled }?.let { SignInLink(it, link) }
        val route = if (signInPath == null) features.linkedPage(path) else null
        if (signInLink == null && route == null) return refuse(TextCodes.LINK_NOT_OPENED)
        if (messages.current.value in REFUSALS) messages.dismiss()
        mutableSignIn.value = signInLink
        mutablePage.value = route
    }

    /** The sign-in screen shows the page of the link and keeps what it needs from it. */
    fun takeSignInLink() {
        mutableSignIn.value = null
    }

    /** For somebody who is signed in: a link must not end the session. */
    fun refuseSignInLink() {
        takeSignInLink()
        refuse(TextCodes.LINK_NEEDS_SIGN_OUT)
    }

    fun forget() {
        mutablePage.value = null
        mutableSignIn.value = null
    }

    internal fun opened(route: Any) {
        mutablePage.compareAndSet(route, null)
    }

    /** Keeps a waiting page while the system ends the process. Only the route is saved, not the link. */
    @Composable
    fun SaveWaitingPage() {
        val saver = Saver<Unit, String>(
            save = { page.value?.let(features::encode) },
            restore = { text ->
                // A link that opened the restarted app is newer.
                if (page.value == null && signIn.value == null) mutablePage.value = features.decode(text)
            },
        )
        rememberSaveable(saver = saver) { }
    }

    private fun refuse(code: String) = messages.post(refusal(code))

    /** The segments of the path, or null when the link is not one of this app. */
    private fun pathOf(link: String): List<String>? {
        if (link.length > MAX_LENGTH) return null
        val address = link.substringBefore('#').substringBefore('?')
        val scheme = address.substringBefore("://", missingDelimiterValue = "").lowercase()
        val rest = address.substringAfter("://")
        val path = when (scheme) {
            // Compared as a whole, so a port, a user name or a longer name is another host.
            "https" -> if (rest.substringBefore('/').lowercase() == config.linkHost) rest.substringAfter('/', "") else return null
            config.linkScheme -> rest.removePrefix("/")
            else -> return null
        }.removeSuffix("/")
        if (path.isEmpty()) return emptyList()
        return path.split('/').map { decode(it) ?: return null }
    }

    /**
     * Undoes the percent encoding. A value is often put into the address of a request, so one that could change that
     * address, such as `..` or an encoded slash, is refused like a broken encoding.
     */
    private fun decode(segment: String): String? {
        val text = try {
            ENCODED.replace(segment) { bytes ->
                bytes.value.chunked(3) { it.drop(1).toString().toInt(radix = 16).toByte() }.toByteArray().decodeToString(throwOnInvalidSequence = true)
            }
        } catch (_: CharacterCodingException) {
            return null
        }
        return text.takeIf { it.isNotEmpty() && it != "." && it != ".." && it.none { char -> char.isISOControl() || char in "/\\?#%" } }
    }

    private companion object {
        const val MAX_LENGTH = 2_048
        val ENCODED = Regex("(%[0-9A-Fa-f]{2})+")

        fun refusal(code: String) = AppMessage(MessageSeverity.WARNING, CodedText(code))
        val REFUSALS = listOf(refusal(TextCodes.LINK_NOT_OPENED), refusal(TextCodes.LINK_NEEDS_SIGN_OUT))
    }
}
