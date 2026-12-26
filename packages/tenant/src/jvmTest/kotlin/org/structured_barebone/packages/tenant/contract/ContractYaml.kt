package org.structured_barebone.packages.tenant.contract

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

/**
 * Reads the contract files of this repository, which use a small part of YAML: maps, lists, one-line lists, folded texts
 * and plain or quoted values. Anything else fails.
 */
class ContractYaml(text: String) {
    private val lines = text.lines().filter { it.isNotBlank() && !it.trimStart().startsWith("#") }.toMutableList()
    private var next = 0

    fun read(): JsonObject = map(0).also { check(next == lines.size) { "Unexpected: '${lines[next]}'" } }

    private fun indentOf(line: String) = line.length - line.trimStart().length

    private fun isAt(indent: Int) = next < lines.size && indentOf(lines[next]) == indent

    private fun isListAt(indent: Int) = isAt(indent) && lines[next].trimStart().startsWith("- ")

    private fun block(indent: Int): JsonElement = if (isListAt(indent)) list(indent) else map(indent)

    private fun list(indent: Int) = JsonArray(
        buildList {
            while (isListAt(indent)) {
                val item = lines[next].substring(indent + 2)
                if (ENTRY.matches(item)) {
                    lines[next] = " ".repeat(indent + 2) + item
                    add(map(indent + 2))
                } else {
                    add(value(item))
                    next++
                }
            }
        },
    )

    private fun map(indent: Int): JsonObject = buildJsonObject {
        while (isAt(indent) && !isListAt(indent)) {
            val (key, value) = checkNotNull(ENTRY.matchEntire(lines[next].trim())) { "Unexpected: '${lines[next]}'" }.destructured
            next++
            put(key.trim('\''), if (value.isEmpty() || value == ">-") nested(indent, folded = value.isNotEmpty()) else value(value))
        }
    }

    private fun nested(parent: Int, folded: Boolean): JsonElement {
        if (next >= lines.size || indentOf(lines[next]) <= parent) return JsonNull
        if (!folded) return block(indentOf(lines[next]))
        val text = lines.drop(next).takeWhile { indentOf(it) > parent }
        next += text.size
        return JsonPrimitive(text.joinToString(" ") { it.trim() })
    }

    private fun value(text: String): JsonElement = when {
        text.startsWith("[") -> JsonArray(text.removeSurrounding("[", "]").split(",").filter { it.isNotBlank() }.map { value(it.trim()) })
        text.startsWith("'") -> JsonPrimitive(text.removeSurrounding("'"))
        text.first() in "{&*|>\"" -> error("Not supported: '$text'")
        text == "true" || text == "false" -> JsonPrimitive(text.toBoolean())
        else -> JsonPrimitive(text.toLongOrNull() ?: return JsonPrimitive(text))
    }

    private companion object {
        val ENTRY = Regex("""('[^']+'|[^\s':][^:]*):(?: +(.*))?""")
    }
}
