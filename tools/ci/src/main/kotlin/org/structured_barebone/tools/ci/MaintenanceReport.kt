package org.structured_barebone.tools.ci

/** Everything the Markdown report shows. */
data class ReportData(
    val date: String,
    val outcome: Outcome,
    val problem: String,
    val base: String,
    val commit: String?,
    val branch: String,
    val duration: String,
    val candidates: List<Candidate>,
    val applied: List<Candidate>,
    val skipped: List<String>,
    val before: List<Finding>,
    val after: List<Finding>,
    val notes: String?,
    val tests: String?,
    val refused: List<String> = emptyList(),
)

object MaintenanceReport {
    fun render(data: ReportData): String = buildString {
        appendLine("# ${MaintenanceRecord.PROJECT} weekly maintenance, ${data.date}\n")
        appendLine(
            when (data.outcome) {
                Outcome.READY -> "**Result: READY.** Every CI job that runs on this computer passed. Send it with `scripts\\maintenance.cmd send`."
                Outcome.UP_TO_DATE -> "**Result: UP TO DATE.** Nothing to apply."
                Outcome.RED -> "**Result: RED.** Cannot be sent: ${data.problem}."
                Outcome.ERROR -> "**Result: ERROR.** The maintenance did not finish: ${data.problem}."
            },
        )
        appendLine("\nBase `${data.base.take(8)}` · commit `${data.commit?.take(8) ?: "-"}` · branch `${if (data.commit == null) "-" else data.branch}` · ${data.duration} · logs are next to this file")
        val left = data.after.filter { it.scope.actionable }
        if (left.isNotEmpty()) appendLine("\n**Still vulnerable (${left.size}):** see \"Known vulnerabilities\"; these need your decision.")
        append(tables(data))
        data.notes?.takeIf { it.isNotBlank() }?.let { appendLine("\n## Claude's notes\n\n${it.trim()}") }
        if (data.refused.isNotEmpty()) {
            appendLine("\n## Commands Claude was refused (${data.refused.size})\n")
            data.refused.forEach { appendLine("- `${safe(it.take(300))}`") }
        }
        data.tests?.takeIf { it.isNotBlank() }?.let { appendLine("\n## Tests\n\n```text\n${it.trim()}\n```") }
    }

    /** The candidate and vulnerability tables; [scanOnly] when nothing was written yet. */
    fun tables(data: ReportData, scanOnly: Boolean = false): String = buildString {
        val apply = data.candidates.filter { it.decision == Decision.APPLY && it !in data.applied }
        candidates("Updated", data.applied)
        candidates(if (scanOnly) "Would be updated" else "Not applied or reverted (see the notes)", apply)
        candidates("Decision needed", data.candidates.filter { it.decision == Decision.DECISION })
        candidates("Waiting (next maintenance)", data.candidates.filter { it.decision == Decision.WAIT })
        findings("Vulnerabilities closed", data.before.filter { old -> data.after.none { it.id == old.id && it.dependency.name == old.dependency.name } })
        findings("Known vulnerabilities", data.after)
        if (data.skipped.isNotEmpty()) {
            appendLine("\n## Not evaluated (${data.skipped.size})\n")
            data.skipped.forEach { appendLine("- ${safe(it)}") }
        }
    }

    private fun StringBuilder.candidates(title: String, rows: List<Candidate>) {
        if (rows.isEmpty()) return
        appendLine("\n## $title (${rows.size})\n\n| Dependency | Kind | From | To | Reason |\n|---|---|---|---|---|")
        rows.forEach {
            appendLine("| `${safe(it.name)}` | ${it.kind.name.lowercase()} | `${safe(it.current)}` | `${safe(it.target ?: "-")}` | ${if (it.security) "**security** · " else ""}${safe(it.reason)} |")
        }
    }

    private fun StringBuilder.findings(title: String, rows: List<Finding>) {
        if (rows.isEmpty()) return
        appendLine("\n## $title (${rows.size})\n\n| Scope | Package | Version | Advisory | Severity | Fixed in |\n|---|---|---|---|---|---|")
        rows.forEach {
            appendLine("| ${it.scope.label} | `${safe(it.dependency.name)}` | `${safe(it.dependency.version)}` | [${safe(it.id)}](https://osv.dev/${safe(it.id)}) | ${safe(it.severity)} | `${safe(it.fixedIn ?: "none")}` |")
        }
    }

    /** Registry text is data: no Markdown, pipe or backtick injection. */
    private fun safe(text: String) = text.replace(Regex("[^A-Za-z0-9 .,:;_/@+()>*'-]"), "?")
}
