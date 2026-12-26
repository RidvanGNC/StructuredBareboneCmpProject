package org.structured_barebone.packages.images

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.DpRect
import coil3.request.ErrorResult
import coil3.request.SuccessResult
import coil3.toBitmap
import io.ktor.client.HttpClient
import kotlinx.coroutines.runBlocking
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.koin.dsl.onClose
import org.structured_barebone.data.client.AccountSessionMethod
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.data.client.HttpClientOptions
import org.structured_barebone.data.client.InMemoryTokenProvider
import org.structured_barebone.data.client.SessionHeader
import org.structured_barebone.data.client.createHttpClient
import org.structured_barebone.data.implementation.DesktopIdentity
import org.structured_barebone.theme.AppTheme
import org.structured_barebone.theme.IconSize
import org.structured_barebone.theme.LocalReduceMotion
import org.structured_barebone.ui.ListRow
import org.structured_barebone.ui.RowDivider
import org.structured_barebone.ui.ScreenBody
import org.structured_barebone.ui.SectionCard
import java.awt.Color
import java.io.File
import java.nio.ByteBuffer
import java.nio.file.Files
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.zip.CRC32
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The real loader with the HTTP client, the decoder and the disk cache of the desktop app, against servers on this computer. */
@OptIn(ExperimentalTestApi::class)
class RemoteImageTest {
    private val originalLocale = Locale.getDefault()
    private val caches: File = Files.createTempDirectory("images-test").toFile()
    private val backend = ImageServer { image(Color.RED) }
    private val storage = ImageServer { image(Color.BLUE) }
    private val tokens = InMemoryTokenProvider("access", "refresh")
    private val config = AppConfig(backend.url)

    /** What `:packages:tenant` adds to the requests, and nothing without it. */
    private val tenant = object : SessionHeader {
        var id: String? = null
        override val name = "X-Tenant-Id"
        override fun valueFor(sessionId: Long) = id
    }
    private val client = createHttpClient(
        HttpClientOptions(tokens, config.apiBaseUrl, AccountSessionMethod(config), maxRetries = 0, sessionHeaders = listOf(tenant)),
    )
    private lateinit var images: RemoteImages

    @BeforeTest
    fun setUp() {
        Locale.setDefault(Locale.ENGLISH)
        images = open("com.example.first")
        startKoin {
            modules(
                module {
                    single<HttpClient> { client }
                    single { images } onClose { it?.close() }
                },
            )
        }
    }

    @AfterTest
    fun tearDown() {
        stopKoin()
        images.close()
        client.close()
        backend.close()
        storage.close()
        caches.deleteRecursively()
        Locale.setDefault(originalLocale)
    }

    private fun open(applicationId: String) =
        RemoteImages(desktopPlatform(DesktopIdentity(applicationId), caches), client, config, tokens, listOf(tenant))

    private fun load(address: ImageAddress, from: RemoteImages = images, size: Int = 40) = runBlocking {
        from.loader.execute(from.request(address, fade = false).newBuilder().size(size).build())
    }

    private fun DesktopComposeUiTest.show(content: @Composable () -> Unit) = setContent {
        AppTheme { CompositionLocalProvider(LocalReduceMotion provides true) { content() } }
    }

    /** For review. */
    private fun DesktopComposeUiTest.shot(name: String) {
        val file = File("build/ui-shots/$name.png").also { it.parentFile.mkdirs() }
        ImageIO.write(onRoot().captureToImage().toAwtImage(), "png", file)
    }

    private fun DesktopComposeUiTest.centerColor(description: String): Color {
        val pixels = onNodeWithContentDescription(description, useUnmergedTree = true).captureToImage().toPixelMap()
        return Color(pixels[pixels.width / 2, pixels.height / 2].toArgb())
    }

    private fun DesktopComposeUiTest.waitForColor(description: String, color: Color) =
        waitUntil(timeoutMillis = 10_000) { centerColor(description) == color }

    private fun DesktopComposeUiTest.waitForError(description: String) = waitUntil(timeoutMillis = 10_000) {
        onAllNodesWithContentDescription(description).fetchSemanticsNodes()
            .any { it.config.getOrNull(SemanticsProperties.StateDescription) == "Image not available" }
    }

    /** All bytes in the cache folder, as text. */
    private fun storedText(): String =
        caches.walkTopDown().filter { it.isFile && it.length() > 0 && it.extension != "lock" }
            .joinToString("\n") { it.name + "\n" + it.readBytes().decodeToString() }

    @Test
    fun nothing_moves_between_the_placeholder_the_image_and_the_error() = runDesktopComposeUiTest(width = 400, height = 700) {
        val release = CountDownLatch(1)
        storage.answer = { request ->
            release.await(10, TimeUnit.SECONDS)
            if (request.path == "/good") image(Color.BLUE, width = 300, height = 700) else Answer(status = 500)
        }
        show {
            ScreenBody {
                RemoteImage(ImageAddress(storage.url + "/good"), "Good", Modifier.fillMaxWidth(), aspectRatio = 2f)
                Text("Between")
                RemoteImage(ImageAddress(storage.url + "/bad"), "Bad", Modifier.fillMaxWidth(), aspectRatio = 4f)
                RemoteImage(null, "None", Modifier.size(IconSize.avatar))
                Text("Below")
            }
        }
        fun bounds(): List<DpRect> = listOf("Good", "Bad", "None").map { onNodeWithContentDescription(it).getUnclippedBoundsInRoot() } +
            listOf("Between", "Below").map { onNodeWithText(it).getUnclippedBoundsInRoot() }
        waitUntil(timeoutMillis = 10_000) { storage.requests.size == 2 }
        val loading = bounds()
        shot("images-loading")
        assertEquals(2f, (loading[0].right - loading[0].left) / (loading[0].bottom - loading[0].top), absoluteTolerance = 0.02f)

        release.countDown()
        waitForColor("Good", Color.BLUE)
        waitForError("Bad")
        waitForIdle()
        shot("images-loaded")

        assertEquals(loading, bounds())
    }

    @Test
    fun the_token_goes_to_the_own_backend_and_to_nobody_else() {
        backend.answer = { if (it.path == "/redirect") Answer(302, headers = mapOf("Location" to storage.url + "/b?sig=1")) else image(Color.RED) }

        listOf(backend.url + "/a", backend.url + "/redirect", storage.url + "/c").forEach { assertIs<SuccessResult>(load(ImageAddress(it))) }

        assertEquals(listOf("Bearer access", "Bearer access"), backend.requests.map { it.header("Authorization") })
        assertEquals(listOf("/b", "/c"), storage.requests.map { it.path })
        storage.requests.forEach { request ->
            listOf("Authorization", "X-Client-Version", "Cookie", "Referer").forEach { assertNull(request.header(it), it) }
        }
    }

    @Test
    fun an_image_with_a_key_is_loaded_once_whatever_its_signature() {
        load(ImageAddress(storage.url + "/file?X-Amz-Signature=secret-one", key = "file-1"))
        images.loader.memoryCache?.clear()
        load(ImageAddress(storage.url + "/file?X-Amz-Signature=secret-two", key = "file-1"))

        assertEquals(1, storage.requests.size)
        assertTrue(storedText().isNotEmpty())
        assertFalse("secret" in storedText())
    }

    @Test
    fun an_address_with_a_query_and_no_key_stays_in_memory() {
        val address = ImageAddress(storage.url + "/file?X-Amz-Signature=secret")
        repeat(2) { load(address) }
        assertEquals(1, storage.requests.size)

        images.loader.memoryCache?.clear()
        load(address)
        assertEquals(2, storage.requests.size)
        assertFalse(caches.walkTopDown().any { it.extension == "1" }, "an image was stored")
    }

    @Test
    fun only_complete_images_are_stored() {
        var answer = Answer(status = 404)
        storage.answer = { answer }
        val address = ImageAddress(storage.url + "/file", key = "file-1")

        assertIs<ErrorResult>(load(address))
        answer = image(Color.BLUE)
        assertIs<SuccessResult>(load(address))

        runBlocking { images.clear() }
        answer = Answer(body = png(Color.BLUE), missingBytes = 100)
        assertIs<ErrorResult>(load(address), "a download that broke off")
        answer = image(Color.BLUE)
        assertIs<SuccessResult>(load(address))

        storage.answer = { Answer(body = png(Color.BLUE), headers = mapOf("Content-Type" to "image/png", "Cache-Control" to "private, no-store")) }
        val private = ImageAddress(storage.url + "/private", key = "file-2")
        repeat(2) {
            images.loader.memoryCache?.clear()
            assertIs<SuccessResult>(load(private))
        }
        assertEquals(2, storage.requests.count { it.path == "/private" })
    }

    @Test
    fun an_answer_that_is_no_image_does_not_hide_the_image_for_good() {
        var answer = Answer(body = "<html>Sign in to this network</html>".encodeToByteArray(), headers = mapOf("Content-Type" to "text/html"))
        storage.answer = { answer }
        val address = ImageAddress(storage.url + "/file", key = "file-1")

        assertIs<ErrorResult>(load(address))
        answer = image(Color.BLUE)

        assertIs<SuccessResult>(load(address))
    }

    @Test
    fun the_images_of_a_user_are_gone_when_the_session_ends() {
        val avatar = ImageAddress(backend.url + "/me/avatar", key = "avatar")
        load(avatar)
        assertTrue(caches.walkTopDown().any { it.extension == "1" })

        runBlocking { tokens.clear() }
        runBlocking { imagesFeature.module.onSessionEnded() }

        assertFalse(caches.walkTopDown().any { it.extension == "1" }, "an image is still on the disk")
        assertEquals(0L, images.loader.memoryCache?.size)
        runBlocking { tokens.save("access-b", "refresh-b") }
        load(avatar)
        assertEquals(listOf("Bearer access", "Bearer access-b"), backend.requests.map { it.header("Authorization") })
    }

    @Test
    fun the_next_user_does_not_get_an_image_that_could_not_be_deleted() {
        val avatar = ImageAddress(backend.url + "/me/avatar", key = "avatar")
        load(avatar)

        // The app was killed: no hook ran, the files are still there.
        runBlocking { tokens.clear(); tokens.save("access-b", "refresh-b") }
        load(avatar)

        assertEquals(2, backend.requests.size)
    }

    @Test
    fun another_tenant_with_the_same_ids_does_not_get_the_images_of_the_one_before() {
        backend.answer = { image(if (it.header("X-Tenant-Id") == "a") Color.RED else Color.BLUE) }
        val logo = ImageAddress(backend.url + "/files/1", key = "1")
        fun center() = assertIs<SuccessResult>(load(logo)).image.let { Color(it.toBitmap().getColor(it.width / 2, it.height / 2)) }

        assertEquals(
            listOf(Color.RED, Color.BLUE, Color.RED),
            listOf("a", "b", "a").map { tenant.id = it; center() },
        )
        assertEquals(listOf("a", "b"), backend.requests.map { it.header("X-Tenant-Id") }, "the image of a is still in the cache")
    }

    @Test
    fun a_download_that_outlives_its_session_is_not_stored() {
        backend.answer = {
            runBlocking { tokens.clear() }
            image(Color.RED)
        }
        load(ImageAddress(backend.url + "/late", key = "late"))

        assertFalse(caches.walkTopDown().any { it.extension == "1" }, "an image was stored")
    }

    @Test
    fun a_download_that_is_running_when_the_session_ends_leaves_nothing_behind() {
        fun stored(part: String) = caches.walkTopDown().any { it.isFile && part in it.name }
        var wasBeingStored = false
        val endSession = {
            val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
            while (!stored(".1.tmp") && System.nanoTime() < end) Thread.sleep(5)
            wasBeingStored = stored(".1.tmp")
            runBlocking { tokens.clear(); images.clear() }
        }
        // The loader asks once more when its file is taken away.
        backend.answer = { Answer(body = png(Color.RED), midway = { if (tokens.isLoggedIn) endSession() }) }
        load(ImageAddress(backend.url + "/late", key = "late"))

        assertTrue(wasBeingStored)
        assertFalse(stored(".1"), "an image was stored")
    }

    @Test
    fun two_products_and_two_windows_do_not_share_a_folder() {
        open("com.example.second").use { second ->
            load(ImageAddress(storage.url + "/file", key = "file-1"))
            load(ImageAddress(storage.url + "/file", key = "file-1"), from = second)
            assertEquals(2, storage.requests.size)
            assertEquals(setOf("com.example.first", "com.example.second"), caches.list().orEmpty().toSet())
        }
        // The same product again while it is open: it works, without the disk.
        open("com.example.first").use { again ->
            assertNull(again.loader.diskCache)
            assertIs<SuccessResult>(load(ImageAddress(storage.url + "/other"), from = again))
        }
    }

    @Test
    fun an_image_is_decoded_to_the_size_it_is_shown_in() {
        storage.answer = { image(Color.BLUE, width = 2_000, height = 1_000) }

        val result = assertIs<SuccessResult>(load(ImageAddress(storage.url + "/large"), size = 100))

        assertTrue(result.image.width <= 200 && result.image.height <= 100, "${result.image.width} x ${result.image.height}")
    }

    @Test
    fun a_small_version_in_memory_does_not_stand_in_for_a_large_one() {
        storage.answer = { image(Color.BLUE, width = 2_000, height = 2_000) }
        val address = ImageAddress(storage.url + "/file?sig=1", key = "file-1")

        load(address, size = 40)
        val large = assertIs<SuccessResult>(load(address, size = 1_000))

        assertEquals(1_000, large.image.width)
        assertEquals(1, storage.requests.size)
    }

    @Test
    fun a_photo_taken_with_a_turned_camera_is_upright() {
        storage.answer = { Answer(body = turnedJpeg(width = 40, height = 20)) }

        val result = assertIs<SuccessResult>(load(ImageAddress(storage.url + "/photo")))

        assertEquals(20 to 40, result.image.width to result.image.height)
    }

    @Test
    fun an_image_with_huge_dimensions_is_refused() {
        val huge = png(Color.BLUE, width = 10, height = 10)
        // The header names 60000 x 60000 pixels; its checksum has to fit.
        ByteBuffer.wrap(huge).putInt(16, 60_000).putInt(20, 60_000)
            .putInt(29, CRC32().apply { update(huge, 12, 17) }.value.toInt())
        storage.answer = { Answer(body = huge) }

        val result = assertIs<ErrorResult>(load(ImageAddress(storage.url + "/huge")))

        assertContains(result.throwable.message.orEmpty(), "3600000000 pixels")
    }

    @Test
    fun an_expired_address_is_renewed_once_and_not_in_a_loop() = runDesktopComposeUiTest {
        storage.answer = { if (it.query == "sig=valid") image(Color.BLUE) else Answer(status = 403) }
        var renewals = 0
        show {
            Column {
                RemoteImage(ImageAddress(storage.url + "/a?sig=old", "a") { storage.url + "/a?sig=valid" }, "Renewed", Modifier.size(IconSize.avatar))
                RemoteImage(ImageAddress(storage.url + "/b?sig=old", "b") { renewals++; storage.url + "/b?sig=old2" }, "Refused", Modifier.size(IconSize.avatar))
            }
        }

        waitForColor("Renewed", Color.BLUE)
        waitForError("Refused")
        mainClock.advanceTimeBy(5_000)
        waitForIdle()

        assertEquals(1, renewals)
        assertEquals(4, storage.requests.size)
    }

    @Test
    fun a_new_signature_does_not_load_a_shown_image_again_but_gives_a_failed_one_another_try() = runDesktopComposeUiTest {
        storage.answer = { if (it.path == "/good" || it.query == "sig=2") image(Color.BLUE) else Answer(status = 403) }
        var signature by mutableStateOf(1)
        show {
            Column {
                RemoteImage(ImageAddress(storage.url + "/good?sig=$signature", "good"), "Good", Modifier.size(IconSize.avatar))
                RemoteImage(ImageAddress(storage.url + "/bad?sig=$signature", "bad"), "Bad", Modifier.size(IconSize.avatar))
            }
        }
        waitForColor("Good", Color.BLUE)
        waitForError("Bad")

        signature = 2
        waitForColor("Bad", Color.BLUE)

        assertEquals(1, storage.requests.count { it.path == "/good" })
        assertEquals(2, storage.requests.count { it.path == "/bad" })
    }

    @Test
    fun a_new_signature_that_arrives_while_the_old_one_is_being_refused_is_tried() = runDesktopComposeUiTest {
        val release = CountDownLatch(1)
        storage.answer = {
            if (it.query == "sig=2") image(Color.BLUE)
            else {
                release.await(10, TimeUnit.SECONDS)
                Answer(status = 403)
            }
        }
        var signature by mutableStateOf(1)
        show { RemoteImage(ImageAddress(storage.url + "/a?sig=$signature", "a"), "Photo", Modifier.size(IconSize.avatar)) }
        waitUntil(timeoutMillis = 10_000) { storage.requests.size == 1 }

        signature = 2
        waitForIdle()
        release.countDown()

        waitForColor("Photo", Color.BLUE)
    }

    @Test
    fun a_tap_on_the_error_loads_the_image_again() = runDesktopComposeUiTest {
        var status = 500
        storage.answer = { if (status == 200) image(Color.BLUE) else Answer(status) }
        show { RemoteImage(ImageAddress(storage.url + "/a"), "Photo", Modifier.size(IconSize.avatar), retryOnTap = true) }
        waitForError("Photo")

        status = 200
        onNodeWithContentDescription("Photo").performClick()

        waitForColor("Photo", Color.BLUE)
    }

    @Test
    fun a_failed_decoration_that_can_be_loaded_again_is_a_button_with_a_name() = runDesktopComposeUiTest {
        storage.answer = { Answer(status = 500) }
        show { RemoteImage(ImageAddress(storage.url + "/a"), null, Modifier.size(IconSize.avatar), retryOnTap = true) }
        waitForError("Image not available")

        val config = onNodeWithContentDescription("Image not available").fetchSemanticsNode().config
        assertEquals(Role.Button, config.getOrNull(SemanticsProperties.Role))
    }

    @Test
    fun a_decorative_image_is_silent_for_screen_readers() = runDesktopComposeUiTest {
        show { RemoteImage(null, contentDescription = null, modifier = Modifier.size(IconSize.avatar).testTag("decoration")) }

        val config = onNodeWithTag("decoration").fetchSemanticsNode().config
        assertNull(config.getOrNull(SemanticsProperties.ContentDescription))
        assertNull(config.getOrNull(SemanticsProperties.StateDescription))
        assertNull(config.getOrNull(SemanticsProperties.Role))
    }

    @Test
    fun an_image_fits_into_a_list_row() = runDesktopComposeUiTest(width = 400, height = 300) {
        show {
            ScreenBody {
                SectionCard {
                    listOf(ImageAddress(storage.url + "/1"), null).forEachIndexed { index, address ->
                        if (index > 0) RowDivider()
                        ListRow(
                            title = "Row $index",
                            subtitle = "Subtitle",
                            leading = { RemoteImage(address, contentDescription = "Photo $index", Modifier.size(IconSize.avatar)) },
                            onClick = {},
                        )
                    }
                }
            }
        }
        waitForColor("Photo 0", Color.BLUE)
        shot("images-row")
        assertNotEquals(Color.BLUE, centerColor("Photo 1"))
    }
}
