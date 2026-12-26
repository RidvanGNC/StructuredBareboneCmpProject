package org.structured_barebone.desktop

import java.awt.Dimension
import java.awt.Rectangle

/** Parses a size written as `1280x800`. */
fun parseSize(text: String): Dimension {
    val match = requireNotNull(SIZE_PATTERN.matchEntire(text.trim())) { "Not a size like 1280x800: '$text'" }
    return Dimension(match.groupValues[1].toInt(), match.groupValues[2].toInt())
}

/**
 * Where the window opens. The [saved] place is used while the user can still grab the title bar on one of the
 * [screens]; otherwise (first start, unplugged screen, lower resolution) the window is centred on the primary
 * screen. The window never opens smaller than [minSize] and, as long as that allows it, never larger than the
 * space there is.
 *
 * @param screens usable areas (without task bars), the primary screen first.
 */
fun openingBounds(saved: Rectangle?, screens: List<Rectangle>, startSize: Dimension, minSize: Dimension): Rectangle {
    if (saved != null && screens.any { it.showsTitleBarOf(saved) }) {
        return Rectangle(saved.location, saved.size.within(minSize, screens.reduce(Rectangle::union).size))
    }
    val screen = screens.first()
    val size = (saved?.size ?: startSize).within(minSize, screen.size)
    return Rectangle(screen.x + (screen.width - size.width) / 2, screen.y + (screen.height - size.height) / 2, size.width, size.height)
}

private fun Rectangle.showsTitleBarOf(window: Rectangle): Boolean {
    val visible = intersection(Rectangle(window.x, window.y, window.width, TITLE_BAR_HEIGHT))
    return visible.width >= GRAB_WIDTH && visible.height >= TITLE_BAR_HEIGHT / 2
}

private fun Dimension.within(min: Dimension, max: Dimension) = Dimension(
    width.coerceAtMost(max.width).coerceAtLeast(min.width),
    height.coerceAtMost(max.height).coerceAtLeast(min.height),
)

private val SIZE_PATTERN = Regex("""(\d{1,5})x(\d{1,5})""")
private const val TITLE_BAR_HEIGHT = 32
private const val GRAB_WIDTH = 100
