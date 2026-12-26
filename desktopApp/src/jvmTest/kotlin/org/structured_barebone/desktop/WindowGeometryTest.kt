package org.structured_barebone.desktop

import java.awt.Dimension
import java.awt.Rectangle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class WindowGeometryTest {
    private val primary = Rectangle(0, 0, 1920, 1040)
    private val right = Rectangle(1920, 0, 2560, 1400)
    private val left = Rectangle(-1280, 0, 1280, 1024)
    private val start = Dimension(1280, 800)
    private val min = Dimension(360, 480)

    private fun open(saved: Rectangle?, vararg screens: Rectangle) = openingBounds(saved, screens.toList(), start, min)

    @Test
    fun the_first_start_uses_the_start_size_centred_on_the_primary_screen() {
        assertEquals(Rectangle(320, 120, 1280, 800), open(null, primary, right))
    }

    @Test
    fun a_task_bar_at_the_top_or_left_moves_the_centre() {
        assertEquals(Rectangle(350, 140, 1280, 800), open(null, Rectangle(60, 40, 1860, 1000)))
    }

    @Test
    fun the_start_size_never_exceeds_the_screen() {
        assertEquals(Rectangle(0, 0, 1024, 720), open(null, Rectangle(0, 0, 1024, 720)))
    }

    @Test
    fun the_last_place_is_kept_on_every_connected_screen() {
        listOf(Rectangle(100, 50, 900, 700), Rectangle(2500, 200, 900, 700), Rectangle(-1200, 10, 900, 700)).forEach {
            assertEquals(it, open(it, primary, right, left))
        }
    }

    @Test
    fun a_window_across_two_screens_keeps_its_size() {
        val across = Rectangle(1000, 100, 2400, 900)

        assertEquals(across, open(across, primary, right))
    }

    @Test
    fun a_place_on_an_unplugged_screen_returns_to_the_centre_with_its_size() {
        assertEquals(Rectangle(510, 170, 900, 700), open(Rectangle(2500, 200, 900, 700), primary))
        assertEquals(Rectangle(510, 170, 900, 700), open(Rectangle(-1200, 10, 900, 700), primary))
    }

    @Test
    fun a_window_whose_title_bar_cannot_be_grabbed_returns_to_the_centre() {
        val centred = Rectangle(510, 170, 900, 700)

        assertEquals(centred, open(Rectangle(100, -400, 900, 700), primary), "title bar above the screen")
        assertEquals(centred, open(Rectangle(100, 1035, 900, 700), primary), "title bar behind the task bar")
        assertEquals(centred, open(Rectangle(-880, 100, 900, 700), primary), "only a sliver at the edge")
        assertEquals(centred, open(Rectangle(-32000, -32000, 900, 700), primary), "place of a minimized window")
    }

    @Test
    fun the_window_never_opens_below_the_minimum() {
        assertEquals(Rectangle(100, 50, 360, 480), open(Rectangle(100, 50, 200, 100), primary))
        assertEquals(Dimension(360, 480), open(null, Rectangle(0, 0, 320, 400)).size)
    }

    @Test
    fun a_saved_size_shrinks_when_the_screen_became_smaller() {
        assertEquals(Rectangle(100, 50, 1920, 1040), open(Rectangle(100, 50, 3000, 1800), primary))
    }

    @Test
    fun sizes_are_written_as_width_x_height() {
        assertEquals(Dimension(1280, 800), parseSize("1280x800"))
        listOf("", "1280", "1280x", "-1x800", "1280x800x2").forEach { assertFailsWith<IllegalArgumentException> { parseSize(it) } }
    }
}
