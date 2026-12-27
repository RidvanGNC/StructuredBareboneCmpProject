package org.structured_barebone.desktop

import java.io.File
import java.nio.file.Files
import java.util.concurrent.LinkedBlockingQueue
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

class LinkHandoverTest {
    private val directory: File = Files.createTempDirectory("links").toFile()

    /** What a later process does. */
    private fun passOn(link: String?, waitFor: Duration = 5.seconds, to: File = directory) =
        LinkHandover(to).passOn(link, TimeSource.Monotonic.markNow() + waitFor)

    @AfterTest
    fun cleanUp() {
        directory.deleteRecursively()
    }

    @Test
    fun a_later_process_gives_its_link_to_the_first_window() {
        val links = LinkedBlockingQueue<String>()
        assertFalse(passOn("exampleapp://notes/1"), "No window is open")

        LinkHandover(directory).listen { links.add(it ?: "no link") }

        assertTrue(passOn("exampleapp://notes/2"))
        assertTrue(passOn("exampleapp://notes/ü"))
        assertTrue(passOn(null))
        assertEquals(listOf("exampleapp://notes/2", "exampleapp://notes/ü", "no link"), links.toList())
    }

    @Test
    fun only_a_window_that_came_to_the_front_counts() {
        LinkHandover(directory).listen { link ->
            when (link) {
                "closing" -> false
                "failing" -> error("the window failed")
                "hanging" -> Thread.sleep(1_000).let { true }
                else -> true
            }
        }

        assertFalse(passOn("closing"))
        assertFalse(passOn("failing"))
        assertFalse(passOn("hanging", waitFor = 200.milliseconds))
        assertTrue(passOn("next"), "The window can still be reached")
    }

    @Test
    fun a_link_that_is_far_too_long_gets_an_answer_too() {
        LinkHandover(directory).listen { true }

        assertTrue(passOn("exampleapp://" + "a".repeat(30_000)))
    }

    @Test
    fun a_file_left_over_from_a_crash_is_replaced() {
        File(directory, "links.sock").writeText("")
        val links = LinkedBlockingQueue<String>()

        LinkHandover(directory).listen { links.add(it) }

        assertTrue(passOn("exampleapp://notes/1"))
        assertEquals("exampleapp://notes/1", links.poll())
    }

    @Test
    fun a_folder_whose_path_is_too_long_reaches_no_window() {
        val deep = File(directory, "a".repeat(120))

        LinkHandover(deep).listen { true }

        assertFalse(passOn("exampleapp://notes/1", to = deep))
    }
}
