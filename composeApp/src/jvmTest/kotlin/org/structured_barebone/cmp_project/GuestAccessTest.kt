package org.structured_barebone.cmp_project

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.russhwolf.settings.MapSettings
import com.russhwolf.settings.Settings
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.context.stopKoin
import org.koin.core.module.dsl.viewModel
import org.koin.core.qualifier.named
import org.koin.dsl.module
import org.koin.mp.KoinPlatform
import org.structured_barebone.data.client.AccountMode
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.CurrentUser
import org.structured_barebone.data.client.GuestAccess
import org.structured_barebone.data.client.HttpClientOptions
import org.structured_barebone.data.client.SessionManager
import org.structured_barebone.data.client.TokenProvider
import org.structured_barebone.data.client.createHttpClient
import org.structured_barebone.data.domain.SecureKeyStore
import org.structured_barebone.data.implementation.BaseRepository
import org.structured_barebone.data.implementation.InMemorySecureKeyStore
import org.structured_barebone.data.model.GuestContent
import org.structured_barebone.data.model.GuestLevel
import org.structured_barebone.feature.FeatureModule
import org.structured_barebone.navigation.AppFeature
import org.structured_barebone.navigation.AppFeatures
import org.structured_barebone.navigation.AppNavigator
import org.structured_barebone.navigation.AppSlot
import org.structured_barebone.navigation.MenuEntry
import org.structured_barebone.navigation.SignInButton
import org.structured_barebone.navigation.SlotContent
import org.structured_barebone.navigation.page
import org.structured_barebone.shared.model.Page
import org.structured_barebone.ui.ListRow
import org.structured_barebone.ui.PagedLazyList
import org.structured_barebone.ui.SafeArea
import org.structured_barebone.ui.ScreenHeader
import org.structured_barebone.ui.resources.Res as UiRes
import org.structured_barebone.ui.resources.action_load_current
import org.structured_barebone.ui.resources.action_refresh
import org.structured_barebone.ui.resources.ic_refresh
import org.structured_barebone.viewmodel.PagedList
import java.io.File
import java.util.Collections
import java.util.Locale
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

@Serializable
data object ItemsPage

@Serializable
data class ItemPage(val id: Int)

@Serializable
data object OrdersPage

@Serializable
data class CatalogItem(val id: Int, val name: String)

@Serializable
data class CatalogPage(val items: List<CatalogItem>, val nextCursor: String? = null)

private const val ITEMS = "catalog.items"

/** What a feature does for guests: it learns the limit from the setting and loads again after the sign-in. */
class ItemsViewModel(client: HttpClient, config: AppConfig, guests: GuestAccess) : ViewModel() {
    private val repository = object : BaseRepository() {
        suspend fun items(cursor: String?) = safeCall {
            client.get(config.url("/catalog/items")) { cursor?.let { parameter("cursor", it) } }.body<CatalogPage>()
                .let { Page(it.items, it.nextCursor) }
        }
    }
    val items = PagedList(Unit, viewModelScope, key = CatalogItem::id) { _, cursor -> repository.items(cursor) }
    val preview = guests.previewFlow(ITEMS).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        guests.signedIn.onEach { items.refresh() }.launchIn(viewModelScope)
    }
}

/**
 * Guest access through the real start-up, app shell and HTTP client against a fake server that behaves as the backend's
 * BE-01 describes. The feature has a list that guests may see in part, and orders that need an account.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class GuestAccessTest {
    private val config = AppConfig("https://api.test", accountMode = AccountMode.OPTIONAL, sessionCheckWaitMillis = 1_000)
    private val phone = RecreatableHost()
    private val originalLocale = Locale.getDefault()
    private val settings = MapSettings()
    private val secureStore = InMemorySecureKeyStore()

    /** The paths, with the user when the request had a token. */
    private val requests: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    @Volatile
    private var guestAccess: String? =
        """{"enabled":true,"content":[{"key":"$ITEMS","level":"preview","fields":"reduced","maxRecords":40,"since":"later"}],"more":1}"""

    @Volatile
    private var guestAccessAnswers = true

    @Volatile
    private var guestAccessDelayMillis = 0L

    /** The server closed the content after the app had read the setting. */
    @Volatile
    private var refusesGuests = false

    /** The answer to the profile request waits for this. */
    @Volatile
    private var profileAnswer = CompletableDeferred(Unit)

    @Volatile
    private var permissions = """["catalog.items.read","orders.read"]"""

    /** 100 items in pages of 30. A guest gets the first 40 with shorter names. */
    private fun items(cursor: Int, full: Boolean): String {
        val end = minOf(cursor + 30, if (full) 100 else 40)
        val items = (cursor + 1..end).joinToString(",") { """{"id":$it,"name":"${if (full) "Full item" else "Item"} $it"}""" }
        return """{"items":[$items]${if (end < if (full) 100 else 40) ""","nextCursor":"$end"""" else ""}}"""
    }

    private val engine = MockEngine { request ->
        val path = request.url.encodedPath.removePrefix("/api/v1")
        val user = request.headers[HttpHeaders.Authorization]?.removePrefix("Bearer ")
        requests += if (user == null) path else "$path by $user"
        val notSignedIn = """{"status":401,"code":"auth.unauthenticated"}"""
        when {
            path == "/guest-access" -> {
                if (!guestAccessAnswers) awaitCancellation()
                delay(guestAccessDelayMillis)
                guestAccess?.let { respond(it, HttpStatusCode.OK, json) } ?: respond(notSignedIn, HttpStatusCode.Unauthorized, json)
            }
            path == "/identity/login" -> {
                val name = if ("second" in request.body.toByteArray().decodeToString()) "b" else "a"
                respond("""{"accessToken":"$name","refreshToken":"$name"}""", HttpStatusCode.OK, json)
            }
            path == "/catalog/items" && !(refusesGuests && user == null) -> respond(items(request.url.parameters["cursor"]?.toInt() ?: 0, full = user != null), HttpStatusCode.OK, json)
            user == null -> respond(notSignedIn, HttpStatusCode.Unauthorized, json)
            path == "/identity/me" -> {
                profileAnswer.await()
                respond("""{"id":"$user","email":"$user@example.test","displayName":"User $user","permissions":$permissions}""", HttpStatusCode.OK, json)
            }
            else -> respond("{}", HttpStatusCode.OK, json)
        }
    }

    /** The navigator of the app shell, which belongs to no page; a deep link uses the same one. */
    private lateinit var shell: AppNavigator

    /** The label of the list is "Refresh", that of the orders "Load current version": tests have no text resources. */
    private val catalog = AppFeature(
        module = FeatureModule("catalog", "1.0.0", koinModules = listOf(module { viewModel { ItemsViewModel(get(), get(), get()) } })),
        pages = listOf(
            page<ItemsPage>(permissions = setOf("catalog.items.read"), guestContent = ITEMS) { _, navigator -> Items(navigator) },
            page<ItemPage>(parent = ItemsPage::class, guestContent = ITEMS) { route, navigator ->
                Column {
                    ScreenHeader("Item details", onBack = navigator::back)
                    Text("Details of ${route.id}")
                    SignInButton(continueAt = OrdersPage)
                }
            },
            page<OrdersPage>(permissions = setOf("orders.read")) { _, _ -> Text("My orders") },
        ),
        menu = listOf(
            MenuEntry(ItemsPage, UiRes.string.action_refresh, UiRes.drawable.ic_refresh, order = 110),
            MenuEntry(OrdersPage, UiRes.string.action_load_current, UiRes.drawable.ic_refresh, order = 120),
        ),
        slots = listOf(
            SlotContent(AppSlot.HOME, guestContent = ITEMS) { navigator ->
                TextButton(onClick = { navigator.open(OrdersPage) }) { Text("Go to orders") }
            },
            SlotContent(AppSlot.HOME) { Text("Only with an account") },
            SlotContent(AppSlot.TOP_BAR, guestContent = ITEMS) { navigator -> SideEffect { shell = navigator } },
        ),
    )

    @Composable
    private fun Items(navigator: AppNavigator) = Column {
        val model: ItemsViewModel = koinViewModel()
        val state by model.items.state.collectAsStateWithLifecycle()
        val preview by model.preview.collectAsStateWithLifecycle()
        LaunchedEffect(model) { model.items.start() }
        ScreenHeader("Catalog")
        SafeArea {
            PagedLazyList(
                state, { it.id }, "Nothing here", model.items::loadMore, model.items::retry,
                scrollState = rememberLazyGridState(),
                onSignIn = { navigator.signIn() }.takeIf { preview?.maxRecords != null },
            ) { item -> ListRow(item.name, onClick = { navigator.open(ItemPage(item.id)) }) }
        }
    }

    private fun start(config: AppConfig = this.config, feature: AppFeature = catalog) = startApp(config, AppFeatures(baseFeature, listOf(feature))) {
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
        Dispatchers.setMain(Dispatchers.Unconfined)
    }

    @AfterTest
    fun tearDown() {
        phone.viewModelStore.clear()
        stopKoin()
        Dispatchers.resetMain()
        Locale.setDefault(originalLocale)
    }

    private inline fun <reified T : Any> koin(): T = KoinPlatform.getKoin().get()

    private fun DesktopComposeUiTest.show() = setContent { phone.Content { App() } }

    private fun DesktopComposeUiTest.shows(text: String) = onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun DesktopComposeUiTest.waitForText(text: String) {
        waitUntil("'$text' is shown", timeoutMillis = 5_000) { shows(text) }
        waitForIdle()
    }

    private fun DesktopComposeUiTest.menuEntry(label: String) = onNode(isSelectable() and hasText(label))

    private fun DesktopComposeUiTest.menuLabels() = listOf("Home", "Refresh", "Load current version", "Profile")
        .filter { onAllNodes(isSelectable() and hasText(it)).fetchSemanticsNodes().isNotEmpty() }

    private fun DesktopComposeUiTest.clickButton(text: String) = onNode(hasText(text) and hasClickAction()).performClick()

    private fun DesktopComposeUiTest.signInAs(name: String) {
        waitForText("Password")
        onNodeWithText("Email").performTextInput("$name@example.test")
        onNodeWithText("Password").performTextInput("secret")
        clickButton("Sign in")
    }

    /** To the place where the server's record limit ends the list. Returns where the last item is. */
    private fun DesktopComposeUiTest.openEndOfItems(): Rect {
        menuEntry("Refresh").performClick()
        waitForText("Item 1")
        waitUntil(timeoutMillis = 10_000) {
            runCatching { onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Sign in to see more.")) }.isSuccess
        }
        return onNodeWithText("Item 40").fetchSemanticsNode().boundsInRoot
    }

    private fun DesktopComposeUiTest.shot(name: String) {
        val file = File("build/ui-shots/$name.png").also { it.parentFile.mkdirs() }
        ImageIO.write(onRoot().captureToImage().toAwtImage(), "png", file)
    }

    @Test
    fun a_guest_sees_the_open_part_and_continues_on_the_same_page_after_signing_in() =
        runDesktopComposeUiTest(width = 420, height = 800) {
            start()
            show()
            waitForHome()
            assertEquals(listOf("Home", "Refresh", "Profile"), menuLabels())
            onAllNodesWithText("Only with an account").assertCountEquals(0)

            val place = openEndOfItems()
            shot("guest-list-end")
            clickButton("Sign in")
            waitForText("Password")
            onAllNodes(isSelectable()).assertCountEquals(0)
            shot("guest-sign-in")

            // Cancelling returns to the same place, and the next form starts empty.
            onNodeWithText("Email").performTextInput("half")
            clickButton("Cancel")
            waitForText("Sign in to see more.")
            assertEquals(place, onNodeWithText("Item 40").fetchSemanticsNode().boundsInRoot)
            clickButton("Sign in")
            waitForText("Password")
            onAllNodesWithText("half").assertCountEquals(0)

            requests.clear()
            signInAs("first")

            waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Full item", substring = true)).fetchSemanticsNodes().isNotEmpty() }
            waitForIdle()
            menuEntry("Refresh").assertIsSelected()
            onAllNodesWithText("Password").assertCountEquals(0)
            waitUntil(timeoutMillis = 10_000) {
                runCatching { onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Full item 100")) }.isSuccess
            }
            onAllNodesWithText("Sign in to see more.").assertCountEquals(0)
            onNodeWithText("End of the list").performScrollTo().assertIsDisplayed()
            shot("guest-signed-in-list")
            assertEquals(listOf("Home", "Refresh", "Load current version", "Profile"), menuLabels())
            assertEquals(emptyList(), requests.filter { it == "/catalog/items" }, "The data of the guest is replaced")
        }

    @Test
    fun a_closed_page_asks_for_the_sign_in_and_opens_after_it() = runDesktopComposeUiTest(width = 420, height = 800) {
        start()
        show()
        waitForText("Go to orders")
        onNodeWithText("Go to orders").performScrollTo().performClick()
        waitForText("This page needs an account.")
        shot("guest-closed-page")
        onAllNodesWithText("My orders").assertCountEquals(0)

        clickButton("Sign in")
        signInAs("first")

        waitForText("My orders")
        menuEntry("Load current version").assertIsSelected()
    }

    @Test
    fun a_page_is_not_refused_while_the_permissions_of_the_new_user_are_on_their_way() = runDesktopComposeUiTest(width = 1100, height = 800) {
        profileAnswer = CompletableDeferred()
        start()
        show()
        waitForText("Go to orders")
        onNodeWithText("Go to orders").performScrollTo().performClick()
        waitForText("This page needs an account.")
        clickButton("Sign in")
        waitForText("Password")
        shot("guest-sign-in-wide")
        signInAs("first")

        waitUntil(timeoutMillis = 5_000) { requests.contains("/identity/me by a") && !shows("Password") }
        onAllNodesWithText("This page is not available for your account.").assertCountEquals(0)
        onAllNodesWithText("My orders").assertCountEquals(0)
        profileAnswer.complete(Unit)
        waitForText("My orders")
    }

    @Test
    fun a_sign_in_can_continue_at_another_page() = runDesktopComposeUiTest(width = 420, height = 800) {
        start()
        show()
        waitForHome()
        menuEntry("Refresh").performClick()
        waitForText("Item 3")
        onNodeWithText("Item 3").performClick()
        waitForText("Details of 3")
        clickButton("Sign in")
        waitForText("Password")
        clickButton("Cancel")
        waitForText("Details of 3")

        clickButton("Sign in")
        // The target of the sign-in is part of the saved state.
        restartProcess()
        signInAs("first")

        waitForText("My orders")
        // The items lie below it.
        menuEntry("Refresh").performClick()
        waitForText("Full item 1")
    }

    @Test
    fun a_restarted_process_returns_to_the_open_sign_in_and_to_the_page_below() = runDesktopComposeUiTest(width = 420, height = 800) {
        start()
        show()
        waitForHome()
        menuEntry("Refresh").performClick()
        waitForText("Item 3")
        onNodeWithText("Item 3").performClick()
        waitForText("Details of 3")
        clickButton("Sign in")
        waitForText("Password")

        restartProcess()
        waitForText("Password")
        clickButton("Cancel")
        waitForText("Details of 3")

        // The same after signing in: the pages belong to the session that the guest opened.
        clickButton("Sign in")
        signInAs("first")
        waitForText("My orders")
        restartProcess()
        waitForText("My orders")
    }

    @Test
    fun a_second_request_to_sign_in_replaces_the_first() = runDesktopComposeUiTest(width = 420, height = 800) {
        start()
        show()
        waitForHome()
        runOnIdle { shell.signIn() }
        waitForText("Password")
        runOnIdle { shell.signIn(continueAt = OrdersPage) }
        waitForIdle()
        signInAs("first")
        waitForText("My orders")

        runOnIdle { shell.back() }
        waitForHome()
        onAllNodesWithText("Password").assertCountEquals(0)
    }

    private fun DesktopComposeUiTest.restartProcess(feature: AppFeature = catalog) {
        runOnIdle {
            stopKoin()
            start(feature = feature)
            phone.restartProcess()
        }
        // Until then the tests would still find the old screen.
        waitForIdle()
    }

    @Test
    fun after_a_sign_out_the_next_guest_and_user_find_nothing_of_the_previous_one() = runDesktopComposeUiTest(width = 420, height = 800) {
        start()
        show()
        waitForHome()
        menuEntry("Refresh").performClick()
        waitForText("Item 3")
        onNodeWithText("Item 3").performClick()
        waitForText("Details of 3")
        clickButton("Sign in")
        signInAs("first")
        waitForText("My orders")
        requests.clear()

        runOnIdle { koin<SessionManager>().signOut() }

        waitForHome()
        onAllNodesWithText("My orders").assertCountEquals(0)
        assertEquals(listOf("Home", "Refresh", "Profile"), menuLabels())
        menuEntry("Refresh").performClick()
        waitForText("Item 1")
        assertEquals(listOf("/identity/logout by a", "/guest-access", "/catalog/items"), requests.toList())

        menuEntry("Profile").performClick()
        waitForText("You are not signed in.")
        clickButton("Sign in")
        signInAs("second")
        waitForText("User b")
        menuEntry("Profile").assertIsSelected()
        onAllNodesWithText("User a").assertCountEquals(0)
    }

    @Test
    fun the_profile_page_offers_a_guest_the_sign_in_language_and_appearance() = runDesktopComposeUiTest(width = 420, height = 800) {
        start()
        show()
        waitForHome()
        menuEntry("Profile").performClick()

        waitForText("You are not signed in.")
        shot("guest-profile")
        onNodeWithText("Appearance").assertExists()
        onNodeWithText("Türkçe").performScrollTo().performClick()
        waitForText("Giriş yapmadınız.")
        onAllNodesWithText("Çıkış yap").assertCountEquals(0)
        onNode(hasText("Giriş yap") and hasClickAction()).performScrollTo().performClick()
        waitForText("Vazgeç")
    }

    @Test
    fun what_the_server_does_not_open_or_the_app_cannot_read_is_closed() {
        val closed = mapOf(
            "off" to """{"enabled":false,"content":[]}""",
            "off with content" to """{"enabled":false,"content":[{"key":"$ITEMS","level":"full"}]}""",
            "not there" to null,
            "no JSON" to "<html></html>",
            "another shape" to """{"enabled":true,"content":"all"}""",
        )
        for ((name, answer) in closed) {
            guestAccess = answer
            expectSignInScreen(name)
        }
        guestAccessAnswers = false
        expectSignInScreen("no answer in time")
    }

    private fun expectSignInScreen(case: String) {
        runDesktopComposeUiTest(width = 420, height = 800) {
            start()
            show()
            waitForText("Email")
            onAllNodes(isSelectable()).assertCountEquals(0)
            // It is the whole app and no overlay: there is nothing to return to.
            onAllNodesWithText("Cancel").assertCountEquals(0)
            assertEquals(1, requests.count { it == "/guest-access" }, case)
        }
        tearDown()
        requests.clear()
        setUp()
    }

    @Test
    fun content_with_an_unknown_level_is_closed_and_the_rest_stays_open() = runDesktopComposeUiTest(width = 420, height = 800) {
        guestAccess = """{"enabled":true,"content":[{"key":"$ITEMS","level":"sometimes"},{"level":"full"}]}"""
        start()
        show()

        waitForHome()
        assertEquals(listOf("Home", "Profile"), menuLabels())
        onAllNodesWithText("Go to orders").assertCountEquals(0)
    }

    @Test
    fun an_app_that_requires_accounts_never_asks_for_the_setting() = runDesktopComposeUiTest(width = 420, height = 800) {
        start(config.copy(accountMode = AccountMode.REQUIRED))
        show()

        waitForText("Email")
        signInAs("first")
        waitForHome()
        onAllNodesWithText("Cancel").assertCountEquals(0)
        assertEquals(0, requests.count { it.startsWith("/guest-access") })
    }

    @Test
    fun the_home_page_is_not_called_empty_while_the_permissions_of_the_new_user_are_on_their_way() = runDesktopComposeUiTest(width = 420, height = 800) {
        profileAnswer = CompletableDeferred()
        val orders = SlotContent(AppSlot.HOME, permissions = setOf("orders.read")) { Text("Orders of today") }
        start(config.copy(accountMode = AccountMode.REQUIRED), catalog.copy(slots = listOf(orders)))
        show()
        signInAs("first")
        waitForHome()
        waitUntil(timeoutMillis = 5_000) { requests.contains("/identity/me by a") }
        waitForIdle()

        onAllNodesWithText("There is nothing here yet.").assertCountEquals(0)
        profileAnswer.complete(Unit)
        waitForText("Orders of today")

        permissions = "[]"
        runBlocking { koin<CurrentUser>().refresh() }
        waitForText("There is nothing here yet.")
        onAllNodesWithText("Orders of today").assertCountEquals(0)
    }

    /** The start page of the feature is closed for a guest and open for the user, but nobody is taken away from a page. */
    @Test
    fun a_start_page_that_needs_an_account_waits_for_the_next_start() = runDesktopComposeUiTest(width = 420, height = 800) {
        start(feature = catalog.copy(startPage = OrdersPage))
        show()
        waitForHome()
        menuEntry("Refresh").performClick()
        waitForText("Item 3")
        onNodeWithText("Item 3").performClick()
        waitForText("Details of 3")
        menuEntry("Profile").performClick()
        clickButton("Sign in")
        signInAs("first")

        waitForText("User a")
        menuEntry("Refresh").performClick()
        waitForText("Details of 3")
        onNodeWithContentDescription("Back").performClick()
        waitForText("Full item 3")
    }

    @Test
    fun signing_in_takes_nothing_away_from_a_user_without_the_permission() = runDesktopComposeUiTest(width = 420, height = 800) {
        permissions = "[]"
        start()
        show()
        waitForHome()
        openEndOfItems()
        clickButton("Sign in")
        signInAs("first")

        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Full item", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        waitForIdle()
        assertEquals(listOf("Home", "Refresh", "Profile"), menuLabels())

        menuEntry("Home").performClick()
        onNodeWithText("Go to orders").performScrollTo().performClick()
        waitForText("This page is not available for your account.")
    }

    @Test
    fun a_rejected_guest_reads_nothing_about_an_expired_session() = runDesktopComposeUiTest(width = 420, height = 800) {
        start()
        show()
        waitForHome()
        refusesGuests = true
        menuEntry("Refresh").performClick()

        waitForText("Please sign in to continue.")
        onAllNodesWithText("Your session has expired. Please sign in again.").assertCountEquals(0)
        onAllNodesWithText("Try again").assertCountEquals(0)
        clickButton("Sign in")
        signInAs("first")
        waitForText("Full item 1")
    }

    @Test
    fun a_stored_session_without_the_permission_sees_what_guests_see() = runDesktopComposeUiTest(width = 420, height = 800) {
        permissions = "[]"
        start()
        runBlocking { koin<TokenProvider>().save("a", "a") }
        show()

        waitForHome()
        waitUntil(timeoutMillis = 5_000) { menuLabels() == listOf("Home", "Refresh", "Profile") }
    }

    /** The start page depends on the guest setting here, and another start page would reset the navigation. */
    @Test
    fun a_stored_session_opens_with_what_guests_see_already_known() = runDesktopComposeUiTest(width = 420, height = 800) {
        permissions = "[]"
        val feature = catalog.copy(startPage = ItemsPage)
        start(feature = feature)
        runBlocking { koin<TokenProvider>().save("a", "a") }
        show()
        waitForText("Full item 3")
        onNodeWithText("Full item 3").performClick()
        waitForText("Details of 3")

        guestAccessDelayMillis = 300
        requests.clear()
        restartProcess(feature)

        waitUntil(timeoutMillis = 5_000) { "Refresh" in menuLabels() }
        waitForIdle()
        onNodeWithText("Details of 3").assertExists()
        menuEntry("Refresh").assertIsSelected()
    }

    @Test
    fun the_local_mode_has_a_guest_who_sees_what_the_features_open() = runDesktopComposeUiTest(width = 420, height = 800) {
        val local = AppConfig(accountMode = AccountMode.OPTIONAL, debugBuild = true)
        val open = module { single(named("items")) { GuestContent(ITEMS, GuestLevel.PREVIEW, maxRecords = 40) } }
        start(local, catalog.copy(module = catalog.module.copy(koinModules = catalog.module.koinModules + open)))
        show()
        waitForHome()
        assertEquals(listOf("Home", "Refresh", "Profile"), menuLabels())
        assertEquals(40, koin<GuestAccess>().preview(ITEMS)?.maxRecords)
        onNodeWithText("Go to orders").assertExists()
        onAllNodesWithText("Only with an account").assertCountEquals(0)

        menuEntry("Profile").performClick()
        clickButton("Sign in")
        waitForText("Sample accounts")
        onNodeWithText("member@example.test").performClick()
        clickButton("Sign in")

        waitForText("Sample Member")
        menuEntry("Profile").assertIsSelected()
        assertEquals(emptyList(), requests.toList())
    }

    @Test
    fun the_local_mode_opens_nothing_by_itself() = runDesktopComposeUiTest(width = 420, height = 800) {
        start(AppConfig(accountMode = AccountMode.OPTIONAL, debugBuild = true))
        show()

        waitForHome()
        assertEquals(listOf("Home", "Profile"), menuLabels())
        onNodeWithText("There is nothing here yet.").assertExists()
    }
}
