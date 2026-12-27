package org.structured_barebone.cmp_project

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import com.russhwolf.settings.MapSettings
import com.russhwolf.settings.Settings
import io.ktor.client.HttpClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.koin.dsl.module
import org.koin.mp.KoinPlatform
import org.structured_barebone.data.client.AccountMode
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.HttpClientOptions
import org.structured_barebone.data.client.SessionManager
import org.structured_barebone.data.client.TokenProvider
import org.structured_barebone.data.client.createHttpClient
import org.structured_barebone.data.domain.LanguageRepository
import org.structured_barebone.data.domain.SecureKeyStore
import org.structured_barebone.data.implementation.InMemorySecureKeyStore
import org.structured_barebone.feature.FeatureModule
import org.structured_barebone.navigation.AppFeature
import org.structured_barebone.navigation.AppFeatures
import org.structured_barebone.packages.account.AccountOptions
import org.structured_barebone.packages.account.accountFeature
import org.structured_barebone.shared.model.AppLanguage
import java.io.File
import java.util.Locale
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The optional account package, installed the way a product does it and driven through the real start-up and app shell
 * against [FakeIdentityServer]. Screenshots of its pages are written to `build/ui-shots`.
 */
@OptIn(ExperimentalTestApi::class)
class AccountPackageTest {
    private val originalLocale = Locale.getDefault()
    private val main = TestMain()
    private val phone = RecreatableHost()
    private val server = FakeIdentityServer()
    private val secureStore = InMemorySecureKeyStore()
    private var cleanUps = 0
    private var fontScale by mutableFloatStateOf(1f)

    /** Another feature that keeps something for the user on the device. */
    private val notes = AppFeature(FeatureModule("notes", "1.0.0", onSessionEnded = { cleanUps++ }))

    private val backend = AppConfig("https://api.test")

    @BeforeTest
    fun setUp() {
        Locale.setDefault(Locale.ENGLISH)
        main.install()
    }

    @AfterTest
    fun tearDown() {
        main.uninstall(phone.viewModelStores)
        Locale.setDefault(originalLocale)
    }

    private fun DesktopComposeUiTest.open(
        config: AppConfig = backend,
        account: AppFeature? = accountFeature(),
        besideTheApp: @Composable () -> Unit = {},
    ) {
        startApp(config, AppFeatures(baseFeature, listOfNotNull(notes, account))) {
            modules(
                module {
                    single<Settings> { MapSettings() }
                    single<SecureKeyStore> { secureStore }
                    single<HttpClient> {
                        createHttpClient(server.engine, HttpClientOptions(get(), config.apiBaseUrl, get(), maxRetries = 0))
                    }
                },
            )
        }
        setContent {
            phone.Content {
                besideTheApp()
                CompositionLocalProvider(LocalDensity provides Density(density = 1f, fontScale = fontScale)) { App() }
            }
        }
    }

    private fun DesktopComposeUiTest.waitForText(text: String) =
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    private fun DesktopComposeUiTest.assertAbsent(text: String) =
        onAllNodesWithText(text, substring = true).assertCountEquals(0)

    private fun DesktopComposeUiTest.field(label: String) = onNode(hasSetTextAction() and hasText(label))

    private fun DesktopComposeUiTest.press(label: String) {
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText(label) and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
        onNode(hasText(label) and hasClickAction()).performClick()
        waitForIdle()
    }

    private fun DesktopComposeUiTest.back() {
        onNodeWithContentDescription("Back").performClick()
        waitForIdle()
    }

    /** The window as the user sees it; a dialog is a root of its own on top. */
    private fun DesktopComposeUiTest.shot(name: String) {
        waitForIdle()
        val file = File("build/ui-shots/$name.png").also { it.parentFile.mkdirs() }
        ImageIO.write(onAllNodes(isRoot()).onLast().captureToImage().toAwtImage(), "png", file)
    }

    private fun DesktopComposeUiTest.signIn(email: String = OLD_USER, password: String = OLD_PASSWORD) {
        waitForText("Sign in to continue.")
        field("Email").performTextReplacement(email)
        field("Password").performTextReplacement(password)
        press("Sign in")
    }

    private fun DesktopComposeUiTest.openFromProfile(row: String) {
        waitForHome()
        press("Profile")
        waitForText("Account security")
        onNode(hasText(row) and hasClickAction()).performScrollTo().performClick()
        waitForIdle()
    }

    private val hasError = SemanticsMatcher.keyIsDefined(SemanticsProperties.Error)

    private fun tokens() = runBlocking { KoinPlatform.getKoin().get<TokenProvider>().tokens() }

    // region Around the sign-in screen
    private fun DesktopComposeUiTest.register(email: String, password: String = NEW_PASSWORD) {
        press("Create an account")
        waitForText("We send a message to your email address.")
        field("Email").performTextReplacement(email)
        field("Password").performTextInput(password)
        press("Create account")
    }

    @Test
    fun a_new_user_registers_confirms_the_address_and_signs_in() = runDesktopComposeUiTest(width = 420, height = 800) {
        open()
        waitForText("Sign in to continue.")
        shot("account-login-compact")
        press("Create an account")
        shot("account-register-compact")
        back()

        register(NEW_USER)
        waitForText("Look for our message at $NEW_USER.")
        shot("account-confirm-compact")
        field("Text of the message").performTextInput(server.lastMail)
        press("Confirm address")

        waitForText("Your email address is confirmed. You can sign in now.")
        waitForText("Sign in to continue.")
        shot("account-confirmed-compact")
        signIn(NEW_USER, NEW_PASSWORD)
        waitForHome()
        assertAbsent("You can sign in now.")
    }

    @Test
    fun registering_a_known_address_looks_the_same() = runDesktopComposeUiTest(width = 420, height = 800) {
        fun shownAfterRegistering(email: String): String {
            waitForText("Sign in to continue.")
            register(email)
            waitForText("Look for our message at $email.")
            val texts = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes()
                .flatMap { it.config[SemanticsProperties.Text] }.joinToString("\n").replace(email, "ADDRESS")
            back()
            return texts
        }
        open()

        assertEquals(shownAfterRegistering(NEW_USER), shownAfterRegistering(OLD_USER))
        assertEquals(OLD_PASSWORD, server.users.getValue(OLD_USER).password)
    }

    @Test
    fun a_temporary_address_is_refused_at_its_field() = runDesktopComposeUiTest(width = 420, height = 800) {
        open()
        waitForText("Sign in to continue.")

        register("someone@$DISPOSABLE_DOMAIN")

        waitForText("This address belongs to a service for temporary addresses. Use a permanent one.")
        field("Email").assert(hasError)
        field("Password").assert(!hasError)
        shot("account-register-refused")
    }

    @Test
    fun an_unconfirmed_user_is_led_to_the_confirmation() = runDesktopComposeUiTest(width = 420, height = 800) {
        server.users[NEW_USER] = FakeIdentityServer.User(NEW_PASSWORD, confirmed = false)
        open()
        signIn(NEW_USER, NEW_PASSWORD)
        waitForText("Look for our message at $NEW_USER.")

        press("Send a new message")
        waitForText("If this address still has to be confirmed, a new message is on its way.")
        field("Text of the message").performTextInput("something else")
        press("Confirm address")
        waitForText("The user ID and the token are not in this text.")
        shot("account-confirm-unreadable")
        field("Text of the message").performTextReplacement("userId: ${server.newId()} token: ${server.newToken()}")
        press("Confirm address")
        waitForText("This message no longer works")

        back()
        waitForText("Sign in to continue.")
        field("Email").assertTextContains(NEW_USER)
        assertEquals("", field("Password").fetchSemanticsNode().config[SemanticsProperties.InputText].text)

        signIn(NEW_USER, NEW_PASSWORD)
        waitForText("Look for our message at $NEW_USER.")
        field("Text of the message").performTextInput(server.lastMail)
        press("Confirm address")
        waitForText("Your email address is confirmed.")
        signIn(NEW_USER, NEW_PASSWORD)
        waitForHome()
    }

    @Test
    fun a_forgotten_password_is_replaced() = runDesktopComposeUiTest(width = 420, height = 800) {
        open()
        waitForText("Sign in to continue.")
        field("Email").performTextInput(OLD_USER)
        press("Forgot your password?")
        waitForText("Reset your password")
        field("Email").assertTextContains(OLD_USER)
        shot("account-forgot-compact")
        press("Send message")

        waitForText("Choose a new password")
        field("Text of the message").performTextInput(server.lastMail)
        field("New password").performTextInput("too short")
        press("Save password")
        field("New password").assert(hasError)
        shot("account-reset-short-password")
        field("New password").performTextReplacement(NEW_PASSWORD)
        press("Save password")

        waitForText("Your password has been changed. Sign in with the new one.")
        signIn(password = NEW_PASSWORD)
        waitForHome()
    }

    @Test
    fun a_page_and_what_was_typed_survive_a_new_activity_and_a_new_language() = runDesktopComposeUiTest(width = 420, height = 800) {
        open()
        waitForText("Sign in to continue.")
        press("Create an account")
        field("Email").performTextInput(NEW_USER)
        field("Password").performTextInput(NEW_PASSWORD)

        runOnIdle { phone.recreate() }
        waitForText("We send a message to your email address.")
        runOnIdle { KoinPlatform.getKoin().get<LanguageRepository>().select(AppLanguage.TURKISH) }
        waitForText("E-posta adresinize bir ileti göndeririz.")
        field("E-posta").assertTextContains(NEW_USER)
        press("Hesabı oluştur")

        waitForText("E-posta adresinizi onaylayın")
        assertEquals(NEW_PASSWORD, server.users.getValue(NEW_USER).password)
        shot("account-confirm-turkish")
    }

    /** What the back gesture of a phone and Escape on the desktop cause; `EscapeKeyTest` shows the latter. */
    @Test
    fun the_system_back_returns_to_the_sign_in_form() = runDesktopComposeUiTest(width = 420, height = 800) {
        val back = DirectNavigationEventInput()
        open {
            val dispatcher = LocalNavigationEventDispatcherOwner.current!!.navigationEventDispatcher
            DisposableEffect(dispatcher) {
                dispatcher.addInput(back)
                onDispose { dispatcher.removeInput(back) }
            }
        }
        waitForText("Sign in to continue.")
        press("Forgot your password?")
        press("I already have the message")
        waitForText("Choose a new password")

        runOnIdle { back.backCompleted() }

        waitForText("Sign in to continue.")
    }

    @Test
    fun a_password_and_a_pasted_message_are_not_in_the_saved_state() = runDesktopComposeUiTest(width = 420, height = 800) {
        open()
        waitForText("Sign in to continue.")
        press("Forgot your password?")
        press("I already have the message")
        field("Text of the message").performTextInput("pasted text")
        field("New password").performTextInput(NEW_PASSWORD)

        runOnIdle { phone.restartProcess() }

        waitForText("Choose a new password")
        assertAbsent("pasted text")
        assertEquals("", field("New password").fetchSemanticsNode().config[SemanticsProperties.InputText].text)
    }

    /** The link as the backend's gap BE-04 describes it, with the values of the last message. */
    private fun mailedLink(path: String): String {
        val (user, token) = Regex("""userId: (\S+)\s+token:\s+(\S+)""").find(server.lastMail)!!.destructured
        return "https://app.test$path#userId=$user&token=$token"
    }

    private val withLinks = backend.copy(linkHost = "app.test")

    @Test
    fun a_link_fills_in_the_confirmation_and_the_user_presses_the_button() = runDesktopComposeUiTest(width = 420, height = 800) {
        open(withLinks)
        waitForText("Sign in to continue.")
        register(NEW_USER)
        waitForText("Look for our message at $NEW_USER.")
        val link = mailedLink("/confirm-email")

        // The page that asks for the message is open: it stays and takes the link.
        runOnIdle { openLink(link) }
        waitForText(link)
        waitForText("Look for our message at $NEW_USER.")

        // Any other time a page of its own opens, also when the link has started the app.
        back()
        runOnIdle { openLink(link) }
        waitForText("The content of our message belongs in this field.")
        waitForText(link)
        assertAbsent("Send a new message")
        shot("account-confirm-link")
        assertFalse("POST /confirm-email" in server.calls, "Opening a link must not send anything")

        press("Confirm address")
        waitForText("Your email address is confirmed. You can sign in now.")
        assertTrue(server.users.getValue(NEW_USER).confirmed)
    }

    @Test
    fun a_link_opens_the_password_reset_and_is_not_in_the_saved_state() = runDesktopComposeUiTest(width = 420, height = 800) {
        open(withLinks)
        waitForText("Sign in to continue.")
        press("Forgot your password?")
        field("Email").performTextReplacement(OLD_USER)
        press("Send message")
        waitForText("Choose a new password")
        val link = mailedLink("/reset-password")
        back()
        runOnIdle { openLink(link) }
        waitForText(link)

        runOnIdle { phone.recreate() }
        waitForText(link)
        runOnIdle { phone.restartProcess() }
        waitForText("Choose a new password")
        assertAbsent("token=")

        runOnIdle { openLink(link) }
        waitForText(link)
        field("New password").performTextInput(NEW_PASSWORD)
        press("Save password")
        waitForText("Your password has been changed. Sign in with the new one.")
        assertEquals(NEW_PASSWORD, server.users.getValue(OLD_USER).password)
    }

    @Test
    fun a_link_of_the_sign_in_opens_over_the_page_of_a_guest() = runDesktopComposeUiTest(width = 420, height = 800) {
        open(withLinks.copy(accountMode = AccountMode.OPTIONAL))
        waitForHome()

        runOnIdle { openLink("https://app.test/reset-password#userId=${server.newId()}&token=${server.newToken()}") }

        waitForText("Choose a new password")
        waitForText("#userId=")
        press("Cancel")
        waitForHome()
    }

    @Test
    fun a_link_of_the_sign_in_does_not_end_a_session() = runDesktopComposeUiTest(width = 420, height = 800) {
        open(withLinks)
        signIn()
        waitForHome()

        runOnIdle { openLink("https://app.test/reset-password#userId=${server.newId()}&token=${server.newToken()}") }

        waitForText("This link works only while you are signed out.")
        waitForHome()
        assertTrue(tokens() != null)
        // It is not kept for whoever comes next.
        runOnIdle { KoinPlatform.getKoin().get<SessionManager>().signOut() }
        waitForText("Sign in to continue.")
        assertAbsent("Choose a new password")
    }
    // endregion

    // region Behind the profile page
    @Test
    fun a_wrong_current_password_is_marked_and_the_session_stays() = runDesktopComposeUiTest(width = 420, height = 800) {
        open()
        signIn()
        openFromProfile("Change password")
        shot("account-change-password-compact")
        field("Current password").performTextInput("wrong")
        field("New password").performTextInput(NEW_PASSWORD)
        press("Save password")

        waitForText("The password is not correct.")
        field("Current password").assert(hasError)
        field("New password").assert(!hasError)
        shot("account-change-password-wrong")
        back()
        waitForText("Account security")
        assertTrue(tokens() != null)
        assertFalse("POST /refresh" in server.calls)
    }

    @Test
    fun a_changed_password_signs_out_with_a_reason() = runDesktopComposeUiTest(width = 420, height = 800) {
        open()
        signIn()
        openFromProfile("Change password")
        field("Current password").performTextInput(OLD_PASSWORD)
        field("New password").performTextInput(NEW_PASSWORD)
        press("Save password")

        waitForText("Your password has been changed. Sign in with the new one.")
        waitForText("Sign in to continue.")
        assertAbsent("Your session has expired.")
        assertNull(tokens())
        assertEquals(1, cleanUps)
        signIn(password = NEW_PASSWORD)
        waitForHome()
        assertAbsent("Your password has been changed.")
    }

    @Test
    fun a_session_can_be_ended() = runDesktopComposeUiTest(width = 420, height = 800) {
        server.sessions += server.newId()
        open()
        signIn()
        openFromProfile("Active sessions")
        waitForText("Last active:")
        onAllNodesWithText("End").assertCountEquals(2)
        shot("account-sessions-compact")

        onAllNodesWithText("End").onFirst().performClick()
        waitForText("End this session?")
        shot("account-session-end-compact")
        onNode(hasText("End") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()

        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("End").fetchSemanticsNodes().size == 1 }
        assertEquals(1, server.sessions.size)
        assertTrue(tokens() != null)
    }

    /** The time tells the sessions apart. */
    @Test
    fun the_last_activity_of_a_session_is_complete_with_the_largest_font() = runDesktopComposeUiTest(width = 360, height = 640) {
        openSessionsWithLargestFont()
        listOf(AppLanguage.TURKISH to "Son etkinlik:", AppLanguage.ENGLISH to "Last active:").forEach { (language, title) ->
            select(language)
            waitForText(title)
            val row = onNodeWithText(title, substring = true, useUnmergedTree = true).performScrollTo()
            shot("account-sessions-large-font-${language.tag}")
            val layout = mutableListOf<TextLayoutResult>()
            row.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(layout)
            assertFalse(layout.single().multiParagraph.didExceedMaxLines, "The time is cut off in $language")
        }
    }

    /** The end of the warning says that this device may be signed out. */
    @Test
    fun the_warning_before_a_session_ends_can_be_read_with_the_largest_font() = runDesktopComposeUiTest(width = 360, height = 640) {
        openSessionsWithLargestFont()
        listOf(AppLanguage.TURKISH to "Sonlandır", AppLanguage.ENGLISH to "End").forEach { (language, end) ->
            select(language)
            onNode(hasText(end) and hasClickAction()).performScrollTo().performClick()
            shot("account-session-end-large-font-${language.tag}")
            val message = onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and hasAnyAncestor(isDialog()))
            message.performTouchInput { swipeUp() }
            shot("account-session-end-large-font-${language.tag}-scrolled")
            val position = message.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
            assertEquals(position.maxValue(), position.value(), "The message does not scroll to its end in $language")
            press(if (language == AppLanguage.TURKISH) "Vazgeç" else "Cancel")
        }
    }

    private fun DesktopComposeUiTest.openSessionsWithLargestFont() {
        open()
        signIn()
        openFromProfile("Active sessions")
        waitForText("Last active:")
        runOnIdle { fontScale = 2f }
    }

    private fun DesktopComposeUiTest.select(language: AppLanguage) =
        runOnIdle { KoinPlatform.getKoin().get<LanguageRepository>().select(language) }

    @Test
    fun the_session_of_this_device_is_marked_once_the_server_names_it() = runDesktopComposeUiTest(width = 420, height = 800) {
        server.sessions += server.newId()
        server.tellsCurrentSession = true
        open()
        signIn()
        openFromProfile("Active sessions")

        waitForText("This device")
        onAllNodesWithText("End").assertCountEquals(1)
        shot("account-sessions-current")
    }

    @Test
    fun a_list_that_cannot_be_loaded_offers_another_attempt() = runDesktopComposeUiTest(width = 420, height = 800) {
        open()
        signIn()
        server.broken = true
        openFromProfile("Active sessions")
        waitForText("The server is having trouble.")

        server.broken = false
        press("Try again")

        waitForText("Last active:")
    }

    @Test
    fun a_deleted_account_leaves_nothing_on_the_device() = runDesktopComposeUiTest(width = 420, height = 800) {
        open(account = accountFeature(AccountOptions(deletion = true)))
        signIn()
        openFromProfile("Delete account")
        shot("account-delete-compact")
        press("Delete account")
        waitForText("This field is required.")
        field("Current password").performTextInput("wrong")
        confirmDeletion()
        waitForText("The password is not correct.")
        assertTrue(OLD_USER in server.users)
        field("Current password").performTextReplacement(OLD_PASSWORD)
        press("Delete account")
        waitForText("Delete your account?")
        shot("account-delete-confirm")
        onNode(hasText("Delete account") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()

        waitForText("Your account has been deleted.")
        waitForText("Sign in to continue.")
        assertAbsent("Your session has expired.")
        assertFalse(OLD_USER in server.users)
        assertNull(tokens())
        assertNull(runBlocking { secureStore.load("session") })
        assertEquals(1, cleanUps)
    }

    /** The server deletes the account whether or not somebody still waits for its answer. */
    @Test
    fun leaving_the_page_does_not_keep_a_deleted_account_on_the_device() = runDesktopComposeUiTest(width = 420, height = 800) {
        val answer = CompletableDeferred<Unit>().also { server.held["/delete-account"] = it }
        open(account = accountFeature(AccountOptions(deletion = true)))
        signIn()
        openFromProfile("Delete account")
        field("Current password").performTextInput(OLD_PASSWORD)
        confirmDeletion()
        waitUntil(timeoutMillis = 5_000) { OLD_USER !in server.users }
        back()
        waitForText("Account security")

        answer.complete(Unit)

        waitForText("Your account has been deleted.")
        waitForText("Sign in to continue.")
        assertNull(tokens())
        assertEquals(1, cleanUps)
    }

    @Test
    fun a_late_answer_does_not_sign_out_the_next_user() = runDesktopComposeUiTest(width = 420, height = 800) {
        server.users[NEW_USER] = FakeIdentityServer.User(NEW_PASSWORD, confirmed = true)
        val answer = CompletableDeferred<Unit>().also { server.held["/change-password"] = it }
        open()
        signIn()
        openFromProfile("Change password")
        field("Current password").performTextInput(OLD_PASSWORD)
        field("New password").performTextInput(NEW_PASSWORD)
        press("Save password")
        waitUntil(timeoutMillis = 5_000) { server.users.getValue(OLD_USER).password == NEW_PASSWORD }
        back()
        waitForText("Account security")
        onNode(hasText("Sign out") and hasClickAction()).performScrollTo().performClick()
        waitForText("Sign out?")
        onNode(hasText("Sign out") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        signIn(NEW_USER, NEW_PASSWORD)
        waitForHome()
        val answered = server.engine.responseHistory.size

        answer.complete(Unit)

        waitUntil(timeoutMillis = 5_000) { server.engine.responseHistory.size > answered }
        Thread.sleep(300)
        waitForIdle()
        assertTrue(tokens() != null)
        assertAbsent("Your password has been changed.")
    }

    private fun DesktopComposeUiTest.confirmDeletion() {
        press("Delete account")
        waitForText("Delete your account?")
        onNode(hasText("Delete account") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        waitForIdle()
    }
    // endregion

    // region What is switched off
    private val signedOutTraces = listOf("Create an account", "Forgot your password?")

    @Test
    fun without_the_package_nothing_of_it_is_visible() = runDesktopComposeUiTest(width = 420, height = 800) {
        open(account = null)
        waitForText("Sign in to continue.")
        signedOutTraces.forEach { assertAbsent(it) }
        signIn()
        waitForHome()
        press("Profile")
        waitForText("Appearance")
        assertAbsent("Account security")
    }

    @Test
    fun registration_can_be_switched_off_alone() = runDesktopComposeUiTest(width = 420, height = 800) {
        open(account = accountFeature(AccountOptions(registration = false)))
        waitForText("Forgot your password?")
        assertAbsent("Create an account")
        signIn()
        openFromProfile("Active sessions")
        waitForText("Last active:")
        back()
        assertAbsent("Delete account")
    }

    @Test
    fun sample_accounts_and_guests_see_nothing_of_it() {
        runDesktopComposeUiTest(width = 420, height = 800) {
            open(AppConfig(accountMode = AccountMode.REQUIRED, debugBuild = true))
            waitForText("Sample accounts")
            signedOutTraces.forEach { assertAbsent(it) }
            press("member@example.test")
            press("Sign in")
            waitForHome()
            press("Profile")
            waitForText("Sample Member")
            assertAbsent("Account security")
        }
        tearDown()
        setUp()
        runDesktopComposeUiTest(width = 420, height = 800) {
            open(backend.copy(accountMode = AccountMode.OPTIONAL))
            waitForHome()
            press("Profile")
            waitForText("Appearance")
            assertAbsent("Account security")
        }
    }
    // endregion

    @Test
    fun every_page_fits_a_wide_window() = runDesktopComposeUiTest(width = 1100, height = 800) {
        open(account = accountFeature(AccountOptions(deletion = true)))
        waitForText("Sign in to continue.")
        shot("account-login-wide")
        press("Create an account")
        shot("account-register-wide")
        back()
        register(NEW_USER)
        waitForText("Look for our message")
        shot("account-confirm-wide")
        back()
        press("Forgot your password?")
        shot("account-forgot-wide")
        press("I already have the message")
        shot("account-reset-wide")
        back()

        signIn()
        for ((row, name) in listOf("Change password" to "change-password", "Active sessions" to "sessions", "Delete account" to "delete")) {
            openFromProfile(row)
            waitForIdle()
            if (name == "sessions") waitForText("Last active:")
            shot("account-$name-wide")
            back()
            onNode(hasText(row) and hasClickAction()).performScrollTo()
            shot("account-profile-wide")
            press("Home")
        }
    }

    private companion object {
        const val OLD_USER = FakeIdentityServer.OLD_USER
        const val OLD_PASSWORD = FakeIdentityServer.OLD_PASSWORD
        const val DISPOSABLE_DOMAIN = FakeIdentityServer.DISPOSABLE_DOMAIN
        const val NEW_USER = "new@example.test"
        const val NEW_PASSWORD = "a new long password"
    }
}
