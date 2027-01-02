package org.structured_barebone.tools.setup.product

/** The pixels of `docs/images/logo.svg`, the one source of the logo, as lines for a terminal: a character holds two pixels. */
class Logo(svg: String) {
    private val pixels: Map<Pair<Int, Int>, String> = buildMap {
        PATH.findAll(svg).forEach { path ->
            val (color, runs) = path.destructured
            val rgb = color.chunked(2).joinToString(";") { it.toInt(16).toString() }
            RUN.findAll(runs).forEach { run ->
                val (x, y, length) = run.destructured.toList().map { it.toInt() }
                repeat(length) { put(x + it to y, rgb) }
            }
        }
    }
    val width = (pixels.keys.maxOfOrNull { it.first } ?: -1) + 1
    val height = ((pixels.keys.maxOfOrNull { it.second } ?: -1) + 2) / 2

    fun lines(): List<String> = (0 until height).map { row ->
        (0 until width).joinToString("", postfix = "$ESC[0m") { x ->
            val top = pixels[x to 2 * row]
            val bottom = pixels[x to 2 * row + 1]
            when {
                top == null && bottom == null -> "$ESC[0m "
                bottom == null -> "$ESC[0;38;2;${top}m▀"
                top == null -> "$ESC[0;38;2;${bottom}m▄"
                else -> "$ESC[38;2;$top;48;2;${bottom}m▀"
            }
        }
    }

    private companion object {
        const val ESC = "\u001B"
        val PATH = Regex("""<path fill="#([0-9a-f]{6})" d="([^"]+)"/>""")
        val RUN = Regex("""M(\d+) (\d+)h(\d+)""")
    }
}
