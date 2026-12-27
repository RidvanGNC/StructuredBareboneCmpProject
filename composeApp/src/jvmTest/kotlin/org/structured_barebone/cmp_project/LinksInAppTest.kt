package org.structured_barebone.cmp_project

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import com.russhwolf.settings.MapSettings
import com.russhwolf.settings.Settings
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.koin.mp.KoinPlatform
import org.structured_barebone.data.client.AccountMode
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.AppLog
import org.structured_barebone.data.client.HttpClientOptions
import org.structured_barebone.data.client.LogSink
import org.structured_barebone.data.client.SessionManager
import org.structured_barebone.data.client.TokenProvider
import org.structured_barebone.data.client.createHttpClient
import org.structured_barebone.data.domain.SecureKeyStore
import org.structured_barebone.data.implementation.InMemorySecureKeyStore
import org.structured_barebone.feature.FeatureAccess.Companion.OPEN_TO_GUESTS
import org.structured_barebone.feature.FeatureModule
import org.structured_barebone.navigation.AppFeature
import org.structured_barebone.navigation.AppFeatures
import org.structured_barebone.navigation.AppGate
import org.structured_barebone.navigation.MenuEntry
import org.structured_barebone.navigation.page
import org.structured_barebone.ui.ScreenHeader
import org.structured_barebone.ui.resources.Res as UiRes
import org.structured_barebone.ui.resources.action_refresh
import org.structured_barebone.ui.resources.ic_refresh
import java.io.File
import java.util.Collections
import java.util.Locale
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

@Serializable
data object LettersPage

@Serializable
data class LetterPage(val id: Int)

@Serializable
data object SecretsPage

/**
 * Links through the real start-up and app shell, with a feature that starts on a page of its own: when they open their
 * page, when they wait, and for whom. The rules for the link itself are in `AppLinksTest`; the links of the messages to
 * the user in [AccountPackageTest].
 */
@OptIn(ExperimentalTestApi::class)
class LinksInAppTest {
    private val originalLocale = Locale.getDefault()
    private val main = TestMain()
    private val phone = RecreatableHost()
    private val settings = MapSettings()
    private val secureStore = InMemorySecureKeyStore()
    private val local = AppConfig(linkHost = "app.test")
    private val server = AppConfig("https://api.test", linkHost = "app.test", sessionCheckWaitMillis = 60_000)
    private val guests = server.copy(accountMode = AccountMode.OPTIONAL)

    /** Requests that neither the start nor the sign-in sends. Opening a link must not cause any. */
    private val requests: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    /** The answer to the profile request waits for this. */
    @Volatile
    private var profileAnswer = CompletableDeferred(Unit)

    @Volatile
    private var acceptsSessions = true

    private val engine = MockEngine { request ->
        val path = request.url.encodedPath.removePrefix("/api/v1")
        when (path) {
            "/guest-access" -> respond("""{"enabled":true,"content":[]}""", HttpStatusCode.OK, json)
            "/identity/login" -> respond("""{"accessToken":"a","refreshToken":"a"}""", HttpStatusCode.OK, json)
            "/identity/me" -> {
                profileAnswer.await()
                if (acceptsSessions) {
                    respond("""{"id":"a","email":"a@example.test","permissions":["letters.read"]}""", HttpStatusCode.OK, json)
                } else {
                    respond("", HttpStatusCode.Unauthorized, headersOf(HttpHeaders.WWWAuthenticate, "Bearer"))
                }
            }
            "/identity/refresh" -> respond("""{"status":401,"code":"auth.invalid_refresh_token"}""", HttpStatusCode.Unauthorized, json)
            "/identity/logout" -> respond("", HttpStatusCode.NoContent)
            else -> {
                requests += path
                respond("", HttpStatusCode.NotFound)
            }
        }
    }

    private val letters = AppFeature(
        FeatureModule("letters", "1.0.0"),
        pages = listOf(
            page<LettersPage>(permissions = setOf("letters.read"), links = listOf("/letters")) { _, _ -> ScreenHeader("All letters") },
            page<LetterPage>(LettersPage::class, permissions = setOf("letters.read"), links = listOf("/letters/{id}")) { route, navigator ->
                Column {
                    ScreenHeader("Letter", onBack = navigator::back)
                    Text("Letter number ${route.id}")
                    var draft by rememberSaveable { mutableStateOf("no draft") }
                    TextButton(onClick = { draft = "a draft" }) { Text(draft) }
                }
            },
            page<SecretsPage>(permissions = setOf("secrets.read"), links = listOf("/secrets")) { _, _ -> Text("Secrets") },
        ),
        // The label is borrowed: tests have no text resources.
        menu = listOf(MenuEntry(LettersPage, UiRes.string.action_refresh, UiRes.drawable.ic_refresh, order = 1)),
        startPage = LettersPage,
    )

    private fun start(config: AppConfig, gate: AppGate? = null, feature: AppFeature = letters) =
        startApp(config, AppFeatures(baseFeature, listOf(feature))) {
            modules(
                module {
                    single<Settings> { settings }
                    single<SecureKeyStore> { secureStore }
                    if (gate != null) single { gate }
                    if (config.hasBackend) single<HttpClient> {
                        createHttpClient(engine, HttpClientOptions(get(), config.apiBaseUrl, get(), maxRetries = 0))
                    }
                },
            )
        }

    @BeforeTest
    fun setUp() {
        Locale.setDefault(Locale.ENGLISH)
        main.install()
    }

    @AfterTest
    fun tearDown() {
        AppLog.sink = null
        main.uninstall(phone.viewModelStores)
        Locale.setDefault(originalLocale)
        assertEquals(emptyList(), requests.toList())
    }

    private inline fun <reified T : Any> koin(): T = KoinPlatform.getKoin().get()

    private fun DesktopComposeUiTest.show() = setContent { phone.Content { App() } }

    private fun DesktopComposeUiTest.open(link: String) {
        runOnIdle { openLink(link) }
        waitForIdle()
    }

    private fun DesktopComposeUiTest.waitForText(text: String) {
        waitUntil("'$text' is shown", timeoutMillis = 5_000) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        waitForIdle()
    }

    private fun DesktopComposeUiTest.assertAbsent(text: String) = onAllNodesWithText(text).assertCountEquals(0)

    private fun DesktopComposeUiTest.back() {
        onNodeWithContentDescription("Back").performClick()
        waitForIdle()
    }

    private fun DesktopComposeUiTest.press(text: String) {
        onNode(hasText(text) and hasClickAction()).performClick()
        waitForIdle()
    }

    private fun DesktopComposeUiTest.signIn() {
        waitForText("Password")
        onNodeWithText("Email").performTextReplacement("a@example.test")
        onNodeWithText("Password").performTextReplacement("secret")
        press("Sign in")
    }

    private fun DesktopComposeUiTest.restartProcess(config: AppConfig) {
        runOnIdle {
            stopKoin()
            start(config)
            phone.restartProcess()
        }
        waitForIdle()
    }

    private fun DesktopComposeUiTest.shot(name: String) {
        val file = File("build/ui-shots/$name.png").also { it.parentFile.mkdirs() }
        ImageIO.write(onRoot().captureToImage().toAwtImage(), "png", file)
    }

    @Test
    fun a_link_starts_the_app_on_its_page_and_back_goes_to_the_start_page() = runDesktopComposeUiTest(width = 420, height = 800) {
        start(local)
        openLink("https://app.test/letters/7")
        show()

        waitForText("Letter number 7")
        onNode(isSelectable() and hasText("Refresh")).assertIsSelected()
        back()
        waitForText("All letters")

        // It has been opened; a new activity does not open it again.
        runOnIdle { phone.recreate() }
        waitForText("All letters")
        assertAbsent("Letter number 7")
        restartProcess(local)
        waitForText("All letters")
        assertAbsent("Letter number 7")
    }

    @Test
    fun a_link_opens_on_top_of_the_open_page_which_stays_as_it_is() = runDesktopComposeUiTest(width = 420, height = 800) {
        start(local)
        show()
        waitForText("All letters")
        open("https://app.test/letters/1")
        press("no draft")

        open("https://app.test/letters/2")
        waitForText("Letter number 2")
        // The same link again, for example from a double click, changes nothing.
        open("https://app.test/letters/2")
        back()

        waitForText("Letter number 1")
        onNodeWithText("a draft").assertExists()
        back()
        waitForText("All letters")
    }

    /** Every menu entry keeps the pages opened from it, also below a page of another entry. */
    @Test
    fun the_menu_returns_from_a_linked_page_to_the_input_below_it() = runDesktopComposeUiTest(width = 420, height = 800) {
        start(local)
        show()
        open("https://app.test/letters/1")
        press("no draft")

        for (detour in listOf(false, true)) {
            open("https://app.test/account")
            waitForText("Appearance")
            if (detour) {
                press("Home")
                waitForHome()
            }
            press("Refresh")
            waitForText("Letter number 1")
            onNodeWithText("a draft").assertExists()
        }

        press("Refresh")
        waitForText("All letters")
    }

    /** The server is slow and the app has opened without the permissions. */
    @Test
    fun a_link_waits_for_the_permissions_only_when_its_page_needs_one() = runDesktopComposeUiTest(width = 420, height = 800) {
        profileAnswer = CompletableDeferred()
        start(server.copy(sessionCheckWaitMillis = 300))
        runBlocking { koin<TokenProvider>().save("a", "a") }
        show()
        waitForHome()
        open("https://app.test/letters/7")
        assertAbsent("Letter number 7")

        // It replaces the waiting one.
        open("https://app.test/account")
        waitForText("Appearance")

        profileAnswer.complete(Unit)
        waitUntil("the permissions are known", timeoutMillis = 5_000) {
            onAllNodes(isSelectable() and hasText("Refresh")).fetchSemanticsNodes().isNotEmpty()
        }
        waitForIdle()
        onNodeWithText("Appearance").assertExists()
        assertAbsent("Letter number 7")
    }

    @Test
    fun a_link_that_the_app_does_not_open_says_so_and_changes_nothing() = runDesktopComposeUiTest(width = 420, height = 800) {
        val log = mutableListOf<String>()
        AppLog.sink = LogSink { _, message, cause -> log += "$message $cause" }
        start(local)
        openLink("https://other.test/letters/7?code=hidden#token=hidden")
        show()
        waitForText("This link cannot be opened.")
        waitForText("All letters")
        shot("link-refused")

        for (link in listOf("https://app.test/letters/seven", "https://app.test/unknown", "https://app.test/reset-password#token=hidden")) {
            press("Dismiss")
            open(link)
            waitForText("This link cannot be opened.")
            waitForText("All letters")
        }
        open("https://app.test/letters/7?code=hidden#token=hidden")
        waitForText("Letter number 7")
        assertAbsent("This link cannot be opened.")
        assertEquals(emptyList(), log.filter { "hidden" in it })
    }

    /** The path of the web base. */
    @Test
    fun the_profile_page_of_the_base_has_a_link() = runDesktopComposeUiTest(width = 420, height = 800) {
        start(local)
        show()
        open("https://app.test/account")

        waitForText("Appearance")
        onNode(isSelectable() and hasText("Profile")).assertIsSelected()
    }

    @Test
    fun without_a_link_address_in_the_build_links_do_nothing() = runDesktopComposeUiTest(width = 420, height = 800) {
        start(AppConfig())
        openLink("https://app.test/letters/7")
        show()

        waitForText("All letters")
        assertAbsent("Letter number 7")
        assertAbsent("This link cannot be opened.")
    }

    @Test
    fun a_link_waits_for_the_sign_in() = runDesktopComposeUiTest(width = 420, height = 800) {
        start(server)
        openLink("https://app.test/letters/6")
        show()
        waitForText("Password")
        // A new link replaces the waiting one.
        open("https://app.test/letters/7")
        assertAbsent("Letter number 7")

        // Right after signing in the start page is still another one. When it changes the navigation starts anew.
        profileAnswer = CompletableDeferred()
        signIn()
        waitForHome()
        assertAbsent("Letter number 7")
        profileAnswer.complete(Unit)

        waitForText("Letter number 7")
        back()
        waitForText("All letters")
        assertAbsent("Letter number 6")
    }

    @Test
    fun a_link_waits_for_the_check_of_the_stored_session() = runDesktopComposeUiTest(width = 420, height = 800) {
        profileAnswer = CompletableDeferred()
        start(server)
        runBlocking { koin<TokenProvider>().save("a", "a") }
        openLink("https://app.test/letters/7")
        show()
        waitForIdle()
        assertAbsent("Letter number 7")

        profileAnswer.complete(Unit)

        waitForText("Letter number 7")
    }

    @Test
    fun a_waiting_link_survives_a_restarted_process_and_opens_once() = runDesktopComposeUiTest(width = 420, height = 800) {
        start(server)
        openLink("https://app.test/letters/7")
        show()
        waitForText("Password")
        runOnIdle { phone.recreate() }
        restartProcess(server)
        signIn()
        waitForText("Letter number 7")

        restartProcess(server)
        waitForText("Letter number 7")
        back()
        waitForText("All letters")
        restartProcess(server)
        waitForText("All letters")
        assertAbsent("Letter number 7")
    }

    @Test
    fun a_link_that_opens_the_restarted_app_replaces_the_saved_one() = runDesktopComposeUiTest(width = 420, height = 800) {
        start(server)
        openLink("https://app.test/letters/6")
        show()
        waitForText("Password")
        runOnIdle {
            stopKoin()
            start(server)
            openLink("https://app.test/letters/7")
            phone.restartProcess()
        }
        signIn()

        waitForText("Letter number 7")
        back()
        waitForText("All letters")
    }

    /** Shows its pages once [opened] is set, like the choice of a tenant. */
    private val opened = MutableStateFlow<String?>(null)
    private val gate = AppGate(scope = opened, opened = opened) { Text("Choose first") }

    @Test
    fun a_link_waits_behind_a_gate() = runDesktopComposeUiTest(width = 420, height = 800) {
        start(server, gate)
        openLink("https://app.test/letters/7")
        show()
        signIn()
        waitForText("Choose first")
        assertAbsent("Letter number 7")

        opened.value = "acme"

        waitForText("Letter number 7")
    }

    @Test
    fun a_waiting_link_is_forgotten_when_the_user_signs_out() = runDesktopComposeUiTest(width = 420, height = 800) {
        start(server, gate)
        show()
        signIn()
        waitForText("Choose first")
        open("https://app.test/letters/7")

        runOnIdle { koin<SessionManager>().signOut() }
        signIn()
        waitForText("Choose first")
        opened.value = "acme"

        waitForText("All letters")
        assertAbsent("Letter number 7")
    }

    /** Nobody chose to leave, so the link is still what the person in front of the device wants to see. */
    @Test
    fun a_waiting_link_stays_when_the_session_has_expired() = runDesktopComposeUiTest(width = 420, height = 800) {
        acceptsSessions = false
        start(server)
        runBlocking { koin<TokenProvider>().save("old", "old") }
        openLink("https://app.test/letters/7")
        show()
        waitForText("Your session has expired. Please sign in again.")
        acceptsSessions = true
        signIn()

        waitForText("Letter number 7")
    }

    @Test
    fun a_page_the_user_may_not_see_is_not_opened_by_a_link_either() = runDesktopComposeUiTest(width = 420, height = 800) {
        start(server)
        openLink("https://app.test/secrets")
        show()
        signIn()

        waitForText("This page is not available for your account.")
        assertAbsent("Secrets")
        back()
        waitForText("All letters")
    }

    @Test
    fun a_guest_signs_in_first_and_continues_on_the_page() = runDesktopComposeUiTest(width = 420, height = 800) {
        start(guests)
        openLink("https://app.test/letters/7")
        show()
        waitForText("Password")
        press("Cancel")
        waitForHome()
        assertAbsent("Letter number 7")

        open("https://app.test/letters/7")
        waitForText("Password")
        restartProcess(guests)
        signIn()
        waitForText("Letter number 7")
        back()
        waitForHome()
    }

    @Test
    fun a_guest_sees_an_open_page_at_once_in_place_of_an_open_sign_in() = runDesktopComposeUiTest(width = 420, height = 800) {
        val open = letters.copy(
            pages = letters.pages.filter { it.route != LetterPage::class } +
                page<LetterPage>(guestContent = OPEN_TO_GUESTS, links = listOf("/letters/{id}")) { route, navigator ->
                    ScreenHeader("Open letter ${route.id}", onBack = navigator::back)
                },
        )
        start(guests, feature = open)
        show()
        waitForHome()
        open("https://app.test/letters")
        waitForText("Password")

        open("https://app.test/letters/7")

        waitForText("Open letter 7")
        assertAbsent("Password")
        back()
        waitForHome()
    }
}
