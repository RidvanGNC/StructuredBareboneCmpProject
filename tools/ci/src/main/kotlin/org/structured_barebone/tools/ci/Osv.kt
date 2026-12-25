package org.structured_barebone.tools.ci

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.putJsonObject
import java.io.IOException

data class PackageVersion(val ecosystem: String, val name: String, val version: String)

/** Where a resolved dependency ends up. Only [actionable] scopes make a maintenance run look for a fix on their own. */
enum class Scope(val label: String, val actionable: Boolean) {
    SHIPPED("Gradle, shipped", true),
    BUILD("Gradle, build and test tooling", false),
    NPM("npm", true),
    NPM_DEV("npm, dev", true),
}

data class Finding(val scope: Scope, val dependency: PackageVersion, val id: String, val severity: String, val fixedIn: String?)

/** Known vulnerabilities from https://osv.dev (public package names and versions are the only data sent). */
object Osv {
    private const val API = "https://api.osv.dev/v1"
    private const val BATCH = 500

    /** Vulnerability ids per package version; versions without a finding are left out. */
    fun query(packages: Collection<PackageVersion>): Map<PackageVersion, List<String>> {
        val found = mutableMapOf<PackageVersion, MutableList<String>>()
        var pending: List<Pair<PackageVersion, String?>> = packages.distinct().map { it to null }
        while (pending.isNotEmpty()) {
            val next = mutableListOf<Pair<PackageVersion, String?>>()
            for (chunk in pending.chunked(BATCH)) {
                val body = buildJsonObject {
                    putJsonArray("queries") {
                        chunk.forEach { (item, page) ->
                            addJsonObject {
                                putJsonObject("package") { put("ecosystem", item.ecosystem); put("name", item.name) }
                                put("version", item.version)
                                if (page != null) put("page_token", page)
                            }
                        }
                    }
                }
                val results = Json.parseToJsonElement(Http.post("$API/querybatch", body.toString())).jsonObject["results"]?.jsonArray
                if (results?.size != chunk.size) throw IOException("osv.dev: ${results?.size} results for ${chunk.size} queries")
                chunk.zip(results).forEach { (query, result) ->
                    result.jsonObject["vulns"]?.jsonArray?.forEach { found.getOrPut(query.first) { mutableListOf() } += it.jsonObject.text("id")!! }
                    result.jsonObject.text("next_page_token")?.let { next += query.first to it }
                }
            }
            pending = next
        }
        return found
    }

    fun findings(resolved: Map<PackageVersion, Scope>): List<Finding> {
        val hits = query(resolved.keys)
        val details = hits.values.flatten().distinct().parallelMap { id ->
            id to Json.parseToJsonElement(Http.get("$API/vulns/$id") ?: throw IOException("osv.dev: $id not found")).jsonObject
        }.toMap()
        return hits.flatMap { (item, ids) ->
            val seen = mutableSetOf<String>()
            // The same advisory can be listed under several ids (GHSA, CVE): one row each.
            ids.sortedByDescending { it.startsWith("GHSA-") }.filter { id ->
                val names = details.getValue(id)["aliases"]?.jsonArray.orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull } + id
                (names.none { it in seen }).also { seen += names }
            }.map { id ->
                val detail = details.getValue(id)
                val severity = (detail["database_specific"] as? JsonObject)?.text("severity") ?: "UNKNOWN"
                Finding(resolved.getValue(item), item, id, severity, fixedIn(detail, item))
            }
        }.sortedWith(compareBy({ it.scope }, { it.dependency.name }, { it.id }))
    }

    /** The lowest fixed version above the installed one. */
    fun fixedIn(detail: JsonObject, item: PackageVersion): String? {
        val current = Version.parse(item.version) ?: return null
        return detail["affected"]?.jsonArray.orEmpty().map { it.jsonObject }
            .filter { (it["package"] as? JsonObject)?.text("name") == item.name }
            .flatMap { it["ranges"]?.jsonArray.orEmpty() }
            .flatMap { it.jsonObject["events"]?.jsonArray.orEmpty() }
            .mapNotNull { it.jsonObject.text("fixed")?.let(Version::parse) }
            .filter { it > current }.minOrNull()?.text
    }
}

internal fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
