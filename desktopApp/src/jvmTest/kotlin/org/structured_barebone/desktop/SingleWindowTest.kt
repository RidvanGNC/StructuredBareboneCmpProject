package org.structured_barebone.desktop

// setup:if template
import com.russhwolf.settings.PreferencesSettings
import org.structured_barebone.data.implementation.DesktopIdentity
import org.structured_barebone.data.implementation.DesktopStorage
import org.structured_barebone.data.implementation.InMemoryPreferences
// setup:end
import java.io.File
import java.nio.file.Files
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Every start is a process of its own ([main] in `SingleWindowProcess.kt`), because the lock is one between processes. */
class SingleWindowTest {
    // Short names: a socket file has room for about 100 characters, and the temporary folder of macOS takes half of them.
    private val root: File = Files.createTempDirectory("one").toFile()
    private val classpath = File(root, "classpath").apply {
        writeText("-cp \"${System.getProperty("java.class.path").replace('\\', '/')}\"")
    }
    private val started = mutableListOf<Process>()

    private inner class App(id: String, window: Window, waitMillis: Long, link: String?) {
        private val lines = LinkedBlockingQueue<String>()
        val process: Process = ProcessBuilder(
            listOf(File(System.getProperty("java.home"), "bin/java").path, "@${classpath.path}", "org.structured_barebone.desktop.SingleWindowProcessKt") +
                listOfNotNull(directory(id).path, "$waitMillis", "$window", link),
        ).redirectError(ProcessBuilder.Redirect.INHERIT).start()

        init {
            started += process
            thread(isDaemon = true) { process.inputStream.bufferedReader().forEachLine(lines::add) }
        }

        fun next(): String? = lines.poll(30, TimeUnit.SECONDS)

        fun ends() = process.waitFor(30, TimeUnit.SECONDS)
    }

    private fun directory(id: String) = File(root, id)

    private fun start(window: Window = Window.ANSWERS, id: String = ID, waitMillis: Long = 20_000, link: String? = null) =
        App(id, window, waitMillis, link)

    /** The first process, once its window can be reached. */
    private fun open(window: Window = Window.ANSWERS, id: String = ID) = start(window, id).also {
        assertEquals("OPEN_WINDOW", it.next())
        assertEquals("listens", it.next())
    }

    @AfterTest
    fun cleanUp() {
        started.forEach { it.destroyForcibly().waitFor() }
        root.deleteRecursively()
    }

    @Test
    fun a_second_start_asks_for_the_open_window_and_ends() {
        val first = open()

        val second = start()
        assertEquals("HANDED_OVER", second.next())
        assertTrue(second.ends())
        assertEquals("asked: null", first.next())

        val third = start(link = "exampleapp://notes/7")
        assertEquals("HANDED_OVER", third.next())
        assertTrue(third.ends())
        assertEquals("asked: exampleapp://notes/7", first.next())
        assertTrue(first.process.isAlive)
    }

    @Test
    fun of_many_starts_at_the_same_moment_one_opens_the_window() {
        val results = List(5) { start(Window.OPENS_SLOWLY) }.map { it.next() }

        assertEquals(mapOf<String?, Int>("OPEN_WINDOW" to 1, "HANDED_OVER" to 4), results.groupingBy { it }.eachCount())
    }

    @Test
    fun a_crashed_process_does_not_block_the_next_start() {
        open().process.destroyForcibly().waitFor()
        assertTrue(File(directory(ID), "links.sock").exists(), "The crash left nothing over; the test proves nothing")

        open()
    }

    @Test
    fun two_products_are_open_side_by_side() {
        val template = open()
        val brand = open(id = "com.example.brand")

        assertTrue(template.process.isAlive && brand.process.isAlive)
        assertEquals("HANDED_OVER", start(id = "com.example.brand").next())
        assertEquals("asked: null", brand.next())
    }

    @Test
    fun a_window_that_does_not_react_is_reported_and_no_second_one_opens() {
        val first = open(Window.HANGS)

        val second = start(waitMillis = 1_500)

        assertEquals("NO_ANSWER", second.next())
        assertTrue(second.ends())
        assertTrue(first.process.isAlive)
    }

    @Test
    fun a_start_that_meets_a_closing_window_opens_the_next_one_with_its_link() {
        val first = open(Window.CLOSES)

        val second = start(link = "exampleapp://notes/7")

        assertEquals("OPEN_WINDOW", second.next())
        assertFalse(first.process.isAlive, "Two processes used the same data")
    }

    // setup:if template
    @Test
    fun the_lock_leaves_the_old_data_to_the_first_start() {
        val preferences = InMemoryPreferences()
        PreferencesSettings(preferences.node("org/structured_barebone/app")).putString("language", "tr")
        File(root, "StructuredBarebone").mkdirs()
        File(root, "StructuredBarebone/session.bin").writeText("old")

        assertEquals(Start.OPEN_WINDOW, SingleWindow(directory(ID), LinkHandover(directory(ID))).start(null))
        assertFalse(directory(ID).exists(), "The storage takes the old folder only when there is no new one")
        val storage = DesktopStorage(DesktopIdentity(ID, adoptsLegacyData = true), root, preferences)

        assertEquals("tr", storage.settings.getStringOrNull("language"))
        assertEquals("old", File(directory(ID), "session.bin").readText())
    }

    // setup:end
    private companion object {
        const val ID = "com.example.app"
    }
}
