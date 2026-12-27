package org.structured_barebone.data.contract

import io.ktor.http.HttpHeaders
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.elementNames
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Reads an OpenAPI document as JSON, such as the extract of the backend's (`contracts/backend/v1.json`), and compares client calls with it. */
class BackendContract(text: String) {
    private val document = Json.parseToJsonElement(text).jsonObject

    /** An operation of the document; its schemas are resolved to field names. */
    inner class Operation(private val definition: JsonObject) {
        /** What is wrong with a request [body]: the backend refuses unknown fields and missing required ones. */
        fun problemsWithRequest(body: String): List<String> {
            val schema = definition["requestBody"]?.jsonObject?.jsonSchema()
                ?: return if (body.isEmpty()) emptyList() else listOf("sends a body the contract does not have")
            val sent = Json.parseToJsonElement(body).jsonObject.keys
            return (sent - schema.properties().keys).map { "sends the unknown field '$it'" } +
                (schema.required() - sent).map { "does not send the required field '$it'" }
        }

        /** What is wrong with the names of the request headers [sent]; only the ones that change the meaning count. */
        fun problemsWithHeaders(sent: Set<String>): List<String> {
            val known = definition["parameters"]?.jsonArray.orEmpty().map { resolve(it.jsonObject) }
                .filter { it.getValue("in").jsonPrimitive.content == "header" }
                .associate { it.getValue("name").jsonPrimitive.content to (it["required"]?.jsonPrimitive?.boolean == true) }
            val meaningful = setOf(HttpHeaders.IfMatch, "Idempotency-Key").intersect(sent)
            return (known.filterValues { it }.keys - sent).map { "does not send the required header '$it'" } +
                (meaningful - known.keys).map { "sends the unknown header '$it'" }
        }

        fun responseHeaders(status: Int): Set<String> =
            responses()[status.toString()]?.jsonObject?.get("headers")?.jsonObject?.keys.orEmpty()

        /** What is wrong with reading the [status] response, or the items of a list, as [descriptor]. */
        fun problemsWithResponse(status: Int, descriptor: SerialDescriptor): List<String> {
            val body = response(status) ?: return listOf("has no $status response")
            val schema = body["items"]?.let { resolve(it.jsonObject) } ?: body
            val names = descriptor.elementNames.toList()
            val always = names.filterIndexed { index, _ -> !descriptor.isElementOptional(index) }.toSet()
            return (names - schema.properties().keys).map { "reads the unknown field '$it' of $status" } +
                (always - schema.required() - (names - schema.properties().keys).toSet())
                    .map { "relies on the optional field '$it' of $status" }
        }

        fun sampleResponse(status: Int): String = response(status)?.let { sample("", it).toString() }.orEmpty()

        fun successStatus(): Int = responses().keys.map { it.toInt() }.first { it in 200..299 }

        private fun responses() = definition.getValue("responses").jsonObject

        private fun response(status: Int): JsonObject? = responses()[status.toString()]?.jsonObject?.jsonSchema()
    }

    fun operation(method: String, path: String): Operation? =
        document.getValue("paths").jsonObject.entries
            .firstOrNull { (template, _) -> Regex(template.replace(Regex("""\{\w+}"""), "[^/]+")).matches(path) }
            ?.value?.jsonObject?.get(method.lowercase())?.jsonObject?.let(::Operation)

    private fun JsonObject.jsonSchema(): JsonObject? =
        get("content")?.jsonObject?.values?.first()?.jsonObject?.getValue("schema")?.jsonObject?.let(::resolve)

    private fun resolve(schema: JsonObject): JsonObject {
        val reference = schema["\$ref"]?.jsonPrimitive?.content ?: return schema
        val (kind, name) = reference.split('/').takeLast(2)
        return resolve(document.getValue("components").jsonObject.getValue(kind).jsonObject.getValue(name).jsonObject)
    }

    private fun JsonObject.parts(): List<JsonObject> =
        listOf(this) + get("allOf")?.jsonArray.orEmpty().flatMap { resolve(it.jsonObject).parts() }

    private fun JsonObject.properties(): Map<String, JsonElement> =
        parts().flatMap { it["properties"]?.jsonObject?.entries.orEmpty() }.associate { it.key to it.value }

    private fun JsonObject.required(): Set<String> =
        parts().flatMap { it["required"]?.jsonArray.orEmpty() }.map { it.jsonPrimitive.content }.toSet()

    /** A value that fits [schema]; a text that is not a time is its own field name, so a test can see where it arrived. */
    private fun sample(name: String, schema: JsonObject): JsonElement {
        schema["enum"]?.let { return it.jsonArray.first() }
        val type = when (val type = schema["type"]) {
            is JsonArray -> type.first { it.jsonPrimitive.content != "null" }.jsonPrimitive.content
            else -> type?.jsonPrimitive?.contentOrNull
        }
        return when (type) {
            "string" -> JsonPrimitive(if (schema["format"]?.jsonPrimitive?.content == "date-time") "2026-03-09T12:00:00.1234567+00:00" else name)
            "integer", "number" -> JsonPrimitive(1)
            "boolean" -> JsonPrimitive(true)
            "array" -> buildJsonArray { add(sample(name, resolve(schema.getValue("items").jsonObject))) }
            else -> buildJsonObject {
                schema.properties().forEach { (key, value) -> put(key, sample(key, resolve(value.jsonObject))) }
            }
        }
    }
}
