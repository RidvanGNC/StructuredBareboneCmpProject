package org.structured_barebone.cmp_project

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import com.russhwolf.settings.MapSettings
import com.russhwolf.settings.Settings
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import org.koin.mp.KoinPlatform
import org.structured_barebone.data.client.AccountMode
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.GuestAccess
import org.structured_barebone.data.domain.SecureKeyStore
import org.structured_barebone.data.implementation.DesktopIdentity
import org.structured_barebone.data.implementation.InMemorySecureKeyStore
import org.structured_barebone.data.model.ServerException
import org.structured_barebone.feature.FeatureModule
import org.structured_barebone.navigation.AppFeature
import org.structured_barebone.navigation.AppFeatures
import org.structured_barebone.navigation.AppNavigator
import org.structured_barebone.navigation.AppSlot
import org.structured_barebone.navigation.SignInButton
import org.structured_barebone.navigation.SlotContent
import org.structured_barebone.navigation.page
import org.structured_barebone.packages.account.AccountOptions
import org.structured_barebone.packages.account.accountFeature
import org.structured_barebone.packages.images.ImageAddress
import org.structured_barebone.packages.images.RemoteImage
import org.structured_barebone.packages.images.imagesFeature
import org.structured_barebone.packages.tenant.FakeTenantBackend
import org.structured_barebone.packages.tenant.FakeTenantBackend.Companion.ACME
import org.structured_barebone.packages.tenant.FakeTenantBackend.Companion.COLORS
import org.structured_barebone.packages.tenant.FakeTenantBackend.Companion.GLOBEX
import org.structured_barebone.packages.tenant.tenantFeature
import org.structured_barebone.theme.IconSize
import org.structured_barebone.ui.ScreenHeader
import java.awt.Color
import java.io.File
import java.util.Locale
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@Serializable
data object ShelfPage

@Serializable
data class ShelfItemPage(val name: String)

class ShelfViewModel(private val client: HttpClient, private val config: AppConfig, guests: GuestAccess) : ViewModel() {
    val name = MutableStateFlow("Loading")

    init {
        load()
        guests.signedIn.onEach { load() }.launchIn(viewModelScope)
    }

    private fun load() {
        viewModelScope.launch {
            name.value = try {
                Regex("Lamp of \\w+").find(client.get(config.url("/catalog/items")).bodyAsText())!!.value
            } catch (e: ServerException) {
                "Refused with ${e.status}"
            }
        }
    }
}

/**
 * The account, tenant and images packages installed together, in the real app shell with the real Koin modules and HTTP
 * client, against one server. Each package has tests of its own; here is what only the combination can get wrong.
 */
@OptIn(ExperimentalTestApi::class)
class InstalledPackagesTest {
    private val originalLocale = Locale.getDefault()
    private val main = TestMain()
    private val phone = RecreatableHost()
    private val accounts = FakeIdentityServer()
    private val backend = FakeTenantBackend(accounts)
    private val settings = MapSettings()
    private val systemBack = DirectNavigationEventInput()

    /** The images keep their cache in a folder of this name. */
    private val identity = DesktopIdentity("org.example.installed-packages-test")

    /** The navigator of the shell; a deep link uses the same one. */
    private lateinit var shell: AppNavigator

    private val account = accountFeature(AccountOptions(deletion = true))

    /** A list with a picture that has the same id for every tenant, and a sub page. */
    private val shelf = AppFeature(
        module = FeatureModule("shelf", "1.0.0", koinModules = listOf(module { viewModel { ShelfViewModel(get(), get(), get()) } })),
        pages = listOf(
            page<ShelfPage>(guestContent = "catalog.items") { _, navigator ->
                val name by koinViewModel<ShelfViewModel>().name.collectAsStateWithLifecycle()
                Column {
                    ScreenHeader("Shelf")
                    TextButton(onClick = { navigator.open(ShelfItemPage(name)) }) { Text(name) }
                    val address = koinInject<AppConfig>().url("/files/1")
                    RemoteImage(ImageAddress(address, key = "1"), "Picture", Modifier.size(IconSize.avatar))
                }
            },
            page<ShelfItemPage>(guestContent = "catalog.items") { route, navigator ->
                var note by rememberSaveable { mutableStateOf("") }
                Column {
                    ScreenHeader("Item", onBack = navigator::back)
                    Text("Details of ${route.name}")
                    OutlinedTextField(note, { note = it }, label = { Text("Note") })
                    SignInButton()
                }
            },
        ),
        slots = listOf(SlotContent(AppSlot.TOP_BAR, guestContent = "catalog.items") { navigator -> SideEffect { shell = navigator } }),
        startPage = ShelfPage,
    )

    @BeforeTest
    fun setUp() {
        Locale.setDefault(Locale.ENGLISH)
        main.install()
        backend.memberships["new"] = listOf(ACME, GLOBEX)
        backend.memberships["user"] = listOf(ACME)
    }

    @AfterTest
    fun tearDown() {
        KoinPlatform.getKoin().get<HttpClient>().close()
        backend.close()
        main.uninstall(phone.viewModelStores)
        caches().forEach { it.deleteRecursively() }
        Locale.setDefault(originalLocale)
    }

    private fun caches() = listOfNotNull(
        System.getenv("LOCALAPPDATA"), System.getenv("XDG_CACHE_HOME"),
        System.getProperty("user.home") + "/.cache", System.getProperty("user.home") + "/Library/Caches",
    ).map { File(it, identity.applicationId) }.filter { it.isDirectory }

    private fun DesktopComposeUiTest.open(accountMode: AccountMode) {
        startApp(AppConfig(backend.address, accountMode = accountMode), AppFeatures(baseFeature, listOf(tenantFeature, account, imagesFeature, shelf))) {
            modules(
                module {
                    single<Settings> { settings }
                    single<SecureKeyStore> { InMemorySecureKeyStore() }
                    single { identity }
                },
            )
        }
        setContent {
            phone.Content {
                val dispatcher = LocalNavigationEventDispatcherOwner.current!!.navigationEventDispatcher
                DisposableEffect(dispatcher) {
                    dispatcher.addInput(systemBack)
                    onDispose { dispatcher.removeInput(systemBack) }
                }
                App()
            }
        }
    }

    private fun DesktopComposeUiTest.shows(text: String) = onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    private fun DesktopComposeUiTest.waitForText(text: String) = waitUntil("'$text' is shown", timeoutMillis = 10_000) { shows(text) }

    private fun DesktopComposeUiTest.assertAbsent(text: String) = onAllNodesWithText(text, substring = true).assertCountEquals(0)

    private fun DesktopComposeUiTest.field(label: String) = onNode(hasSetTextAction() and hasText(label))

    private fun DesktopComposeUiTest.press(label: String) {
        waitUntil("'$label' can be pressed", timeoutMillis = 10_000) { onAllNodes(hasText(label) and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
        onNode(hasText(label) and hasClickAction()).performClick()
        waitForIdle()
    }

    /** What the back gesture of a phone and Escape on the desktop cause. */
    private fun DesktopComposeUiTest.goBack() {
        runOnIdle { systemBack.backCompleted() }
        waitForIdle()
    }

    private fun DesktopComposeUiTest.shot(name: String) {
        waitForIdle()
        val file = File("build/ui-shots/$name.png").also { it.parentFile.mkdirs() }
        ImageIO.write(onAllNodes(isRoot()).onLast().captureToImage().toAwtImage(), "png", file)
    }

    private fun DesktopComposeUiTest.signIn(email: String, password: String) {
        waitForText("Forgot your password?")
        field("Email").performTextReplacement(email)
        field("Password").performTextReplacement(password)
        press("Sign in")
    }

    private fun DesktopComposeUiTest.registerAndSignIn() {
        press("Create an account")
        waitForText("We send a message to your email address.")
        field("Email").performTextReplacement(NEW_USER)
        field("Password").performTextInput(PASSWORD)
        press("Create account")
        waitForText("Look for our message at $NEW_USER.")
        field("Text of the message").performTextInput(accounts.lastMail)
        press("Confirm address")
        waitForText("Your email address is confirmed.")
        signIn(NEW_USER, PASSWORD)
    }

    private fun DesktopComposeUiTest.switch(from: String, to: String) {
        onNodeWithContentDescription("Organization: $from").performClick()
        press(to)
    }

    private fun DesktopComposeUiTest.waitForPicture(color: Color) = waitUntil("the picture is $color", timeoutMillis = 10_000) {
        val picture = onAllNodesWithContentDescription("Picture").fetchSemanticsNodes().isNotEmpty() &&
            onNodeWithContentDescription("Picture").captureToImage().toPixelMap().let { Color(it[it.width / 2, it.height / 2].toArgb()) } == color
        picture
    }

    private fun pictures() = backend.requests("/files/1").map { it.user to it.tenant }

    @Test
    fun a_new_user_works_in_two_organizations_and_leaves_nothing_for_the_next_one() = runDesktopComposeUiTest(width = 420, height = 800) {
        open(AccountMode.REQUIRED)
        waitForText("Forgot your password?")
        registerAndSignIn()

        waitForText("Choose an organization")
        press("Acme")
        waitForText("Lamp of Acme")
        waitForPicture(COLORS.getValue(ACME))
        press("Lamp of Acme")
        waitForText("Details of Lamp of Acme")
        shot("installed-packages")

        switch(from = "Acme", to = "Globex")
        waitForText("Lamp of Globex")
        waitForPicture(COLORS.getValue(GLOBEX))
        assertAbsent("Details of")
        switch(from = "Globex", to = "Acme")
        waitForText("Lamp of Acme")
        waitForPicture(COLORS.getValue(ACME))
        assertEquals(listOf<Pair<String?, String?>>("new" to ACME, "new" to GLOBEX), pictures(), "the second visit finds the picture in the cache")

        press("Profile")
        waitForText("Account security")
        onNode(hasText("Change password") and hasClickAction()).performScrollTo().performClick()
        field("Current password").performTextInput(PASSWORD)
        field("New password").performTextInput("another long password")
        press("Save password")
        waitForText("Your password has been changed. Sign in with the new one.")
        assertAbsent("Your session has expired.")
        assertTrue(settings.keys.none { it.startsWith("tenant.") }, "left behind: ${settings.keys}")

        signIn(FakeIdentityServer.OLD_USER, FakeIdentityServer.OLD_PASSWORD)
        waitForText("Lamp of Acme")
        waitForPicture(COLORS.getValue(ACME))
        assertAbsent("Your password has been changed.")
        onAllNodesWithContentDescription("Organization: Acme").assertCountEquals(0)
        press("Profile")
        waitForText(FakeIdentityServer.OLD_USER)
        assertAbsent(NEW_USER)
        assertEquals("user" to ACME, pictures().last(), "the same picture of the same organization, but asked for by the new user")
        assertEquals(setOf(ACME), backend.requests.filter { it.user == "user" }.mapNotNull { it.tenant }.toSet())
    }

    @Test
    fun a_guest_registers_in_the_sign_in_and_is_back_on_the_page_he_came_from() = runDesktopComposeUiTest(width = 420, height = 800) {
        open(AccountMode.OPTIONAL)
        waitForText("Lamp of everybody")
        waitForPicture(Color.GREEN)
        press("Lamp of everybody")
        field("Note").performTextInput("my own words")
        press("Sign in")
        registerAndSignIn()

        waitForText("Choose an organization")
        press("Globex")
        waitForText("Details of Lamp of everybody")
        assertTrue(shows("my own words"))
        goBack()
        waitForText("Lamp of Globex")
        waitForPicture(COLORS.getValue(GLOBEX))
        assertEquals(listOf(null to null, "new" to GLOBEX), pictures())
        assertEquals(listOf(null, GLOBEX), backend.requests("/catalog/items").map { it.tenant })
    }

    @Test
    fun a_guest_leaves_the_sign_in_step_by_step_or_at_once() = runDesktopComposeUiTest(width = 420, height = 800) {
        open(AccountMode.OPTIONAL)
        waitForText("Lamp of everybody")
        press("Lamp of everybody")
        waitForText("Details of Lamp of everybody")

        val linksOfThePages = listOf("Create an account" to "We send a message to your email address.", "Forgot your password?" to "Reset your password")
        for ((link, text) in linksOfThePages) {
            press("Sign in")
            press(link)
            waitForText(text)
            goBack()
            waitForText("Forgot your password?")
            assertAbsent(text)
            press(link)
            onNodeWithContentDescription("Back").performClick()
            waitForText("Forgot your password?")
            goBack()
            waitForText("Details of Lamp of everybody")
            assertAbsent("Forgot your password?")

            press("Sign in")
            press(link)
            waitForText(text)
            shot("installed-packages-guest-${link.substringBefore(' ').lowercase()}")
            press("Cancel")
            waitForText("Details of Lamp of everybody")
            assertAbsent(text)
        }
        goBack()
        waitForText("Lamp of everybody")
        assertFalse(backend.requests.any { it.user != null })
    }

    @Test
    fun a_guest_never_gets_to_the_pages_of_an_account() = runDesktopComposeUiTest(width = 420, height = 800) {
        open(AccountMode.OPTIONAL)
        waitForText("Lamp of everybody")

        val routes = account.pages.map { it.route.java.getField("INSTANCE").get(null) }
        assertEquals(3, routes.size)
        for (route in routes) {
            runOnIdle { shell.open(route) }
            waitForText("This page needs an account.")
            listOf("Current password", "New password", "Last active:").forEach { assertAbsent(it) }
            goBack()
            waitForText("Lamp of everybody")
        }
        press("Profile")
        waitForText("Appearance")
        assertAbsent("Account security")
        assertTrue(backend.requests.none { it.path.startsWith("/identity/") })

        // The same route opens after the sign-in.
        runOnIdle { shell.open(routes.first()) }
        waitForText("This page needs an account.")
        press("Sign in")
        signIn(FakeIdentityServer.OLD_USER, FakeIdentityServer.OLD_PASSWORD)
        waitForText("Current password")
    }

    @Test
    fun a_guest_signs_in_deletes_the_account_and_is_a_guest_again() = runDesktopComposeUiTest(width = 420, height = 800) {
        open(AccountMode.OPTIONAL)
        waitForText("Lamp of everybody")
        press("Profile")
        press("Sign in")
        signIn(FakeIdentityServer.OLD_USER, FakeIdentityServer.OLD_PASSWORD)
        waitForText("Account security")
        onNode(hasText("Delete account") and hasClickAction()).performScrollTo().performClick()
        field("Current password").performTextInput(FakeIdentityServer.OLD_PASSWORD)
        press("Delete account")
        onNode(hasText("Delete account") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()

        waitForText("Your account has been deleted.")
        waitForText("Lamp of everybody")
        waitForPicture(Color.GREEN)
        assertAbsent("Lamp of Acme")
        assertTrue(settings.keys.none { it.startsWith("tenant.") })
    }

    private companion object {
        const val NEW_USER = "new@example.test"
        const val PASSWORD = "a new long password"
    }
}
