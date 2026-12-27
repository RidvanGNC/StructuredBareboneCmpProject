package org.structured_barebone.tools.setup

/**
 * Parts of a file that belong to something a project may not have. They stand between two comment lines:
 * `setup:if <condition>` and `setup:end`. The condition is a name such as `android` or `account`. See tools/setup/README.md.
 */
object Regions {
    /** What happens to a region: [KEEP] takes only the two comment lines away, [LEAVE] touches nothing. */
    enum class Decision { KEEP, DROP, LEAVE }

    /** Conditions of this repository that are not modules under `packages/`. */
    val RESERVED = setOf("template", "android", "desktop", "ios", "maintenance")

    private val MARKER = Regex("""^\s*(?://|#|<!--)\s*setup:(?:if ([a-z][a-z0-9-]*)|(end))\s*(?:-->)?\s*$""")

    /** A mark that is not written as [MARKER] would otherwise reach the product as text. */
    private val MISPLACED = Regex("""(?://|#|<!--)\s*setup:(?:if|end)\b""")

    fun conditions(text: String): Set<String> =
        text.lineSequence().mapNotNull { MARKER.find(it)?.groupValues?.get(1)?.ifEmpty { null } }.toSet()

    /** @param path names the file in the message when a region is not closed. */
    fun resolve(path: String, text: String, decide: (condition: String) -> Decision): String {
        val open = ArrayDeque<Pair<Int, Decision>>()
        val lines = text.split("\n")
        val kept = lines.filterIndexed { index, line ->
            val marker = MARKER.find(line)
            val dropped = open.any { it.second == Decision.DROP }
            when {
                marker == null -> {
                    if (MISPLACED.containsMatchIn(line)) {
                        throw SetupError("$path:${index + 1}: a mark of the setup tool needs a line of its own: 'setup:if <condition>' or 'setup:end'")
                    }
                    !dropped
                }
                marker.groupValues[2].isEmpty() -> decide(marker.groupValues[1]).let {
                    open.addLast(index + 1 to it)
                    it == Decision.LEAVE && !dropped
                }
                else -> {
                    val closed = open.removeLastOrNull() ?: throw SetupError("$path:${index + 1}: setup:end without setup:if")
                    closed.second == Decision.LEAVE && !dropped
                }
            }
        }
        open.lastOrNull()?.let { throw SetupError("$path:${it.first}: setup:if without setup:end") }
        return kept.joinToString("\n")
    }
}
