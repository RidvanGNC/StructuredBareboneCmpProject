package org.structured_barebone.tools.ci

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.io.File

/** Outcome of a run; [recorded] is the value the shared reminder compares, so it must not change on its own. */
enum class Outcome(val recorded: String, val exitCode: Int) {
    READY("hazir", 0),
    UP_TO_DATE("guncel", 0),
    RED("kirmizi", 1),
    ERROR("hata", 2),
}

/**
 * The state file and project list shared with the weekly reminder on this machine. One reminder serves several repositories, so the
 * file names and the (Turkish) field names are a contract between them (tools/ci/README.md, "Reminder").
 */
class MaintenanceRecord(private val dir: File = defaultDir()) {
    private val file = File(dir, "$PROJECT.json")
    private val list = File(dir, "projeler.json")
    val lockFile = File(dir, "$PROJECT.lock")
    val reminderInstalled: Boolean get() = File(dir, "hatirlatici.ps1").isFile

    init {
        dir.mkdirs()
    }

    fun read(): JsonObject? = file.takeIf { it.isFile }?.let {
        try {
            Json.parseToJsonElement(it.readText()).jsonObject
        } catch (e: IllegalArgumentException) {
            System.err.println("maintenance: warning: unreadable record ignored: $it")
            null
        }
    }

    /** A failed run keeps the last success date, so the reminder keeps asking. */
    fun save(outcome: Outcome, now: String, commit: String?, branch: String?, report: File) = write(file, buildJsonObject {
        put("proje", PROJECT)
        put("sonKosu", now)
        put("sonBasarili", if (outcome.exitCode == 0) now else read()?.text("sonBasarili"))
        put("sonuc", outcome.recorded)
        put("commit", commit)
        put("dal", branch.takeIf { commit != null })
        put("rapor", report.path)
        put("gonderildi", null as String?)
    })

    fun update(vararg fields: Pair<String, String>) =
        write(file, JsonObject(read().orEmpty() + fields.associate { it.first to JsonPrimitive(it.second) }))

    /** Adds or replaces this repository in the reminder's list; other entries stay as they are. */
    fun register(root: File, command: String, days: Int) {
        val others = if (list.isFile) {
            // Windows PowerShell may write a byte order mark, and a single entry as an object instead of an array.
            when (val json = Json.parseToJsonElement(list.readText().removePrefix("\uFEFF"))) {
                is JsonObject -> listOf(json)
                else -> json.jsonArray
            }.filter { it.jsonObject.text("ad") != PROJECT }
        } else emptyList()
        write(list, JsonArray(others + buildJsonObject {
            put("ad", PROJECT)
            put("klasor", root.path)
            put("komut", command)
            put("gun", days)
        }))
    }

    private fun write(target: File, json: kotlinx.serialization.json.JsonElement) = target.writeText(pretty.encodeToString(kotlinx.serialization.json.JsonElement.serializer(), json) + "\n")

    companion object {
        const val PROJECT = "cmp-base"
        private val pretty = Json { prettyPrint = true }

        /** `BAKIM_DIZIN` moves the folder for a trial run; the reminder reads the same variable. */
        private fun defaultDir() = System.getenv("BAKIM_DIZIN")?.takeIf { it.isNotBlank() }?.let(::File) ?: File(System.getProperty("user.home"), ".bakim")
    }
}
