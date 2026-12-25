package org.structured_barebone.tools.ci

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/** The end of a headless Claude run: its last message and the tool calls the allow list refused. */
data class ClaudeResult(val message: String, val refused: List<String>) {
    companion object {
        /** Reads `--output-format stream-json` lines; anything that is not JSON (a start-up error) counts as the message. */
        fun read(lines: List<String>): ClaudeResult {
            val events = lines.mapNotNull { line -> runCatching { Json.parseToJsonElement(line) as? JsonObject }.getOrNull() }
            val result = events.lastOrNull { it.text("type") == "result" }
                ?: return ClaudeResult(lines.lastOrNull { it.isNotBlank() } ?: "no output", emptyList())
            val refused = result["permission_denials"]?.jsonArray.orEmpty().map { it.jsonObject }.map { denial ->
                val input = denial["tool_input"] as? JsonObject
                "${denial.text("tool_name")}: ${input?.text("command") ?: input?.text("file_path") ?: input?.text("url") ?: input}"
            }
            return ClaudeResult(result.text("result") ?: result.text("subtype") ?: "no message", refused)
        }
    }
}
