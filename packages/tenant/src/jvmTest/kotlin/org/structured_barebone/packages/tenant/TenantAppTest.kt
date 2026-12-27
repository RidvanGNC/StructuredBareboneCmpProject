package org.structured_barebone.packages.tenant

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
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
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.russhwolf.settings.MapSettings
import com.russhwolf.settings.Settings
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.koin.mp.KoinPlatform
import org.structured_barebone.cmp_project.App
import org.structured_barebone.cmp_project.TestMain
import org.structured_barebone.cmp_project.baseFeature
import org.structured_barebone.cmp_project.startApp
import org.structured_barebone.data.client.AccountMode
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.GuestAccess
import org.structured_barebone.data.client.TokenProvider
import org.structured_barebone.data.domain.LanguageRepository
import org.structured_barebone.data.domain.SecureKeyStore
import org.structured_barebone.data.implementation.InMemorySecureKeyStore
import org.structured_barebone.data.model.ServerException
import org.structured_barebone.feature.FeatureModule
import org.structured_barebone.navigation.AppFeature
import org.structured_barebone.navigation.AppFeatures
import org.structured_barebone.navigation.MenuEntry
import org.structured_barebone.navigation.SignInButton
import org.structured_barebone.navigation.page
import org.structured_barebone.packages.tenant.FakeTenantBackend.Companion.ACME
import org.structured_barebone.packages.tenant.FakeTenantBackend.Companion.GLOBEX
import org.structured_barebone.packages.tenant.FakeTenantBackend.Companion.INITECH
import org.structured_barebone.shared.model.AppLanguage
import org.structured_barebone.ui.ScreenHeader
import org.structured_barebone.ui.resources.Res as UiRes
import org.structured_barebone.ui.resources.action_load_current
import org.structured_barebone.ui.resources.ic_refresh
import java.io.File
import java.util.Collections
import java.util.Locale
import java.util.concurrent.CountDownLatch
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@Serializable
data object CatalogPage

@Serializable
data class LampPage(val name: String)

@Serializable
data object ReportsPage

/** Loads the catalog when it is created and again when a guest signs in, and asks for more once an answer is there. */
class CatalogViewModel(private val client: HttpClient, private val config: AppConfig, guests: GuestAccess) : ViewModel() {
    val text = MutableStateFlow("Loading")

    init {
        if (config.hasBackend) load("/catalog/items")
        guests.signedIn.onEach { load("/catalog/items") }.launchIn(viewModelScope)
    }

    fun load(path: String) {
        viewModelScope.launch {
            try {
                text.value = client.get(config.url(path)).bodyAsText()
                client.get(config.url("/catalog/more"))
            } catch (e: ServerException) {
                text.value = "Refused with ${e.status}"
            }
        }
    }
}

/**
 * The installed package in the real app shell with the real Koin modules and HTTP client, against a server that refuses
 * requests as the backend does.
 */
@OptIn(ExperimentalTestApi::class)
class TenantAppTest {
    private val backend = FakeTenantBackend()
    private val originalLocale = Locale.getDefault()

    /** What survives a restart of the app. */
    private val settings = MapSettings()
    private val keys = InMemorySecureKeyStore()

    private val catalog = AppFeature(
        module = FeatureModule("catalog", "1.0.0"),
        pages = listOf(
            page<CatalogPage>(guestContent = "catalog.items") { _, navigator ->
                val koin = KoinPlatform.getKoin()
                val viewModel = viewModel { CatalogViewModel(koin.get(), koin.get(), koin.get()) }
                val text by viewModel.text.collectAsStateWithLifecycle()
                val name = Regex("Lamp of \\w+").find(text)?.value
                Column {
                    ScreenHeader("Catalog")
                    TextButton(onClick = { name?.let { navigator.open(LampPage(it)) } }) { Text(name ?: text) }
                    TextButton(onClick = { viewModel.load("/catalog/items") }) { Text("Reload") }
                    TextButton(onClick = { viewModel.load("/catalog/export") }) { Text("Export") }
                    SignInButton(continueAt = LampPage("the user"))
                }
            },
            page<LampPage>(guestContent = "catalog.items") { route, navigator ->
                var note by rememberSaveable { mutableStateOf("") }
                Column {
                    ScreenHeader("Lamp", onBack = navigator::back)
                    Text("Details of ${route.name}")
                    OutlinedTextField(note, { note = it }, label = { Text("Note") })
                    SignInButton()
                }
            },
        ),
        startPage = CatalogPage,
    )

    /** An entitlement of the tenant decides about it; the label of the entry is borrowed. */
    private val reports = AppFeature(
        module = FeatureModule("reports", "1.0.0", featureIds = listOf("read")),
        pages = listOf(page<ReportsPage>(featureId = "read") { _, _ -> Text("Reports") }),
        menu = listOf(MenuEntry(ReportsPage, UiRes.string.action_load_current, UiRes.drawable.ic_refresh, featureId = "read")),
    )

    private class Host(savedState: Map<String, List<Any?>>, override val viewModelStore: ViewModelStore) : ViewModelStoreOwner {
        val savedState = SaveableStateRegistry(savedState) { true }
    }

    private fun start(config: AppConfig = AppConfig(backend.address)) = startApp(config, AppFeatures(baseFeature, listOf(tenantFeature, catalog, reports))) {
        modules(
            module {
                single<Settings> { settings }
                single<SecureKeyStore> { keys }
            },
        )
    }

    private fun stop() {
        KoinPlatform.getKoin().get<HttpClient>().close()
        stopKoin()
    }

    private val main = TestMain()
    private val viewModelStores = mutableListOf<ViewModelStore>()

    @BeforeTest
    fun setUp() {
        Locale.setDefault(Locale.ENGLISH)
        main.install()
        backend.reports[ACME] = listOf("read")
        start()
    }

    @AfterTest
    fun tearDown() {
        KoinPlatform.getKoin().get<HttpClient>().close()
        backend.close()
        main.uninstall(viewModelStores)
        Locale.setDefault(originalLocale)
    }

    private fun DesktopComposeUiTest.show(
        savedState: Map<String, List<Any?>> = emptyMap(),
        viewModels: ViewModelStore = ViewModelStore(),
    ): SaveableStateRegistry {
        viewModelStores += viewModels
        val host = Host(savedState, viewModels)
        setContent {
            CompositionLocalProvider(LocalViewModelStoreOwner provides host, LocalSaveableStateRegistry provides host.savedState) { App() }
        }
        return host.savedState
    }

    private fun DesktopComposeUiTest.waitForText(text: String) =
        waitUntil("'$text' is shown", timeoutMillis = 10_000) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun DesktopComposeUiTest.signIn(user: String) {
        waitForText("Email")
        onNodeWithText("Email").performTextInput("$user@example.test")
        onNodeWithText("Password").performTextInput("secret")
        onNode(hasText("Sign in") and hasClickAction()).performClick()
    }

    /** The user is signed in already, as after a restart. */
    private fun signedIn(user: String) = runBlocking { KoinPlatform.getKoin().get<TokenProvider>().save(user, "refresh-$user") }

    /** The app starts without anybody signed in and with guest access. */
    private fun startAsGuest() {
        stop()
        start(AppConfig(backend.address, accountMode = AccountMode.OPTIONAL))
    }

    private fun DesktopComposeUiTest.openSignIn() = onNode(hasText("Sign in") and hasClickAction()).performClick()

    private fun DesktopComposeUiTest.signOut() {
        onNode(hasText("Profile") and hasClickAction()).performClick()
        onNodeWithText("Sign out").performScrollTo().performClick()
        waitForText("Sign out?")
        onAllNodesWithText("Sign out").onLast().performClick()
        waitForText("Email")
    }

    private fun DesktopComposeUiTest.switch(from: String, to: String) {
        onNodeWithContentDescription("Organization: $from").performClick()
        waitForText(to)
        onNodeWithText(to).performClick()
    }

    private fun DesktopComposeUiTest.assertGone(text: String) = onAllNodesWithText(text).assertCountEquals(0)

    private fun DesktopComposeUiTest.shot(name: String) {
        waitForIdle()
        val file = File("build/ui-shots/$name.png").also { it.parentFile.mkdirs() }
        ImageIO.write(onAllNodes(isRoot()).onLast().captureToImage().toAwtImage(), "png", file)
    }

    /** The page asks for more after its text; when a membership ends before that, the late request is refused in place of the next one. */
    private fun DesktopComposeUiTest.waitForTheLastRequest(tenant: String) =
        waitUntil(timeoutMillis = 10_000) { backend.requests("/catalog/more").any { it.tenant == tenant } }

    private fun catalogTenants() = backend.requests("/catalog/items").map { it.tenant }

    @Test
    fun the_only_organization_is_opened_without_a_question() = runDesktopComposeUiTest(width = 420, height = 800) {
        backend.memberships["ada"] = listOf(ACME)
        show()
        signIn("ada")

        waitForText("Lamp of Acme")
        onNodeWithText("Load current version").assertExists("the entitled feature")
        onAllNodesWithContentDescription("Organization: Acme").assertCountEquals(0)
        assertEquals(listOf<String?>(ACME), catalogTenants())
        assertTrue(backend.requests("/client/tenant-context").isEmpty())

        // The requests of the base name the tenant too, once it is open.
        onNode(hasText("Profile") and hasClickAction()).performClick()
        waitForText("ada@example.test")
        onNodeWithContentDescription("Refresh").performClick()
        waitUntil(timeoutMillis = 10_000) { backend.requests("/identity/me").size == 2 }
        assertEquals(listOf(null, ACME), backend.requests("/identity/me").map { it.tenant })
        assertNull(backend.requests("/client/tenant-bootstrap").single().tenant)
    }

    @Test
    fun one_of_several_organizations_is_chosen_first_and_can_be_changed() = runDesktopComposeUiTest(width = 420, height = 800) {
        backend.memberships["ada"] = listOf(ACME, GLOBEX, INITECH)
        show()
        signIn("ada")
        waitForText("Choose an organization")
        shot("tenant-chooser")
        assertEquals(emptyList(), catalogTenants(), "nothing is requested before the choice")

        onNodeWithText("Acme").performClick()
        waitForText("Lamp of Acme")
        onNodeWithText("Load current version").assertExists("the entitled feature")
        onNodeWithText("Lamp of Acme").performClick()
        waitForText("Details of Lamp of Acme")

        onNodeWithContentDescription("Organization: Acme").performClick()
        waitForText("Globex")
        onNode(hasText("Acme") and hasClickAction()).assertIsSelected()
        shot("tenant-switcher-phone")
        onNodeWithText("Globex").performClick()

        // The page that was open belongs to Acme, and Globex has no reports.
        waitForText("Lamp of Globex")
        assertGone("Details of Lamp of Acme")
        assertGone("Load current version")
        assertEquals(listOf<String?>(ACME, GLOBEX), catalogTenants())
        assertEquals(GLOBEX, backend.selected["ada"])
        assertTrue(backend.requests.filter { it.path.startsWith("/client/") }.all { it.tenant == null })
    }

    @Test
    fun a_wide_window_names_the_organization_in_the_header() = runDesktopComposeUiTest(width = 1100, height = 700) {
        backend.memberships["ada"] = listOf(ACME, GLOBEX)
        backend.selected["ada"] = GLOBEX
        signedIn("ada")
        show()

        // Chosen earlier, perhaps on another device.
        waitForText("Lamp of Globex")
        shot("tenant-switcher-wide")
        switch(from = "Globex", to = "Acme")
        waitForText("Lamp of Acme")
    }

    @Test
    fun without_an_organization_the_user_can_check_again_and_sign_out() = runDesktopComposeUiTest(width = 420, height = 800) {
        show()
        signIn("ada")
        waitForText("You do not belong to an organization yet")
        shot("tenant-none")
        assertEquals(emptyList(), catalogTenants())

        onNodeWithText("Sign out").performClick()
        waitForText("Email")
        signIn("ada")
        waitForText("You do not belong to an organization yet")
        backend.memberships["ada"] = listOf(INITECH)
        onNodeWithText("Check again").performClick()
        waitForText("Lamp of Initech")
    }

    @Test
    fun a_running_request_stays_with_its_organization_and_its_answer_is_not_shown_in_another() =
        runDesktopComposeUiTest(width = 420, height = 800) {
            backend.memberships["ada"] = listOf(ACME, GLOBEX)
            backend.selected["ada"] = ACME
            val answer = CountDownLatch(1).also { backend.held[ACME] = it }
            val shown = Collections.synchronizedSet(mutableSetOf<String>())
            show()
            signIn("ada")
            waitUntil(timeoutMillis = 10_000) { catalogTenants() == listOf<String?>(ACME) }

            switch(from = "Acme", to = "Globex")
            waitForText("Lamp of Globex")
            answer.countDown()
            repeat(10) {
                Thread.sleep(20)
                waitForIdle()
                if (onAllNodesWithText("Lamp of Acme").fetchSemanticsNodes().isNotEmpty()) shown += "Acme"
            }

            assertEquals(emptySet(), shown)
            assertEquals(listOf<String?>(ACME, GLOBEX), catalogTenants())
            // The view model of Acme would have asked for more after its answer.
            assertEquals(listOf<String?>(GLOBEX), backend.requests("/catalog/more").map { it.tenant })
        }

    @Test
    fun a_choice_the_server_refuses_leaves_the_user_where_they_are() = runDesktopComposeUiTest(width = 420, height = 800) {
        backend.memberships["ada"] = listOf(ACME, GLOBEX, INITECH)
        backend.selected["ada"] = ACME
        show()
        signIn("ada")
        waitForText("Lamp of Acme")
        onNodeWithText("Lamp of Acme").performClick()
        waitForText("Details of Lamp of Acme")

        backend.memberships["ada"] = listOf(ACME, INITECH)
        switch(from = "Acme", to = "Globex")
        waitForText("You are not allowed to do this.")
        onNodeWithText("Details of Lamp of Acme").assertExists()
        waitUntil(timeoutMillis = 10_000) { backend.requests("/client/tenant-bootstrap").size == 2 }
        waitForIdle()
        onNodeWithContentDescription("Organization: Acme").performClick()
        waitForText("Initech")
        assertGone("Globex")
    }

    @Test
    fun the_next_user_finds_nothing_of_the_one_before() = runDesktopComposeUiTest(width = 420, height = 800) {
        backend.memberships["ada"] = listOf(ACME, GLOBEX)
        backend.memberships["bob"] = listOf(ACME, INITECH)
        show()
        signIn("ada")
        waitForText("Choose an organization")
        onNodeWithText("Acme").performClick()
        waitForText("Lamp of Acme")
        signOut()
        waitUntil(timeoutMillis = 10_000) { settings.keys.none { it.startsWith("tenant.") } }

        signIn("bob")
        // Acme would be possible for Bob too, but Ada chose it.
        waitForText("Choose an organization")
        assertGone("Globex")
        onNodeWithText("Initech").performClick()
        waitForText("Lamp of Initech")
        assertEquals(setOf(ACME), backend.requests.filter { it.user == "ada" }.mapNotNull { it.tenant }.toSet())
        assertEquals(setOf(INITECH), backend.requests.filter { it.user == "bob" }.mapNotNull { it.tenant }.toSet())
    }

    @Test
    fun a_revoked_membership_leads_back_to_the_choice() = runDesktopComposeUiTest(width = 420, height = 800) {
        backend.memberships["ada"] = listOf(ACME, GLOBEX, INITECH)
        backend.selected["ada"] = GLOBEX
        show()
        signIn("ada")
        waitForText("Lamp of Globex")
        switch(from = "Globex", to = "Acme")
        waitForText("Lamp of Acme")
        waitForTheLastRequest(ACME)

        // The server would go on with Globex now, but the user did not ask for that.
        backend.memberships["ada"] = listOf(GLOBEX, INITECH)
        backend.selected["ada"] = GLOBEX
        onNodeWithText("Reload").performClick()
        waitForText("Choose an organization")
        onNodeWithText("You no longer belong to Acme.").assertExists()
        shot("tenant-membership-lost")
        waitForIdle()
        assertEquals(2, backend.requests("/client/tenant-bootstrap").size)
        assertEquals(listOf<String?>(GLOBEX, ACME, ACME), catalogTenants())

        onNodeWithText("Initech").performClick()
        waitForText("Lamp of Initech")
    }

    @Test
    fun a_user_without_any_membership_left_gets_out_without_a_loop() = runDesktopComposeUiTest(width = 420, height = 800) {
        backend.memberships["ada"] = listOf(ACME)
        show()
        signIn("ada")
        waitForText("Lamp of Acme")
        waitForTheLastRequest(ACME)

        backend.memberships["ada"] = emptyList()
        onNodeWithText("Reload").performClick()
        waitForText("You do not belong to an organization yet")
        Thread.sleep(300)
        waitForIdle()

        assertEquals(2, backend.requests("/client/tenant-bootstrap").size)
        assertEquals(2, catalogTenants().size)
    }

    @Test
    fun a_missing_permission_is_not_mistaken_for_a_lost_membership() = runDesktopComposeUiTest(width = 420, height = 800) {
        backend.memberships["ada"] = listOf(ACME, GLOBEX)
        backend.selected["ada"] = ACME
        show()
        signIn("ada")
        waitForText("Lamp of Acme")

        onNodeWithText("Export").performClick()
        waitForText("Refused with 403")
        waitUntil(timeoutMillis = 10_000) { backend.requests("/client/tenant-bootstrap").size == 2 }
        Thread.sleep(300)
        waitForIdle()

        onNodeWithText("Refused with 403").assertExists("the page is still the same one")
        assertEquals(2, backend.requests("/client/tenant-bootstrap").size)
        assertEquals(1, catalogTenants().size)
    }

    @Test
    fun a_restarted_app_opens_the_same_page_of_the_same_organization() {
        backend.memberships["ada"] = listOf(ACME, GLOBEX)
        backend.selected["ada"] = ACME
        signedIn("ada")
        var saved: Map<String, List<Any?>> = emptyMap()
        runDesktopComposeUiTest(width = 420, height = 800) {
            val state = show()
            waitForText("Lamp of Acme")
            onNodeWithText("Lamp of Acme").performClick()
            waitForText("Details of Lamp of Acme")
            saved = runOnIdle { state.performSave() }
        }
        stop()
        // Another device of the same user went on to Globex; this one stays.
        backend.selected["ada"] = GLOBEX
        start()
        runDesktopComposeUiTest(width = 420, height = 800) {
            show(saved)
            waitForText("Details of Lamp of Acme")
            onNodeWithContentDescription("Organization: Acme").assertExists()
        }
        assertEquals(ACME, backend.selected["ada"])
    }

    @Test
    fun a_failed_start_can_be_repeated() = runDesktopComposeUiTest(width = 420, height = 800) {
        backend.memberships["ada"] = listOf(ACME)
        backend.failures["/client/tenant-bootstrap"] = 500
        show()
        signIn("ada")
        waitForText("The server is having trouble. Please try again later.")
        shot("tenant-error")
        assertEquals(emptyList(), catalogTenants())

        backend.failures.clear()
        onNodeWithText("Try again").performClick()
        waitForText("Lamp of Acme")
    }

    @Test
    fun a_guest_and_an_app_without_a_backend_meet_no_organization() {
        for ((config, hasReports) in listOf(AppConfig(backend.address, accountMode = AccountMode.OPTIONAL) to false, AppConfig() to true)) {
            stop()
            start(config)
            runDesktopComposeUiTest(width = 420, height = 800) {
                show()
                waitForText("Catalog")
                onAllNodesWithText("Load current version").assertCountEquals(if (hasReports) 1 else 0)
            }
        }
        assertTrue(backend.requests("/client/tenant-bootstrap").isEmpty())
    }

    @Test
    fun a_guest_who_signs_in_goes_on_where_they_were_and_a_change_of_the_organization_still_drops_everything() {
        startAsGuest()
        backend.memberships["ada"] = listOf(ACME, GLOBEX)
        runDesktopComposeUiTest(width = 420, height = 800) {
            show()
            waitForText("Lamp of everybody")
            onNodeWithText("Lamp of everybody").performClick()
            waitForText("Details of Lamp of everybody")
            onNodeWithText("Note").performTextInput("my own words")
            openSignIn()
            signIn("ada")
            waitForText("Choose an organization")
            waitForIdle()
            assertEquals(1, backend.requests("/catalog/items").size, "the page of the guest waits for the choice too")

            onNodeWithText("Acme").performClick()
            waitForText("Details of Lamp of everybody")
            onNodeWithText("my own words").assertExists()
            onNodeWithContentDescription("Back").performClick()
            waitForText("Lamp of Acme")
            assertEquals(listOf(null to null, "ada" to ACME), backend.requests("/catalog/items").map { it.user to it.tenant })

            onNodeWithText("Lamp of Acme").performClick()
            waitForText("Details of Lamp of Acme")
            onNodeWithText("Note").performTextInput("about Acme")
            switch(from = "Acme", to = "Globex")
            waitForText("Lamp of Globex")
            assertGone("Details of Lamp of Acme")
            onNodeWithText("Lamp of Globex").performClick()
            waitForText("Details of Lamp of Globex")
            assertGone("about Acme")
            assertEquals(listOf(null, ACME, GLOBEX), catalogTenants())
        }
    }

    @Test
    fun a_guest_reaches_the_page_the_sign_in_was_for() {
        startAsGuest()
        backend.memberships["ada"] = listOf(ACME)
        runDesktopComposeUiTest(width = 420, height = 800) {
            show()
            waitForText("Lamp of everybody")
            openSignIn()
            signIn("ada")

            waitForText("Details of the user")
            onNodeWithContentDescription("Back").performClick()
            waitForText("Lamp of Acme")
            assertEquals(listOf(null, ACME), catalogTenants())
        }
    }

    @Test
    fun a_restart_during_the_choice_changes_nothing_for_the_one_who_was_a_guest() {
        startAsGuest()
        backend.memberships["ada"] = listOf(ACME, GLOBEX)
        var saved: Map<String, List<Any?>> = emptyMap()
        runDesktopComposeUiTest(width = 420, height = 800) {
            val state = show()
            waitForText("Lamp of everybody")
            openSignIn()
            signIn("ada")
            waitForText("Choose an organization")
            saved = runOnIdle { state.performSave() }
        }
        startAsGuest()
        runDesktopComposeUiTest(width = 420, height = 800) {
            show(saved)
            waitForText("Choose an organization")
            onNodeWithText("Globex").performClick()
            waitForText("Details of the user")
            onNodeWithContentDescription("Back").performClick()
            waitForText("Lamp of Globex")
            assertEquals(listOf(null, GLOBEX), catalogTenants())
        }
    }

    @Test
    fun a_restarted_app_shows_nothing_of_an_organization_that_was_lost_meanwhile() {
        backend.memberships["ada"] = listOf(ACME)
        signedIn("ada")
        var saved: Map<String, List<Any?>> = emptyMap()
        runDesktopComposeUiTest(width = 420, height = 800) {
            val state = show()
            waitForText("Lamp of Acme")
            onNodeWithText("Lamp of Acme").performClick()
            waitForText("Details of Lamp of Acme")
            saved = runOnIdle { state.performSave() }
        }
        stop()
        backend.memberships["ada"] = listOf(GLOBEX, INITECH)
        start()
        runDesktopComposeUiTest(width = 420, height = 800) {
            show(saved)
            waitForText("Choose an organization")
            onNodeWithText("Globex").performClick()
            waitForText("Lamp of Globex")
            assertGone("Details of Lamp of Acme")
        }
    }

    @Test
    fun a_recreated_activity_keeps_the_page_and_asks_nothing_again() {
        backend.memberships["ada"] = listOf(ACME, GLOBEX)
        backend.selected["ada"] = ACME
        signedIn("ada")
        val viewModels = ViewModelStore()
        var saved: Map<String, List<Any?>> = emptyMap()
        runDesktopComposeUiTest(width = 420, height = 800) {
            val state = show(viewModels = viewModels)
            waitForText("Lamp of Acme")
            onNodeWithText("Lamp of Acme").performClick()
            waitForText("Details of Lamp of Acme")
            saved = runOnIdle { state.performSave() }
        }
        runDesktopComposeUiTest(width = 420, height = 800) {
            show(saved, viewModels)
            waitForText("Details of Lamp of Acme")
            assertEquals(1, backend.requests("/client/tenant-bootstrap").size)
            assertEquals(1, catalogTenants().size)
            switch(from = "Acme", to = "Globex")
            waitForText("Lamp of Globex")
        }
    }

    @Test
    fun a_choice_that_is_answered_after_the_sign_out_changes_nothing_for_the_next_user() =
        runDesktopComposeUiTest(width = 420, height = 800) {
            backend.memberships["ada"] = listOf(ACME, GLOBEX)
            backend.selected["ada"] = ACME
            backend.memberships["bob"] = listOf(INITECH)
            val answer = CountDownLatch(1).also { backend.heldChoices[GLOBEX] = it }
            show()
            signIn("ada")
            waitForText("Lamp of Acme")
            switch(from = "Acme", to = "Globex")
            waitUntil(timeoutMillis = 10_000) { backend.requests("/client/tenant-context").size == 1 }

            signOut()
            answer.countDown()
            signIn("bob")
            waitForText("Lamp of Initech")
            waitUntil(timeoutMillis = 10_000) { backend.selected["ada"] == GLOBEX }
            Thread.sleep(300)
            waitForIdle()

            onNodeWithText("Lamp of Initech").assertExists()
            assertEquals(setOf(INITECH), backend.requests.filter { it.user == "bob" }.mapNotNull { it.tenant }.toSet())
        }

    /** The server refuses every request that names the lost organization, and the session has to end there all the same. */
    @Test
    fun a_removed_member_who_signs_out_is_signed_out_on_the_server_too() = runDesktopComposeUiTest(width = 420, height = 800) {
        backend.memberships["ada"] = listOf(ACME)
        show()
        signIn("ada")
        waitForText("Lamp of Acme")
        waitForTheLastRequest(ACME)

        backend.memberships["ada"] = emptyList()
        signOut()

        assertEquals(listOf("refresh-ada"), backend.revoked)
    }

    @Test
    fun a_change_of_the_language_keeps_the_organization_and_its_page() = runDesktopComposeUiTest(width = 420, height = 800) {
        val languages = KoinPlatform.getKoin().get<LanguageRepository>()
        backend.memberships["ada"] = listOf(ACME, GLOBEX)
        show()
        signIn("ada")
        waitForText("Choose an organization")
        languages.select(AppLanguage.TURKISH)
        waitForText("Kuruluş seçin")
        shot("tenant-chooser-tr")

        onNodeWithText("Acme").performClick()
        waitForText("Lamp of Acme")
        onNodeWithText("Lamp of Acme").performClick()
        waitForText("Details of Lamp of Acme")
        onNodeWithContentDescription("Kuruluş: Acme").assertExists()
        languages.select(AppLanguage.ENGLISH)
        waitUntil(timeoutMillis = 10_000) { onAllNodesWithContentDescription("Organization: Acme").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Details of Lamp of Acme").assertExists()
        assertEquals(1, catalogTenants().size)
    }
}
