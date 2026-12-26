package org.structured_barebone.tools.ci

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class MaintenanceFilesTest {
    private val dir = createTempDirectory("maintenance-test").toFile()
    private val record = MaintenanceRecord(dir)

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test
    fun onlyASuccessfulRunMovesTheReminderDate() {
        record.save(Outcome.READY, "2026-12-01T00:00:00Z", "abc", "maintenance/2026-12-01", File("r.md"))
        record.save(Outcome.RED, "2026-12-08T00:00:00Z", null, "maintenance/2026-12-08", File("r.md"))
        val json = assertNotNull(record.read())
        assertEquals(listOf("2026-12-08T00:00:00Z", "2026-12-01T00:00:00Z", "kirmizi"), listOf("sonKosu", "sonBasarili", "sonuc").map { json.text(it) })
        assertNull(json.text("dal"))
        record.update("gonderildi" to "2026-12-09T00:00:00Z")
        assertEquals("kirmizi", record.read()?.text("sonuc"))
    }

    @Test
    fun registeringKeepsOtherProjectsAndReplacesItsOwnEntry() {
        val list = File(dir, "projeler.json")
        list.writeText("\uFEFF{ \"ad\": \"other\", \"klasor\": \"D:\\\\x\", \"komut\": \"run\", \"gun\": 7 }")
        record.register(File("a"), "first", 7)
        record.register(File("b"), "second", 14)
        val entries = Json.parseToJsonElement(list.readText()).jsonArray.map { it.jsonObject }
        assertEquals(listOf("other" to "run", MaintenanceRecord.PROJECT to "second"), entries.map { it.text("ad") to it.text("komut") })
    }

    @Test
    fun theReportSeparatesAppliedRevertedAndClosed() {
        fun candidate(name: String, decision: Decision) = Candidate(Kind.GRADLE, name, "1.0.0", "1.1.0", decision, "x|`y`", false)
        fun finding(name: String) = Finding(Scope.SHIPPED, PackageVersion("Maven", name, "1.0.0"), "GHSA-$name", "HIGH", "1.1.0")
        val applied = candidate("applied", Decision.APPLY)
        val text = MaintenanceReport.render(
            ReportData(
                "2026-12-22", Outcome.READY, "", "b".repeat(40), "c".repeat(40), "maintenance/2026-12-22", "1 min",
                listOf(applied, candidate("reverted", Decision.APPLY), candidate("major", Decision.DECISION)), listOf(applied), emptyList(),
                listOf(finding("closed"), finding("open")), listOf(finding("open")), "note", "kmp: succeeded",
            ),
        )
        listOf("## Updated (1)", "## Not applied or reverted (see the notes) (1)", "## Decision needed (1)", "## Vulnerabilities closed (1)", "Still vulnerable (1)", "kmp: succeeded")
            .forEach { assertContains(text, it) }
        assertFalse("x|" in text, "registry text must not break the table")
    }

    @Test
    fun theLowestFixAboveTheInstalledVersionIsReported() {
        val detail = Json.parseToJsonElement(
            """{"affected":[{"package":{"name":"a"},"ranges":[{"events":[{"introduced":"0"},{"fixed":"1.2.5"}]},{"events":[{"introduced":"2.0.0"},{"fixed":"2.0.3"}]}]},
               {"package":{"name":"b"},"ranges":[{"events":[{"fixed":"1.0.1"}]}]}]}""",
        ).jsonObject
        assertEquals("1.2.5", Osv.fixedIn(detail, PackageVersion("Maven", "a", "1.0.0")))
        assertEquals("2.0.3", Osv.fixedIn(detail, PackageVersion("Maven", "a", "2.0.1")))
        assertNull(Osv.fixedIn(detail, PackageVersion("Maven", "a", "3.0.0")))
    }

    @Test
    fun refusedCommandsAreReadFromClaudesOutput() {
        val lines = listOf(
            """{"type":"system"}""",
            """{"type":"result","subtype":"success","result":"done","permission_denials":[{"tool_name":"Bash","tool_input":{"command":"a; b"}}]}""",
        )
        assertEquals(ClaudeResult("done", listOf("Bash: a; b")), ClaudeResult.read(lines))
        assertEquals(ClaudeResult("Not logged in", emptyList()), ClaudeResult.read(listOf("Not logged in", "")))
    }
}
