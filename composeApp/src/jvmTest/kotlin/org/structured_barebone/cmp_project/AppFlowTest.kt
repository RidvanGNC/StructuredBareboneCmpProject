package org.structured_barebone.cmp_project

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.LocalPlatformWindowInsets
import androidx.compose.ui.platform.PlatformInsets
import androidx.compose.ui.platform.PlatformWindowInsets
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.russhwolf.settings.MapSettings
import com.russhwolf.settings.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.context.stopKoin
import org.koin.core.qualifier.named
import org.koin.dsl.module
import org.koin.mp.KoinPlatform
import org.structured_barebone.cmp_project.resources.Res
import org.structured_barebone.cmp_project.resources.update_required_title
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.InMemoryTokenProvider
import org.structured_barebone.data.client.TokenProvider
import org.structured_barebone.data.client.UpdateGate
import org.structured_barebone.data.domain.AuthRepository
import org.structured_barebone.data.domain.LanguageRepository
import org.structured_barebone.data.domain.SecureKeyStore
import org.structured_barebone.data.implementation.InMemorySecureKeyStore
import org.structured_barebone.data.model.UserProfile
import org.structured_barebone.feature.FeatureModule
import org.structured_barebone.navigation.AppFeature
import org.structured_barebone.navigation.AppFeatures
import org.structured_barebone.navigation.MenuEntry
import org.structured_barebone.navigation.page
import org.structured_barebone.shared.model.AppError
import org.structured_barebone.shared.model.AppLanguage
import org.structured_barebone.shared.model.AppMessage
import org.structured_barebone.shared.model.AppMessages
import org.structured_barebone.shared.model.ErrorKind
import org.structured_barebone.shared.model.MessageSeverity
import org.structured_barebone.shared.model.Result
import org.structured_barebone.ui.MessageTexts
import org.structured_barebone.viewmodel.LanguageViewModel
import org.structured_barebone.shared.model.ThemeMode
import java.io.File
import java.util.Locale
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private class ProbeViewModel(private val onReleased: () -> Unit) : ViewModel() {
    override fun onCleared() = onReleased()
}

/**
 * Drives the real app shell with a fake backend: sign-in gate, navigation, sign-out, session expiry, language
 * change and the update gate. Screenshots of the main states are written to `build/ui-shots` for review.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class AppFlowTest {
    private val originalLocale = Locale.getDefault()
    private val tokens = InMemoryTokenProvider()
    private val updateGate = UpdateGate()
    private val phone = RecreatableHost()

    private inner class FakeAuth : AuthRepository {
        var accepted = "secret"
        var answerDelay = 0L
        var rejection = AppError(ErrorKind.UNAUTHORIZED, code = "auth.invalid_credentials")
        override suspend fun login(email: String, password: String): Result<Unit> {
            delay(answerDelay)
            if (password != accepted) return Result.Error(rejection)
            tokens.save("access:$email", "refresh:$email")
            return Result.Success(Unit)
        }

        override suspend fun profile(): Result<UserProfile> {
            val email = tokens.accessToken().orEmpty().substringAfter(":")
            return Result.Success(UserProfile(email, email, if (email == "user@example.test") "Sample User" else "Other User"))
        }
    }

    private val auth = FakeAuth()

    private fun start(config: AppConfig, features: List<AppFeature> = emptyList()) {
        startApp(config, AppFeatures(baseFeature, features)) {
            modules(
                module {
                    single<Settings> { MapSettings() }
                    single<SecureKeyStore> { InMemorySecureKeyStore() }
                    single<TokenProvider> { tokens }
                    single<AuthRepository> { auth }
                    single { updateGate }
                },
            )
        }
    }

    @BeforeTest
    fun setUp() {
        Locale.setDefault(Locale.ENGLISH)
        // Lifecycle code insists on the main thread; an unconfined Main lets the test thread qualify.
        Dispatchers.setMain(Dispatchers.Unconfined)
    }

    @AfterTest
    fun tearDown() {
        // Clear the view models while Main still exists: cancelling their scopes dispatches to it.
        phone.viewModelStore.clear()
        stopKoin()
        Dispatchers.resetMain()
        Locale.setDefault(originalLocale)
    }

    private fun DesktopComposeUiTest.show() = setContent { phone.Content { App() } }

    /** A screen reader speaks the node when it appears or changes, without the user moving to it. */
    private val isAnnounced = SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)

    private fun DesktopComposeUiTest.shot(name: String) {
        val file = File("build/ui-shots/$name.png").also { it.parentFile.mkdirs() }
        ImageIO.write(onRoot().captureToImage().toAwtImage(), "png", file)
    }

    private fun DesktopComposeUiTest.signIn(password: String = "secret", email: String = "user@example.test") {
        onNodeWithText("Email").performTextInput(email)
        onNodeWithText("Password").performTextInput(password)
        onNode(hasText("Sign in") and hasClickAction()).performClick()
    }

    /** From the profile screen: the row, then the confirmation. */
    private fun DesktopComposeUiTest.signOut() {
        onNode(hasText("Sign out") and hasClickAction()).performClick()
        waitForText("Sign out?")
        val signOutNodes = onAllNodesWithText("Sign out")
        signOutNodes[signOutNodes.fetchSemanticsNodes().size - 1].performClick()
        waitForText("Email")
    }

    private fun DesktopComposeUiTest.waitForText(text: String) =
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun without_a_backend_the_app_opens_on_the_home_screen() = runDesktopComposeUiTest(width = 420, height = 800) {
        start(AppConfig())
        show()

        waitForText("Operations Workspace")
        onAllNodesWithText("Email").assertCountEquals(0)
        shot("home-compact")
    }

    @Test
    fun every_window_width_has_its_own_layout() {
        listOf(420 to "compact", 700 to "medium", 1300 to "expanded").forEach { (width, name) ->
            runDesktopComposeUiTest(width = width, height = 800) {
                start(AppConfig())
                show()
                waitForText("Operations Workspace")

                val menuEntry = onNode(hasText("Profile") and hasClickAction()).fetchSemanticsNode().boundsInRoot
                if (width == 420) assertTrue(menuEntry.top > 700, "Phones have a bottom bar") else assertTrue(menuEntry.right < 100, "Wider windows have a side rail")
                shot("home-$name")
            }
            tearDown()
            setUp()
        }
    }

    @Test
    fun sign_in_then_navigate_then_sign_out() = runDesktopComposeUiTest(width = 420, height = 800) {
        start(AppConfig("https://api.test"))
        show()

        waitForText("Email")
        shot("login-compact")
        signIn()
        waitForText("Operations Workspace")

        onNodeWithText("Profile").performClick()
        waitForText("Appearance")
        waitForText("Sample User")
        shot("profile-compact")

        signOut()

        onAllNodesWithText("Your session has expired. Please sign in again.").assertCountEquals(0)
    }

    @Test
    fun wrong_credentials_show_a_clear_message_and_keep_the_form() = runDesktopComposeUiTest(width = 420, height = 800) {
        start(AppConfig("https://api.test"))
        show()

        waitForText("Email")
        signIn(password = "wrong")

        waitForText("The email or password is incorrect.")
        onNodeWithText("The email or password is incorrect.").assert(isAnnounced)
        assertTrue(onAllNodesWithText("Email").fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun a_session_that_ends_by_itself_returns_to_sign_in_with_a_message() = runDesktopComposeUiTest(width = 420, height = 800) {
        start(AppConfig("https://api.test"))
        show()
        waitForText("Email")
        signIn()
        waitForText("Operations Workspace")

        runOnIdle { runBlocking { tokens.clear() } }

        waitForText("Your session has expired. Please sign in again.")
        onNode(isAnnounced and hasText("Your session has expired. Please sign in again.")).assertExists()
        assertTrue(onAllNodesWithText("Email").fetchSemanticsNodes().isNotEmpty())
        shot("session-expired")
    }

    @Test
    fun changing_the_language_keeps_the_user_on_the_same_screen() = runDesktopComposeUiTest(width = 1100, height = 800) {
        start(AppConfig())
        show()
        waitForText("Operations Workspace")

        onNodeWithText("Profile").performClick()
        waitForText("Appearance")
        shot("profile-wide")
        onNode(hasText("Türkçe") and hasClickAction()).performClick()

        waitForText("Görünüm")
        onAllNodesWithText("Operations Workspace").assertCountEquals(0)
        shot("profile-turkish")
    }

    @Test
    fun the_next_user_starts_on_the_start_screen_with_their_own_data() = runDesktopComposeUiTest(width = 420, height = 800) {
        start(AppConfig("https://api.test"))
        show()
        waitForText("Email")
        signIn()
        waitForText("Operations Workspace")
        onNodeWithText("Profile").performClick()
        waitForText("Sample User")

        signOut()

        onAllNodesWithText("user@example.test").assertCountEquals(0)
        shot("login-after-sign-out")
        signIn(email = "other@example.test")
        waitForText("Operations Workspace")
        onNodeWithText("Profile").performClick()
        waitForText("Other User")
        onAllNodesWithText("Sample User").assertCountEquals(0)
    }

    @Test
    fun the_screens_of_a_user_are_released_when_the_session_ends() = runDesktopComposeUiTest(width = 420, height = 800) {
        var released = 0
        start(AppConfig("https://api.test"), listOf(feature { viewModel { ProbeViewModel { released++ } } }))
        show()
        waitForText("Email")
        signIn()
        waitForText("Operations Workspace")
        onAllNodesWithText("Home")[1].performClick()
        waitForIdle()

        runOnIdle { runBlocking { tokens.clear() } }
        waitForText("Email")

        assertEquals(1, released)
    }

    @Test
    fun changing_the_language_keeps_what_the_user_entered() = runDesktopComposeUiTest(width = 1100, height = 800) {
        start(
            AppConfig(),
            listOf(
                feature {
                    var note by rememberSaveable { mutableStateOf("empty") }
                    val language: LanguageViewModel = koinViewModel()
                    Column {
                        Text(note, Modifier.clickable { note = "typed" })
                        Text("switch", Modifier.clickable { language.select(AppLanguage.TURKISH) })
                    }
                },
            ),
        )
        show()
        waitForText("Operations Workspace")
        onAllNodesWithText("Home")[1].performClick()
        waitForText("empty")
        onNodeWithText("empty").performClick()
        waitForText("typed")

        onNodeWithText("switch").performClick()
        waitForText("Profil")

        onAllNodesWithText("typed").assertCountEquals(1)
    }

    @Test
    fun an_activity_recreation_keeps_the_form_the_screen_and_its_state() = runDesktopComposeUiTest(width = 420, height = 800) {
        start(
            AppConfig("https://api.test"),
            listOf(
                feature {
                    var note by rememberSaveable { mutableStateOf("empty") }
                    Text(note, Modifier.clickable { note = "typed" })
                },
            ),
        )
        show()
        waitForText("Email")
        onNodeWithText("Email").performTextInput("user@example.test")

        runOnIdle { phone.recreate() }

        waitForText("user@example.test")
        onNodeWithText("Password").performTextInput("secret")
        onNode(hasText("Sign in") and hasClickAction()).performClick()
        waitForText("Operations Workspace")
        onAllNodesWithText("Home")[1].performClick()
        waitForText("empty")
        onNodeWithText("empty").performClick()
        waitForText("typed")

        runOnIdle { phone.recreate() }

        waitForText("typed")
    }

    @Test
    fun a_refused_sign_in_blames_the_password_only_when_the_server_does() = runDesktopComposeUiTest(width = 420, height = 800) {
        start(AppConfig("https://api.test"))
        show()
        waitForText("Email")
        auth.rejection = AppError(ErrorKind.UNAUTHORIZED, code = "auth.unauthenticated")

        signIn(password = "wrong")

        waitForText("The server did not accept the sign-in request. The app may be set up for a different server.")
        onAllNodesWithText("The email or password is incorrect.").assertCountEquals(0)
        shot("login-refused")
    }

    @Test
    fun an_unconfirmed_address_is_named_as_the_reason() = runDesktopComposeUiTest(width = 420, height = 800) {
        start(AppConfig("https://api.test"))
        show()
        waitForText("Email")
        auth.rejection = AppError(ErrorKind.FORBIDDEN, code = "auth.email_not_confirmed", status = 403)

        signIn(password = "right but unconfirmed")

        waitForText("This email address has not been confirmed yet. Follow the instructions in the message we sent to it.")
        onAllNodesWithText("You are not allowed to do this.").assertCountEquals(0)
        shot("login-unconfirmed")
    }

    @Serializable
    data object NotesPage

    /** A feature with one page, whose menu entry borrows the label and icon of the first base entry. */
    private fun feature(content: @Composable () -> Unit) = AppFeature(
        module = FeatureModule("notes", "1.0.0", listOf("list")),
        pages = listOf(page<NotesPage>(featureId = "list") { _, _ -> content() }),
        menu = listOf(baseFeature.menu.first().let { MenuEntry(NotesPage, it.label, it.icon, featureId = "list") }),
    )

    @Test
    fun enter_signs_in() = runDesktopComposeUiTest(width = 420, height = 800) {
        start(AppConfig("https://api.test"))
        show()
        waitForText("Email")
        onNodeWithText("Email").performTextInput("user@example.test")
        onNodeWithText("Password").performTextInput("secret")

        onNodeWithText("Password").performKeyInput { pressKey(Key.Enter) }

        waitForText("Operations Workspace")
    }

    @Test
    fun after_a_refused_sign_in_the_user_types_on_in_the_same_field() = runDesktopComposeUiTest(width = 420, height = 800) {
        start(AppConfig("https://api.test"))
        show()
        waitForText("Email")
        auth.answerDelay = 200
        onNodeWithText("Email").performTextInput("user@example.test")
        onNodeWithText("Password").performTextInput("wrong")

        onNodeWithText("Password").performKeyInput { pressKey(Key.Enter) }

        waitForText("The email or password is incorrect.")
        onNodeWithText("Password").assertIsFocused()
    }

    @Test
    fun enter_in_an_incomplete_form_marks_what_is_missing() = runDesktopComposeUiTest(width = 420, height = 800) {
        start(AppConfig("https://api.test"))
        show()
        waitForText("Email")
        onNodeWithText("Email").performTextInput("user@example.test")

        onNodeWithText("Email").performKeyInput { pressKey(Key.Enter) }

        waitForText("This field is required.")
        onNodeWithText("Password").assert(hasError)
        onNodeWithText("Email").assert(!hasError)
    }

    @Test
    fun a_field_the_server_refuses_is_marked_on_the_sign_in_form() = runDesktopComposeUiTest(width = 420, height = 800) {
        start(AppConfig("https://api.test"))
        show()
        waitForText("Email")
        auth.rejection = AppError(ErrorKind.VALIDATION, code = "validation.failed", fieldErrors = mapOf("email" to listOf("Text of the server")))

        signIn(password = "wrong")

        waitForText("Check this value.")
        onNodeWithText("Email").assert(hasError)
        onNodeWithText("Password").assert(!hasError)
        shot("login-field-error")
    }

    @Test
    fun a_success_message_changes_with_the_language() = runDesktopComposeUiTest(width = 420, height = 800) {
        start(AppConfig())
        show()
        waitForText("Operations Workspace")

        runOnIdle { KoinPlatform.getKoin().get<AppMessages>().post(AppMessage.success()) }
        waitForText("Saved.")
        shot("message-success")

        runOnIdle { KoinPlatform.getKoin().get<LanguageRepository>().select(AppLanguage.TURKISH) }
        waitForText("Kaydedildi.")
        onAllNodesWithText("Saved.").assertCountEquals(0)
    }

    @Test
    fun a_feature_registers_texts_for_its_own_messages() = runDesktopComposeUiTest(width = 420, height = 800) {
        start(AppConfig())
        KoinPlatform.getKoin().loadModules(
            listOf(module { single(named("notes")) { MessageTexts(mapOf("notes.archived" to Res.string.update_required_title)) } }),
        )
        show()
        waitForText("Operations Workspace")

        runOnIdle { KoinPlatform.getKoin().get<AppMessages>().post(AppMessage.success("notes.archived")) }

        waitForText("Update required")
    }

    private val hasError = SemanticsMatcher.keyIsDefined(SemanticsProperties.Error)


    @Test
    fun the_chosen_theme_and_language_are_announced_as_selected() = runDesktopComposeUiTest(width = 420, height = 800) {
        start(AppConfig())
        show()
        waitForText("Operations Workspace")
        onNodeWithText("Profile").performClick()
        waitForText("Appearance")

        val choices = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
        onAllNodes(choices).assertCountEquals(ThemeMode.entries.size + AppLanguage.entries.size)
        onNode(choices and hasText("Dark")).assertIsNotSelected().performClick()
        onNode(choices and hasText("Dark")).assertIsSelected()
        onNode(choices and hasText("Light")).assertIsNotSelected()
        onNode(choices and hasText("English")).assertIsNotSelected()
        shot("profile-dark")

        onNode(choices and hasText("Light")).performClick().assertIsSelected()
        shot("profile-light")
        onNode(hasText("Home") and hasClickAction()).performClick()
        waitForText("Operations Workspace")
        shot("home-light")
    }

    @Test
    fun titles_are_headings() = runDesktopComposeUiTest(width = 420, height = 800) {
        start(AppConfig("https://api.test"))
        show()
        waitForText("Email")
        onAllNodes(isHeading()).assertCountEquals(1)
        signIn()
        waitForText("Operations Workspace")

        onNodeWithText("Profile").performClick()
        waitForText("Sample User")
        listOf("Account", "Appearance", "Language").forEach { onNode(isHeading() and hasText(it)).assertExists() }
    }

    @Test
    fun an_unsupported_version_blocks_the_app() = runDesktopComposeUiTest(width = 420, height = 800) {
        start(AppConfig())
        show()
        waitForText("Operations Workspace")

        runOnIdle { updateGate.markRequired() }

        waitForText("Update required")
    }

    @OptIn(InternalComposeUiApi::class)
    @Test
    fun the_status_bar_is_left_free_once_when_a_message_is_shown() = runDesktopComposeUiTest(width = 420, height = 800) {
        start(AppConfig())
        val phoneInsets = object : PlatformWindowInsets {
            override val statusBars = PlatformInsets(top = STATUS_BAR)
            override val systemBars = statusBars
        }
        setContent { CompositionLocalProvider(LocalPlatformWindowInsets provides phoneInsets) { phone.Content { App() } } }
        waitForText("Operations Workspace")
        fun titleTop() = onNodeWithText("Operations Workspace").fetchSemanticsNode().boundsInRoot.top
        val withoutMessage = titleTop()
        assertTrue(withoutMessage > STATUS_BAR, "The title is below the status bar")

        val messages = KoinPlatform.getKoin().get<AppMessages>()
        runOnIdle { messages.post(AppMessage(MessageSeverity.INFO, AppError(ErrorKind.TIMEOUT))) }
        waitForText("Dismiss")
        shot("message-below-status-bar")

        val banner = onNode(isAnnounced).fetchSemanticsNode().boundsInRoot
        assertTrue(banner.top > STATUS_BAR, "The message is below the status bar")
        // Below the message the title keeps the distance it has below the status bar.
        assertTrue(titleTop() - banner.bottom < withoutMessage, "The title starts at ${titleTop()}, the message ends at ${banner.bottom}")
    }

    @Test
    fun the_sample_list_loads_searches_and_filters_on_a_phone() = runDesktopComposeUiTest(width = 420, height = 800) {
        sampleList("records-compact")
    }

    @Test
    fun the_sample_list_loads_searches_and_filters_in_a_wide_window() = runDesktopComposeUiTest(width = 1100, height = 800) {
        sampleList("records-wide")
    }

    private fun DesktopComposeUiTest.sampleList(shotName: String) {
        start(AppConfig())
        show()
        waitForText("Operations Workspace")

        onNodeWithText("Sample records").performClick()
        waitForIdle()
        shot("$shotName-loading")
        waitForText("Sample record 1000")
        shot(shotName)

        onNodeWithText("Search records").performTextInput("record 99")
        onAllNodesWithText("Sample record 1000").assertCountEquals(0)
        waitForText("Sample record 999")

        onNodeWithText("Open only").performClick()
        waitForText("Sample record 998")
        onAllNodesWithText("Sample record 999").assertCountEquals(0)
        shot("$shotName-filtered")

        onNodeWithContentDescription("Clear").performClick()
        waitForText("Sample record 1000")
    }

    private companion object {
        const val STATUS_BAR = 60
    }
}
