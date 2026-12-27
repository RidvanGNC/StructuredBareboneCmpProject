package org.structured_barebone.cmp_project

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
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
import kotlinx.coroutines.runBlocking
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.koin.mp.KoinPlatform
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.CurrentUser
import org.structured_barebone.data.client.HttpClientOptions
import org.structured_barebone.data.client.TokenProvider
import org.structured_barebone.data.client.createHttpClient
import org.structured_barebone.data.domain.SecureKeyStore
import org.structured_barebone.data.implementation.InMemorySecureKeyStore
import org.structured_barebone.feature.FeatureModule
import org.structured_barebone.navigation.AppFeature
import org.structured_barebone.navigation.AppFeatures
import org.structured_barebone.navigation.MenuEntry
import org.structured_barebone.navigation.page
import org.structured_barebone.ui.ScreenHeader
import org.structured_barebone.ui.resources.Res as UiRes
import org.structured_barebone.ui.resources.action_refresh
import org.structured_barebone.ui.resources.ic_refresh
import java.io.File
import java.util.Locale
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test

/**
 * The app has opened, but the server has not named the permissions yet: it is slow or cannot be reached. The start page
 * of the feature needs one, so it is not known whether the user may see it.
 */
@OptIn(ExperimentalTestApi::class)
class LateProfileTest {
    private val originalLocale = Locale.getDefault()
    private val main = TestMain()
    private val phone = RecreatableHost()
    private val settings = MapSettings()
    private val secureStore = InMemorySecureKeyStore()
    private val config = AppConfig("https://api.test", sessionCheckWaitMillis = 300)

    /** The answer to the profile request waits for this. */
    @Volatile
    private var profileAnswer = CompletableDeferred(Unit)

    @Volatile
    private var reachable = true

    @Volatile
    private var permissions = """["letters.read"]"""

    private val engine = MockEngine { request ->
        val body = when (request.url.encodedPath.substringAfterLast('/')) {
            "login" -> """{"accessToken":"a","refreshToken":"a"}"""
            "me" -> {
                profileAnswer.await()
                """{"id":"a","email":"a@example.test","permissions":$permissions}"""
            }
            else -> "{}"
        }
        if (reachable) respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        else respond("", HttpStatusCode.InternalServerError)
    }

    private val letters = AppFeature(
        FeatureModule("letters", "1.0.0"),
        pages = listOf(
            page<LettersPage>(permissions = setOf("letters.read")) { _, navigator ->
                Column {
                    ScreenHeader("All letters")
                    Input("filter")
                    TextButton(onClick = { navigator.open(LetterPage(7)) }) { Text("Open letter 7") }
                }
            },
            page<LetterPage>(LettersPage::class, permissions = setOf("letters.read")) { route, navigator ->
                Column {
                    ScreenHeader("Letter", onBack = navigator::back)
                    Text("Letter number ${route.id}")
                    Input("draft")
                }
            },
        ),
        // The label is borrowed: tests have no text resources.
        menu = listOf(MenuEntry(LettersPage, UiRes.string.action_refresh, UiRes.drawable.ic_refresh, order = 1)),
        startPage = LettersPage,
    )

    /** Shows "no [name]" until it is pressed and "a [name]" afterwards. */
    @Composable
    private fun Input(name: String) {
        var text by rememberSaveable { mutableStateOf("no $name") }
        TextButton(onClick = { text = "a $name" }) { Text(text) }
    }

    private fun start() = startApp(config, AppFeatures(baseFeature, listOf(letters))) {
        modules(
            module {
                single<Settings> { settings }
                single<SecureKeyStore> { secureStore }
                single<HttpClient> { createHttpClient(engine, HttpClientOptions(get(), config.apiBaseUrl, get(), maxRetries = 0)) }
            },
        )
    }

    @BeforeTest
    fun setUp() {
        Locale.setDefault(Locale.ENGLISH)
        main.install()
        start()
    }

    @AfterTest
    fun tearDown() {
        main.uninstall(phone.viewModelStores)
        Locale.setDefault(originalLocale)
    }

    private inline fun <reified T : Any> koin(): T = KoinPlatform.getKoin().get()

    private fun storeSession() = runBlocking { koin<TokenProvider>().save("a", "a") }

    private fun DesktopComposeUiTest.show() = setContent { phone.Content { App() } }

    private fun DesktopComposeUiTest.waitForText(text: String) {
        waitUntil("'$text' is shown", timeoutMillis = 5_000) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        waitForIdle()
    }

    private fun DesktopComposeUiTest.assertAbsent(text: String) = onAllNodesWithText(text).assertCountEquals(0)

    private fun DesktopComposeUiTest.press(text: String) {
        onNode(hasText(text) and hasClickAction()).performClick()
        waitForIdle()
    }

    private fun DesktopComposeUiTest.back() {
        onNodeWithContentDescription("Back").performClick()
        waitForIdle()
    }

    private fun DesktopComposeUiTest.waitForMenuEntry(label: String) =
        waitUntil("the menu has '$label'", timeoutMillis = 5_000) {
            onAllNodes(isSelectable() and hasText(label)).fetchSemanticsNodes().isNotEmpty()
        }

    private fun DesktopComposeUiTest.signIn() {
        waitForText("Password")
        onNodeWithText("Email").performTextInput("a@example.test")
        onNodeWithText("Password").performTextInput("secret")
        press("Sign in")
    }

    /** Returns once the app has opened without the profile. */
    private fun DesktopComposeUiTest.restartProcess() {
        runOnIdle {
            stopKoin()
            start()
            phone.restartProcess()
        }
        waitForMenuEntry("Home")
        waitForIdle()
    }

    /** The profile arrives and the app has taken note of it: the menu entry needs the same permission. */
    private fun DesktopComposeUiTest.profileArrives() {
        profileAnswer.complete(Unit)
        waitForMenuEntry("Refresh")
        waitForIdle()
    }

    private fun DesktopComposeUiTest.openLetterWithDraft() {
        storeSession()
        show()
        waitForText("All letters")
        press("no filter")
        press("Open letter 7")
        press("no draft")
    }

    /** The menu finds the pages again only when the start page is still the one that they were opened on. */
    private fun DesktopComposeUiTest.leaveAndReturnThroughTheMenu() {
        press("Profile")
        waitForText("Appearance")
        press("Refresh")
    }

    private fun DesktopComposeUiTest.shot(name: String) {
        val file = File("build/ui-shots/$name.png").also { it.parentFile.mkdirs() }
        ImageIO.write(onRoot().captureToImage().toAwtImage(), "png", file)
    }

    @Test
    fun a_restarted_process_keeps_the_open_pages_and_their_input() = runDesktopComposeUiTest(width = 420, height = 800) {
        openLetterWithDraft()
        profileAnswer = CompletableDeferred()
        restartProcess()
        assertAbsent("Letter number 7")

        profileArrives()

        waitForText("Letter number 7")
        onNodeWithText("a draft").assertExists()
        leaveAndReturnThroughTheMenu()
        onNodeWithText("a draft").assertExists()
        back()
        waitForText("All letters")
        onNodeWithText("a filter").assertExists()
    }

    @Test
    fun a_restarted_process_keeps_the_input_of_the_start_page() = runDesktopComposeUiTest(width = 420, height = 800) {
        storeSession()
        show()
        waitForText("All letters")
        press("no filter")
        profileAnswer = CompletableDeferred()
        restartProcess()

        profileArrives()

        waitForText("All letters")
        onNodeWithText("a filter").assertExists()
        leaveAndReturnThroughTheMenu()
        onNodeWithText("a filter").assertExists()
    }

    @Test
    fun a_restarted_process_leaves_the_pages_when_the_permission_is_gone() = runDesktopComposeUiTest(width = 420, height = 800) {
        openLetterWithDraft()
        profileAnswer = CompletableDeferred()
        permissions = "[]"
        restartProcess()

        profileAnswer.complete(Unit)

        waitForHome()
        assertAbsent("Letter number 7")
    }

    @Test
    fun a_page_opened_during_an_outage_stays_when_the_server_is_back() = runDesktopComposeUiTest(width = 420, height = 800) {
        reachable = false
        storeSession()
        show()
        waitForHome()
        press("Profile")
        waitForText("Appearance")

        reachable = true
        runBlocking { koin<CurrentUser>().refresh() }
        waitForMenuEntry("Refresh")
        waitForIdle()

        onNodeWithText("Appearance").assertExists()
    }

    @Test
    fun a_page_opened_right_after_the_sign_in_stays_when_the_profile_arrives() = runDesktopComposeUiTest(width = 420, height = 800) {
        profileAnswer = CompletableDeferred()
        show()
        signIn()
        waitForHome()
        press("Profile")
        waitForText("Appearance")

        profileArrives()

        onNodeWithText("Appearance").assertExists()
        // What was opened from the other entries is kept too, so the user stays there from now on.
        press("Home")
        waitForHome()
        press("Refresh")
        waitForText("All letters")
    }

    @Test
    fun an_untouched_first_page_moves_to_the_start_page() = runDesktopComposeUiTest(width = 420, height = 800) {
        profileAnswer = CompletableDeferred()
        show()
        signIn()
        waitForHome()

        profileArrives()

        waitForText("All letters")
    }

    @Test
    fun a_page_is_not_refused_while_the_server_cannot_be_reached() = runDesktopComposeUiTest(width = 420, height = 800) {
        openLetterWithDraft()
        reachable = false
        restartProcess()

        waitForText("Try again")
        assertAbsent("This page is not available for your account.")
        shot("page-not-loaded")
        press("Try again")
        waitForText("Try again")

        reachable = true
        press("Try again")

        waitForText("Letter number 7")
        onNodeWithText("a draft").assertExists()
    }
}
