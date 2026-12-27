package org.structured_barebone.cmp_project

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.NativeClipboard
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import com.russhwolf.settings.MapSettings
import com.russhwolf.settings.Settings
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpResponseData
import io.ktor.client.request.get
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.koin.dsl.module
import org.koin.mp.KoinPlatform
import org.structured_barebone.data.client.AccountMode
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.AppLog
import org.structured_barebone.data.client.CurrentUser
import org.structured_barebone.data.client.HttpClientOptions
import org.structured_barebone.data.client.LogSink
import org.structured_barebone.data.client.SessionManager
import org.structured_barebone.data.client.TokenProvider
import org.structured_barebone.data.client.createHttpClient
import org.structured_barebone.data.domain.LanguageRepository
import org.structured_barebone.data.domain.SecureKeyStore
import org.structured_barebone.data.implementation.InMemorySecureKeyStore
import org.structured_barebone.navigation.AppFeatures
import org.structured_barebone.packages.device.DeviceOptions
import org.structured_barebone.packages.device.deviceFeature
import org.structured_barebone.shared.model.AppLanguage
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.io.File
import java.util.Collections
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The optional device package, installed the way a product does it: a device key signs in instead of an account, without a
 * change in the base. It runs in the real app shell against [FakeDeviceServer]. Screenshots are written to `build/ui-shots`.
 */
@OptIn(ExperimentalTestApi::class)
class DeviceSignInTest {
    private val config = AppConfig("https://api.test")
    private val main = TestMain()
    private val phone = RecreatableHost()
    private val server = FakeDeviceServer()
    private val secureStore = InMemorySecureKeyStore()
    private val settings = MapSettings()
    private val clipboard = FakeClipboard()
    private val log: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val originalLocale = Locale.getDefault()

    @BeforeTest
    fun setUp() {
        Locale.setDefault(Locale.ENGLISH)
        main.install()
        AppLog.sink = LogSink { _, message, cause -> log += "$message ${cause?.stackTraceToString()}" }
    }

    @AfterTest
    fun tearDown() {
        AppLog.sink = null
        main.uninstall(phone.viewModelStores)
        Locale.setDefault(originalLocale)
    }

    private fun DesktopComposeUiTest.open(options: DeviceOptions = DeviceOptions(), config: AppConfig = this@DeviceSignInTest.config) {
        startApp(config, AppFeatures(baseFeature, listOf(deviceFeature(options)))) {
            modules(
                module {
                    single<Settings> { settings }
                    single<SecureKeyStore> { secureStore }
                    single<HttpClient> {
                        createHttpClient(server.engine, HttpClientOptions(get(), config.apiBaseUrl, get(), maxRetries = 0, enableNetworkLogging = true))
                    }
                },
            )
        }
        setContent { phone.Content { CompositionLocalProvider(LocalClipboard provides clipboard) { App() } } }
    }

    private val tokens: TokenProvider get() = KoinPlatform.getKoin().get()

    private fun DesktopComposeUiTest.waitForText(text: String) =
        waitUntil("'$text' is shown", timeoutMillis = 5_000) { onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    private fun DesktopComposeUiTest.assertAbsent(text: String) = onAllNodesWithText(text, substring = true).assertCountEquals(0)

    private fun DesktopComposeUiTest.field(label: String) = onNode(hasSetTextAction() and hasText(label))

    private fun DesktopComposeUiTest.press(label: String) {
        waitUntil("'$label' can be pressed", timeoutMillis = 5_000) { onAllNodes(hasText(label) and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
        onNode(hasText(label) and hasClickAction()).performClick()
        waitForIdle()
    }

    /** The window as the user sees it; a dialog is a root of its own on top. */
    private fun DesktopComposeUiTest.shot(name: String) {
        waitForIdle()
        val file = File("build/ui-shots/$name.png").also { it.parentFile.mkdirs() }
        ImageIO.write(onAllNodes(isRoot()).onLast().captureToImage().toAwtImage(), "png", file)
    }

    private fun DesktopComposeUiTest.pair(code: String = server.newCode()) {
        waitForText("Pair this device")
        field("Pairing code").performTextReplacement(code)
        press("Pair device")
    }

    private fun DesktopComposeUiTest.pairAndOpen(options: DeviceOptions = DeviceOptions()) {
        open(options)
        waitForText("Pair this device")
        assertAbsent("Email")
        pair()
        waitForHome()
        waitForProfile()
    }

    /** The server answers on other threads, so the failure says how far it got. */
    private fun DesktopComposeUiTest.waitForProfile() = try {
        waitUntil("the profile is loaded", timeoutMillis = 5_000) { user().profile != null }
    } catch (e: ComposeTimeoutException) {
        throw AssertionError("No profile: ${user()}, requests: ${server.calls}", e)
    }

    private fun DesktopComposeUiTest.openDevices() {
        press("Profile")
        waitForText("Signing out removes this device")
        shot("device-profile")
        onNode(hasText("Paired devices") and hasClickAction()).performScrollTo().performClick()
        waitForText("Add a device")
    }

    private fun user() = KoinPlatform.getKoin().get<CurrentUser>().state.value

    private fun load() = runBlocking { runCatching { KoinPlatform.getKoin().get<HttpClient>().get(config.url("/notes")) } }

    private val hasError = SemanticsMatcher.keyIsDefined(SemanticsProperties.Error)

    // region The session

    @Test
    fun an_expired_access_token_is_renewed_with_the_device_key() = runDesktopComposeUiTest(width = 420, height = 800) {
        pairAndOpen()
        val secret = runBlocking { tokens.refreshToken() }
        server.calls.clear()
        server.bodies.clear()
        server.expired = true

        assertEquals(HttpStatusCode.OK, load().getOrThrow().status)

        assertEquals(listOf("GET /notes with token", "POST /devices/token", "GET /notes with token"), server.calls.toList())
        val device = server.devices.last()
        assertEquals("""{"deviceId":"${device.id}","key":"${device.key}"}""", server.bodies.single { it.isNotEmpty() })
        assertNotNull(secret)
        assertEquals(secret, runBlocking { tokens.refreshToken() })
    }

    @Test
    fun a_revoked_device_returns_to_its_own_sign_in_screen() = runDesktopComposeUiTest(width = 420, height = 800) {
        pairAndOpen()
        server.expired = true
        server.devices.removeLast()

        load()

        waitForText("Pair this device")
        waitForText("This device no longer has access. Pair it with a new code.")
        shot("device-revoked")
        assertNull(runBlocking { tokens.tokens() })
        // The screen is ready for the next code.
        pair()
        waitForHome()
    }

    @Test
    fun signing_out_revokes_the_device_on_the_server() = signsOut { id -> listOf("DELETE /devices/$id with token") }

    /** After a quarter of an hour in the background, for example. */
    @Test
    fun signing_out_revokes_the_device_also_with_an_expired_access_token() = signsOut(expired = true) { id ->
        listOf("DELETE /devices/$id with token", "POST /devices/token", "DELETE /devices/$id with token")
    }

    private fun signsOut(expired: Boolean = false, calls: (id: String) -> List<String>) = runDesktopComposeUiTest(width = 420, height = 800) {
        pairAndOpen()
        val id = server.devices.last().id
        server.calls.clear()
        server.expired = expired

        runOnIdle { KoinPlatform.getKoin().get<SessionManager>().signOut() }

        waitForText("Pair this device")
        assertEquals(calls(id), server.calls.toList())
        assertTrue(server.devices.none { it.id == id })
        assertNull(runBlocking { tokens.tokens() })
    }

    /** For example a server that was updated without the devices module: the key has to be there when it is back. */
    @Test
    fun another_refusal_does_not_destroy_the_key() = runDesktopComposeUiTest(width = 420, height = 800) {
        pairAndOpen()
        server.expired = true
        for (code in listOf("auth.unauthenticated", "server.error", "devices.group.conflict")) {
            server.tokenRefusal = code
            assertTrue(load().isFailure, code)
            assertNotNull(runBlocking { tokens.tokens() }, code)
        }

        server.tokenRefusal = null
        assertEquals(HttpStatusCode.OK, load().getOrThrow().status)
        assertAbsent("Pair this device")
    }

    /** The code is used up and the key is shown only once, so the device must not lose it. */
    @Test
    fun a_device_whose_first_token_does_not_arrive_is_paired_all_the_same() = runDesktopComposeUiTest(width = 420, height = 800) {
        server.tokenRefusal = "server.error"
        open()
        pair()
        waitForHome()
        assertEquals(2, server.devices.size)

        server.tokenRefusal = null
        assertEquals(HttpStatusCode.OK, load().getOrThrow().status)
    }

    /** The app had accounts before and was updated: what it has kept is no key. */
    @Test
    fun a_kept_session_of_an_account_leads_to_pairing() = runDesktopComposeUiTest(width = 420, height = 800) {
        settings.putBoolean("has_session", true)
        runBlocking { secureStore.save("session", """{"accessToken":"old","refreshToken":"old"}""".encodeToByteArray()) }
        open()

        waitForText("Pair this device")
        waitForText("This device no longer has access. Pair it with a new code.")
        // It was not sent anywhere either.
        assertTrue(server.bodies.all { it.isEmpty() })
    }

    @Test
    fun a_paired_device_stays_paired_after_a_restart() = runDesktopComposeUiTest(width = 420, height = 800) {
        pairAndOpen()

        runOnIdle { phone.restartProcess() }

        waitForHome()
        assertAbsent("Pair this device")
        assertEquals(1, server.calls.count { it.startsWith("POST /devices/register") })
    }

    // endregion

    // region Pairing

    @Test
    fun a_device_is_paired_with_a_name_and_a_code() = runDesktopComposeUiTest(width = 420, height = 800) {
        open(DeviceOptions(permissions = setOf("notes.read")))
        waitForText("Pair this device")
        assertAbsent("Start without a code")
        field("Name of this device").assertTextContains(System.getProperty("os.name"))
        shot("device-pair-compact")

        field("Name of this device").performTextReplacement(" Kitchen ")
        val code = server.newCode()
        pair(" ${code.take(20)}\n${code.drop(20)} ")

        waitForHome()
        waitForProfile()
        assertEquals("""{"name":"Kitchen","pairingCode":"$code"}""", server.bodies.first())
        val profile = user().profile!!
        assertEquals("Kitchen", profile.displayName)
        assertEquals("group", profile.id)
        assertEquals(setOf("notes.read"), profile.permissions)
    }

    @Test
    fun a_code_that_does_not_work_is_refused_at_its_field() = runDesktopComposeUiTest(width = 420, height = 800) {
        open()
        pair("")
        waitForText("This field is required.")
        assertEquals(emptyList(), server.calls.toList())

        pair("wrong")

        waitForText("This code does not work")
        field("Pairing code").assert(hasError)
        field("Name of this device").assert(!hasError)
        shot("device-pair-refused")
    }

    /** Removing a device makes the open code invalid, so there is no way back in with it. */
    @Test
    fun a_full_group_asks_to_remove_a_device_and_for_a_new_code() = runDesktopComposeUiTest(width = 420, height = 800) {
        open()
        server.limit = 1
        pair()
        waitForText("There are too many paired devices. Remove one on another device, then create a new code there.")

        server.remove(server.devices.single())
        press("Pair device")
        waitForText("This code does not work")
        pair()
        waitForHome()
    }

    @Test
    fun open_registration_starts_without_a_code() = runDesktopComposeUiTest(width = 420, height = 800) {
        server.openRegistration = true
        open(DeviceOptions(openRegistration = true))
        waitForText("Pair this device")
        shot("device-pair-open")
        press("Start without a code")

        waitForHome()
        waitForProfile()
        assertFalse("pairingCode\":\"" in server.bodies.first())
        assertEquals(server.devices.last().group, user().profile!!.id)
    }

    @Test
    fun a_server_without_open_registration_says_so() = runDesktopComposeUiTest(width = 420, height = 800) {
        open(DeviceOptions(openRegistration = true))
        press("Start without a code")

        waitForText("This service only accepts devices with a pairing code.")
    }

    @Test
    fun the_sample_accounts_sign_in_without_a_server() = runDesktopComposeUiTest(width = 420, height = 800) {
        open(config = AppConfig(accountMode = AccountMode.REQUIRED, debugBuild = true))

        waitForText("Sign in to continue.")
        assertAbsent("Pair this device")
    }

    // endregion

    // region The devices

    @Test
    fun a_paired_device_adds_another_one() = runDesktopComposeUiTest(width = 420, height = 1100) {
        pairAndOpen()
        openDevices()
        press("Create code")

        waitUntil { server.code != null }
        waitForText(server.code!!)
        waitForText("It works once, until")
        shot("device-code")
        press("Copy code")
        waitForText("The code has been copied.")
        assertEquals(server.code, clipboard.text)

        server.join(server.code!!, "Tablet")
        onNodeWithContentDescription("Refresh").performClick()
        waitForText("Tablet")
        shot("device-list")
    }

    @Test
    fun a_lost_device_is_removed() = runDesktopComposeUiTest(width = 420, height = 1100) {
        pairAndOpen()
        openDevices()
        press("Create code")
        waitForText("It works once, until")
        waitForText("Old phone")
        // The own device goes with "Sign out", so there is one button only.
        press("Remove")
        waitForText("Old phone loses access")
        shot("device-remove-dialog")
        onNode(hasText("Remove") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()

        waitUntil { onAllNodesWithText("Old phone", substring = true).fetchSemanticsNodes().isEmpty() }
        assertEquals(1, server.devices.size)
        // The server has made the code invalid as well.
        assertAbsent("It works once, until")
    }

    @Test
    fun a_device_that_is_already_gone_leaves_the_list() = runDesktopComposeUiTest(width = 420, height = 1100) {
        pairAndOpen()
        openDevices()
        waitForText("Old phone")
        server.devices.removeFirst()
        press("Remove")
        onNode(hasText("Remove") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()

        waitUntil { onAllNodesWithText("Old phone", substring = true).fetchSemanticsNodes().isEmpty() }
    }

    /** Its access token still works, but the list no longer has it. */
    @Test
    fun a_removed_device_finds_out_when_it_loads_the_list() = findsOut { onNodeWithContentDescription("Refresh").performClick() }

    /** This refusal comes without a challenge, so it does not lead to a new access token. */
    @Test
    fun a_removed_device_finds_out_when_it_asks_for_a_code() = findsOut { press("Create code") }

    private fun findsOut(call: DesktopComposeUiTest.() -> Unit) = runDesktopComposeUiTest(width = 420, height = 1100) {
        pairAndOpen()
        openDevices()
        waitForText("Old phone")
        server.devices.removeLast()

        call()

        waitForText("This device no longer has access. Pair it with a new code.")
        waitForText("Pair this device")
        assertNull(runBlocking { tokens.tokens() })
        // Its advice has been followed.
        pair()
        waitForHome()
        assertAbsent("This device no longer has access.")
    }

    /** On Windows another program can hold the clipboard. */
    @Test
    fun a_code_that_cannot_be_copied_stays_to_be_selected() = runDesktopComposeUiTest(width = 420, height = 1100) {
        pairAndOpen()
        openDevices()
        press("Create code")
        waitForText("It works once, until")
        clipboard.blocked = true
        press("Copy code")

        waitForText("The code could not be copied.")
        waitForText(server.code!!)
        assertAbsent("The code has been copied.")
    }

    // endregion

    @Test
    fun the_key_and_the_codes_stay_out_of_logs_and_saved_state() = runDesktopComposeUiTest(width = 420, height = 1100) {
        open()
        waitForText("Pair this device")
        val typed = server.newCode()
        field("Pairing code").performTextInput(typed)
        field("Name of this device").performTextReplacement("Kitchen")
        runOnIdle { phone.restartProcess() }
        waitForText("Pair this device")
        assertAbsent(typed)

        // An answer that cannot be read is what a log would quote.
        server.unreadable = true
        pair(typed)
        waitForText("Something went wrong")
        server.unreadable = false
        pair()
        waitForHome()
        openDevices()
        press("Create code")
        waitForText("It works once, until")
        val shown = server.code!!
        runOnIdle { phone.restartProcess() }
        waitForText("Add a device")
        assertAbsent(shown)

        server.expired = true
        load()
        val text = log.joinToString("\n")
        assertContains(text, "/devices/register")
        for (secret in server.devices.map { it.key } + server.codes) assertFalse(secret in text)
        // The settings are a plain file.
        assertTrue(settings.keys.none { key -> server.devices.any { it.key in settings.getString(key, "") } })
    }

    @Test
    fun the_pages_follow_the_language_and_the_width() = runDesktopComposeUiTest(width = 1000, height = 800) {
        open(DeviceOptions(openRegistration = true))
        runOnIdle { KoinPlatform.getKoin().get<LanguageRepository>().select(AppLanguage.TURKISH) }
        waitForText("Bu cihazı eşleştirin")
        shot("device-pair-tr")
        field("Eşleştirme kodu").performTextReplacement(server.newCode())
        press("Cihazı eşleştir")
        press("Profil")
        press("Eşleştirilmiş cihazlar")
        waitForText("Cihaz ekle")
        press("Kod oluştur")
        waitForText("Bir kez kullanılabilir")
        shot("device-list-tr")
    }
}

/** The real one would replace what the developer has copied. */
@OptIn(ExperimentalComposeUiApi::class)
private class FakeClipboard : Clipboard {
    private var entry: ClipEntry? = null
    var blocked = false
    val text get() = (entry?.nativeClipEntry as? Transferable)?.getTransferData(DataFlavor.stringFlavor)

    override val nativeClipboard: NativeClipboard get() = error("Not used")
    override suspend fun getClipEntry(): ClipEntry? = entry
    override suspend fun setClipEntry(clipEntry: ClipEntry?) {
        check(!blocked) { "cannot open system clipboard" }
        entry = clipEntry
    }
}

/**
 * The rules of the backend's `Devices` module (`--auth devices`) in memory: a key and a code that are shown once, a code
 * that works once, and refusals of a revoked device without a `WWW-Authenticate` header. At first one other device is
 * paired; only the newest access token is valid.
 */
private class FakeDeviceServer {
    class Device(val group: String, val name: String) {
        val id = "00000000-0000-0000-0000-${(++created).toString().padStart(12, '0')}"
        val key = "key-$created-".padEnd(43, 'k')
    }

    val devices: MutableList<Device> = CopyOnWriteArrayList(listOf(Device("group", "Old phone")))
    val calls: MutableList<String> = CopyOnWriteArrayList()
    val bodies: MutableList<String> = CopyOnWriteArrayList()

    /** Every code there was; [code] is the valid one. */
    val codes: MutableList<String> = CopyOnWriteArrayList()

    @Volatile var code: String? = null
    @Volatile var openRegistration = false
    @Volatile var limit = 20
    @Volatile var expired = false
    @Volatile var unreadable = false

    /** The code of the error with which the server answers instead of an access token. */
    @Volatile var tokenRefusal: String? = null

    /** The access token names its device, which can be gone already. */
    private var issued = 0
    private var holder: Device? = null

    fun newCode() = "code-${codes.size}-".padEnd(43, 'c').also {
        codes += it
        code = it
    }

    fun join(code: String, name: String) {
        check(code == this.code)
        this.code = null
        devices += Device("group", name)
    }

    /** It makes the open code invalid too. */
    fun remove(device: Device) {
        devices -= device
        code = null
    }

    val engine = MockEngine { request ->
        val path = request.url.encodedPath.removePrefix("/api/v1")
        val token = request.headers[HttpHeaders.Authorization]
        val body = request.body.toByteArray().decodeToString()
        fun field(name: String) = Regex(""""$name":"([^"]*)"""").find(body)?.groupValues?.get(1)
        calls += "${request.method.value} $path${if (token == null) "" else " with token"}"
        bodies += body

        val caller = holder
        val call = "${request.method.value} $path"
        when {
            call == "POST /devices/register" -> register(field("name")!!, field("pairingCode"))
            call == "POST /devices/token" -> {
                val device = devices.find { it.id == field("deviceId") && it.key == field("key") }
                val refusal = tokenRefusal
                when {
                    refusal != null -> problem(if (refusal == "server.error") 500 else 401, refusal)
                    device == null -> problem(401, "devices.invalid_key")
                    else -> {
                        expired = false
                        holder = device
                        json("""{"accessToken":"access-${++issued}","expiresAt":"2030-01-01T00:00:00Z"}""")
                    }
                }
            }
            expired || caller == null || token != "Bearer access-$issued" ->
                respond("", HttpStatusCode.Unauthorized, headersOf(HttpHeaders.WWWAuthenticate, "Bearer"))
            call == "GET /devices" -> json(devices.filter { it.group == caller.group }.joinToString(",", "[", "]") {
                val seen = if (it === caller) "\"2026-03-09T12:00:00.1234567+00:00\"" else "null"
                """{"id":"${it.id}","name":"${it.name}","registeredAt":"2026-03-01T12:00:00+00:00","lastSeenAt":$seen,"isCurrent":${it === caller}}"""
            })
            !path.startsWith("/devices") -> json("{}")
            caller !in devices -> problem(401, "devices.invalid_key")
            call == "POST /devices/pairing-codes" -> json("""{"code":"${newCode()}","expiresAt":"2026-03-09T12:10:00+00:00"}""")
            else -> {
                val device = devices.find { it.id == path.substringAfterLast('/') }
                if (device == null) problem(404, "devices.device.not_found") else respond("", HttpStatusCode.NoContent).also { remove(device) }
            }
        }
    }

    private fun MockRequestHandleScope.register(name: String, usedCode: String?): HttpResponseData {
        when {
            usedCode == null && !openRegistration -> return problem(403, "devices.registration.closed")
            usedCode != null && usedCode != code -> return problem(400, "devices.pairing_code.invalid")
            usedCode != null && devices.size >= limit -> return problem(409, "devices.group.limit_reached")
        }
        val device = Device(if (usedCode == null) "new group" else "group", name).also { devices += it }
        if (usedCode != null) code = null
        val answer = """{"deviceId":"${device.id}","groupId":"${device.group}","key":"${device.key}""""
        return json(if (unreadable) answer else "$answer}")
    }

    private fun MockRequestHandleScope.json(body: String) =
        respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))

    private fun MockRequestHandleScope.problem(status: Int, code: String) = respond(
        """{"status":$status,"code":"$code"}""",
        HttpStatusCode.fromValue(status),
        headersOf(HttpHeaders.ContentType, "application/problem+json"),
    )

    private companion object {
        var created = 0
    }
}
