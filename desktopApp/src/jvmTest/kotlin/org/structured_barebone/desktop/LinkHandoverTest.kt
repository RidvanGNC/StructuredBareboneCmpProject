package org.structured_barebone.desktop

import java.io.File
import java.nio.file.Files
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LinkHandoverTest {
    private val directory: File = Files.createTempDirectory("links").toFile()

    @AfterTest
    fun cleanUp() {
        directory.deleteRecursively()
    }

    @Test
    fun a_later_process_gives_its_link_to_the_first_window() {
        val first = LinkedBlockingQueue<String>()
        val second = LinkedBlockingQueue<String>()
        assertFalse(LinkHandover(directory).passOn("exampleapp://notes/1"), "No window is open")

        LinkHandover(directory).listen(first::add)
        // A second window does not take the place of the first one.
        LinkHandover(directory).listen(second::add)

        assertTrue(LinkHandover(directory).passOn("exampleapp://notes/2"))
        assertTrue(LinkHandover(directory).passOn("exampleapp://notes/ü"))
        assertEquals("exampleapp://notes/2", first.poll(5, TimeUnit.SECONDS))
        assertEquals("exampleapp://notes/ü", first.poll(5, TimeUnit.SECONDS))
        assertNull(second.poll())
    }

    @Test
    fun a_file_left_over_from_a_crash_is_replaced() {
        File(directory, "links.sock").writeText("")
        val links = LinkedBlockingQueue<String>()

        LinkHandover(directory).listen(links::add)

        assertTrue(LinkHandover(directory).passOn("exampleapp://notes/1"))
        assertEquals("exampleapp://notes/1", links.poll(5, TimeUnit.SECONDS))
    }

    @Test
    fun a_folder_whose_path_is_too_long_leaves_the_link_to_the_new_process() {
        val deep = File(directory, "a".repeat(120))

        LinkHandover(deep).listen { }

        assertFalse(LinkHandover(deep).passOn("exampleapp://notes/1"))
    }
}
