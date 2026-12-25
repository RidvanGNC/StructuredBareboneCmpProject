package org.structured_barebone.tools.ci

import java.io.File
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException

/**
 * Weekly maintenance (tools/ci/README.md): dependency and vulnerability updates become one tested commit on a local
 * `maintenance/<date>` branch. Nothing is pushed by `run`; `send` is for the user only.
 *
 * Everything happens in a temporary git worktree of `origin/main`, so the user's folder and uncommitted work are never touched.
 * Claude is called only when something does not work out by itself: red CI, a build that no longer resolves, or a remaining
 * vulnerability in shipped or npm dependencies.
 */
class Maintenance private constructor(private val options: Options) {
    private data class Options(
        val verb: String,
        val dockerWaitMinutes: Long = 0,
        val model: String = "sonnet",
        val useClaude: Boolean = true,
        val base: String = "origin/main",
        val days: Int = 7,
    )

    private class Stop(val outcome: Outcome, message: String) : Exception(message)

    private val root = File(".").canonicalFile
    private val record = MaintenanceRecord()
    private val date = LocalDate.now().toString()
    private val branch = "$BRANCH_PREFIX$date"
    private val started = Instant.now()

    // The name depends on the repository folder, so another clone on this machine cannot remove this worktree.
    private val worktree = File(System.getProperty("java.io.tmpdir"), "cmpm-" + sha256(root.path.toByteArray()).take(6)).canonicalFile
    private val inputs = File(worktree, INPUTS)
    private val out = File(root, "build/maintenance/$date")

    private val environment: Map<String, String?> by lazy {
        mapOf(
            "ANDROID_HOME" to androidHome(),
            // Daemons would keep files of the temporary worktree open.
            "GRADLE_OPTS" to "-Dorg.gradle.daemon=false",
            // Claude's Gradle calls run longer than the default limit; nested sessions must not look like one.
            "BASH_DEFAULT_TIMEOUT_MS" to "3600000",
            "BASH_MAX_TIMEOUT_MS" to "3600000",
            "CLAUDECODE" to null,
        )
    }

    private var baseSha = ""
    private var commit: String? = null
    private var scan = ScanResult(emptyList(), emptyList())
    private var before = emptyList<Finding>()
    private var after = emptyList<Finding>()
    private var tests: String? = null
    private val refused = mutableListOf<String>()

    companion object {
        private const val BRANCH_PREFIX = "maintenance/"
        private const val INPUTS = "build/maintenance"
        private const val SKILL = "cmp-maintenance"
        private const val CLAUDE_ROUNDS = 2

        /** Files Claude may edit; everything else in the commit must be exactly what the tool itself wrote. */
        private val EDITABLE = setOf(CATALOG, PACKAGE_JSON, PACKAGE_LOCK)

        fun parse(args: List<String>): Maintenance? {
            var options = Options(args.firstOrNull() ?: "run")
            if (options.verb !in setOf("run", "scan", "send", "register")) return usage("unknown maintenance command: ${options.verb}")
            var i = 1
            while (i < args.size) {
                val value = args.getOrNull(i + 1)
                options = when (args[i] to options.verb) {
                    "--no-claude" to "run" -> options.copy(useClaude = false).also { i-- }
                    "--docker-wait" to "run" -> options.copy(dockerWaitMinutes = value?.toLongOrNull()?.takeIf { it in 0..60 } ?: return usage("--docker-wait needs minutes (0-60)"))
                    "--model" to "run" -> options.copy(model = value?.takeIf { Regex("^[A-Za-z0-9.-]{1,64}$").matches(it) } ?: return usage("--model needs a model name"))
                    "--base" to "run" -> options.copy(base = value?.takeIf { Regex("^[A-Za-z0-9._/^~-]{1,200}$").matches(it) && !it.startsWith("-") } ?: return usage("--base needs a revision"))
                    "--days" to "register" -> options.copy(days = value?.toIntOrNull()?.takeIf { it in 1..90 } ?: return usage("--days needs a number (1-90)"))
                    else -> return usage("unknown option for '${options.verb}': ${args[i]}")
                }
                i += 2
            }
            return Maintenance(options)
        }

        private fun usage(message: String): Maintenance? = null.also { System.err.println("maintenance: $message (see --help)") }

        private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }

    fun execute(): Int {
        if (!File(root, CATALOG).isFile) return fail("$CATALOG not found; run from the repository root")
        return when (options.verb) {
            "scan" -> printScan()
            "register" -> register()
            else -> withLock { if (options.verb == "send") send() else run() }
        }
    }

    // --- run -------------------------------------------------------------------------------------------------------------------

    private fun run(): Int {
        lowerPriority()
        prepare()?.let { return fail(it) }
        out.deleteRecursively()
        inputs.mkdirs()
        val cleanup = Thread {
            ProcessHandle.current().descendants().forEach { it.destroyForcibly() }
            removeWorktree()
        }
        Runtime.getRuntime().addShutdownHook(cleanup)
        println("maintenance $date: base ${baseSha.take(8)}, worktree $worktree")

        var outcome = Outcome.ERROR
        var problem = ""
        try {
            outcome = maintain()
        } catch (e: Stop) {
            outcome = e.outcome
            problem = e.message.orEmpty()
        } catch (e: IOException) {
            problem = e.message ?: e.javaClass.simpleName
        }
        val report = File(out, "report.md")
        val elapsed = Duration.between(started, Instant.now())
        val data = ReportData(
            date, outcome, problem, baseSha, commit, branch, "%d h %02d min".format(elapsed.toHours(), elapsed.toMinutesPart()),
            scan.candidates, scan.candidates.filter { UpdateScanner.isApplied(worktree, it) }, scan.skipped, before, after,
            File(inputs, "notes.md").takeIf { it.isFile }?.readText(), tests, refused,
        )
        out.mkdirs()
        report.writeText(MaintenanceReport.render(data))
        inputs.copyRecursively(out, overwrite = true) { _, e -> System.err.println("maintenance: warning: ${e.message}"); OnErrorAction.SKIP }
        record.save(outcome, now(), commit, branch, report)
        removeWorktree()
        if (commit == null) git(root, "branch", "-D", branch)
        Runtime.getRuntime().removeShutdownHook(cleanup)

        println("\nResult: ${outcome.name}${if (problem.isEmpty()) "" else ": $problem"}\nReport: $report")
        if (outcome == Outcome.READY) println("Send it with: scripts\\maintenance.cmd send")
        return outcome.exitCode
    }

    /** Checks the tools and opens the worktree; returns the problem, or null when ready. */
    private fun prepare(): String? {
        val tools = listOf(listOf("git", "--version"), listOf("act", "--version"), listOf(npm, "--version")) +
            if (options.useClaude) listOf(listOf("claude", "auth", "status")) else emptyList()
        for (command in tools) {
            val result = capture(root, *command.toTypedArray())
            if (result.code != 0) return if (command.first() == "claude") "Claude Code is not signed in; run 'claude auth login' in a terminal and try again"
            else "'${command.first()}' does not work: ${result.output.take(200)}"
        }
        if (!waitForDocker()) return "Docker is not running; start Docker Desktop and try again"
        git(root, "fetch", "--quiet", "origin", "main").let { if (it.code != 0) return "git fetch failed: ${it.output.take(300)}" }
        val base = git(root, "rev-parse", "--verify", "--quiet", "${options.base}^{commit}")
        if (base.code != 0) return "'${options.base}' is not a commit"
        baseSha = base.output
        removeOldBranch()?.let { return it }
        removeWorktree()
        val added = git(root, "worktree", "add", "--quiet", "-b", branch, worktree.path, baseSha)
        return if (added.code == 0) null else "cannot open the worktree: ${added.output.take(300)}"
    }

    private fun maintain(): Outcome {
        step("Current dependencies and known vulnerabilities")
        before = Osv.findings(resolve(worktree, File(inputs, "1-resolve-before.log")))
        after = before
        step("Update candidates")
        scan = UpdateScanner(worktree).scan()
        UpdateScanner.apply(worktree, scan.candidates)
        var broken = refresh()
        if (changedFiles().isEmpty() && broken == null && after.none { it.scope.actionable }) return Outcome.UP_TO_DATE

        val written = changedFiles().associateWith(::blob)
        var round = 0
        var ciRed = false
        while (true) {
            val fixable = round == 0 && after.any { it.scope.actionable && it.fixedIn != null }
            if (options.useClaude && (broken != null || ciRed || fixable)) {
                if (round == CLAUDE_ROUNDS) throw Stop(Outcome.RED, broken ?: "the CI jobs are red")
                round++
                step("Claude, round $round")
                askClaude(round, broken, ciRed)
                step("Dependencies after Claude's changes")
                broken = rescan("4-resolve-round-$round")
                ciRed = false
                if (broken != null) continue
            }
            broken?.let { throw Stop(Outcome.RED, it) }
            if (ciRed) throw Stop(Outcome.RED, "the CI jobs are red")

            val changed = changedFiles()
            if (changed.isEmpty()) {
                val open = after.count { it.scope.actionable }
                throw Stop(Outcome.RED, if (open == 0) "every update was reverted, nothing to send" else "$open known vulnerabilities need your decision")
            }
            val foreign = changed.filter { it !in EDITABLE && written[it] != blob(it) }
            if (foreign.isNotEmpty()) throw Stop(Outcome.RED, "files outside the update were changed: ${foreign.joinToString()}")
            val sha = commit()
            step("CI jobs (act)")
            when (runCi(sha, File(inputs, "ci"))) {
                0 -> return Outcome.READY
                1 -> ciRed = true
                else -> throw Stop(Outcome.ERROR, "the CI jobs could not run")
            }
        }
    }

    /** Lock file, wrapper files and the vulnerability list after the version changes; returns what does not work, if anything. */
    private fun refresh(): String? {
        val changed = changedFiles()
        val npmVulnerable = before.any { it.scope == Scope.NPM || it.scope == Scope.NPM_DEV }
        if (changed.isEmpty() && !npmVulnerable) return null
        step("Lock file and Gradle wrapper")
        val webApp = File(worktree, "webApp")
        val flags = listOf("--package-lock-only", "--ignore-scripts", "--no-fund")
        if (PACKAGE_JSON in changed && stream(webApp, listOf(npm, "install", "--no-audit") + flags, File(inputs, "2-npm.log"), environment) != 0) {
            return "npm cannot resolve the new versions (2-npm.log)"
        }
        if (PACKAGE_JSON in changed || npmVulnerable) {
            // Compatible fixes for transitive packages only (no --force). It exits 1 when findings remain; the scan below reports those.
            stream(webApp, listOf(npm, "audit", "fix") + flags, File(inputs, "2-npm-audit-fix.log"), environment)
        }
        scan.candidates.firstOrNull { it.kind == Kind.WRAPPER && it.decision == Decision.APPLY }?.let {
            val command = listOf(gradlew(worktree), "wrapper", "--gradle-version", it.target!!, "--no-daemon", "--no-configuration-cache", "-q")
            if (stream(worktree, command, File(inputs, "2-wrapper.log"), environment) != 0) return "the build does not start with Gradle ${it.target} (2-wrapper.log)"
        }
        return rescan("3-resolve-after")
    }

    /** Updates [after]; returns the problem when the build no longer resolves. An unreachable osv.dev is an error, not a finding. */
    private fun rescan(logName: String): String? {
        val modules = try {
            resolve(worktree, File(inputs, "$logName.log"))
        } catch (e: IOException) {
            return "${e.message} ($logName.log)"
        }
        after = Osv.findings(modules)
        return null
    }

    private fun resolve(checkout: File, log: File) = ResolvedModules.read(root, checkout, log, environment)

    private fun runCi(sha: String, copyTo: File): Int {
        val code = LocalCi.parse(listOf("--ref", sha))?.run() ?: 2
        val logs = LocalCi.reportDir(root, sha)
        copyTo.deleteRecursively()
        logs.listFiles { file -> file.isFile }.orEmpty().forEach { it.copyTo(File(copyTo, it.name), overwrite = true) }
        tests = File(logs, "summary.txt").takeIf { it.isFile }?.readText()
        return code
    }

    private fun askClaude(round: Int, broken: String?, ciRed: Boolean) {
        if (!File(worktree, ".claude/skills/$SKILL/SKILL.md").isFile) throw Stop(Outcome.ERROR, "the $SKILL skill is not in ${options.base}; push it first")
        val overview = ReportData(date, Outcome.ERROR, "", baseSha, null, branch, "", scan.candidates, scan.candidates.filter { UpdateScanner.isApplied(worktree, it) }, scan.skipped, before, after, null, tests)
        File(inputs, "overview.md").writeText(MaintenanceReport.tables(overview))
        val state = when {
            broken != null -> "The updates are written but the build does not resolve: $broken."
            ciRed -> "The CI jobs are RED for the current state. Summary: $INPUTS/ci/summary.txt, logs: $INPUTS/ci/act-<job>.log."
            else -> "The updates are written; vulnerabilities with a known fix remain in shipped or npm dependencies."
        }
        val prompt = """
            Weekly maintenance ($date), round $round. The working directory is a temporary git worktree made for this job (base ${baseSha.take(8)}).
            Run the "$SKILL" skill with the Skill tool and follow its steps in order; if the tool is unavailable read .claude/skills/$SKILL/SKILL.md.
            Inputs are in $INPUTS/: overview.md (candidates and vulnerabilities) and the *.log files.
            State: $state
            When done, write $INPUTS/notes.md: what you changed, what you reverted and why, what needs a decision.
            Do not commit, push or use GitHub; the tool and the user do that.
            One plain command per Bash call: no pipe, redirect, ";", "&&" or "echo" (the exit code is reported anyway). A refusal is about
            that one command line only: if you had added something to an allowed command, run it once more in its plain form.
        """.trimIndent()
        val allow = listOf(
            "Read", "Grep", "Glob", "Skill($SKILL)", "WebFetch(domain:github.com)", "WebFetch(domain:developer.android.com)",
            "WebFetch(domain:kotlinlang.org)", "WebFetch(domain:docs.gradle.org)",
            "Bash(git status*)", "Bash(git diff*)", "Bash(git log*)", "Bash(git show*)", "Bash(git checkout -- *)", "Bash(git restore *)",
            "Bash(./gradlew *)", "Bash(npm --prefix webApp ci --ignore-scripts*)", "Bash(npm --prefix webApp run build*)", "Bash(npm --prefix webApp audit*)",
            "Bash(npm --prefix webApp ls*)", "Bash(npm --prefix webApp install --package-lock-only --ignore-scripts*)",
        )
        val deny = listOf(
            "Bash(git push*)", "Bash(git commit*)", "Bash(git config*)", "Bash(git remote*)", "Bash(gh *)", "Bash(curl *)", "Bash(wget *)",
            "Edit(.git/**)", "Edit(.claude/**)", "Edit(.github/**)", "Edit(tools/**)", "Edit(scripts/**)", "Edit(AGENTS.md)", "Edit(**/*.gradle.kts)",
        )
        // acceptEdits: edits inside the worktree are not asked; anything off the allow list is refused because nobody can answer.
        // Only project settings load, so the user's own allow list and MCP servers cannot widen this run.
        val command = listOf(
            "claude", "-p", "--output-format", "stream-json", "--verbose", "--model", options.model, "--permission-mode", "acceptEdits", "--permission-prompts", "none",
            "--setting-sources", "project", "--strict-mcp-config", "--no-session-persistence",
            "--tools", "Read,Edit,Write,Grep,Glob,Bash,Skill,WebFetch", "--allowedTools",
        ) + allow + "--disallowedTools" + deny
        val log = File(inputs, "claude-$round.jsonl")
        val code = stream(worktree, command, log, environment, stdin = prompt, timeout = Duration.ofHours(2))
        val result = ClaudeResult.read(log.readLines())
        refused += result.refused
        if (code != 0) throw Stop(Outcome.ERROR, "Claude did not finish: ${result.message.take(200)}")
    }

    /** One commit on top of the base; a later round amends it. */
    private fun commit(): String {
        val lines = scan.candidates.filter { UpdateScanner.isApplied(worktree, it) }.map { "- ${it.name}: ${it.current} -> ${it.target}${if (it.security) " (security)" else ""}" }
        val message = File(inputs, "commit.txt").apply { writeText("build: weekly dependency maintenance $date\n\n" + lines.joinToString("\n", postfix = "\n")) }
        val amend = if (commit == null) emptyList() else listOf("--amend")
        val steps = listOf(listOf("add", "-A"), listOf("commit", "--quiet") + amend + listOf("-F", message.path))
        for (step in steps) {
            val result = git(worktree, *step.toTypedArray())
            if (result.code != 0) throw Stop(Outcome.ERROR, "git ${step.first()} failed: ${result.output.take(300)}")
        }
        val sha = git(worktree, "rev-parse", "HEAD").output
        if (git(root, "rev-list", "--count", "$baseSha..$sha").output != "1") throw Stop(Outcome.ERROR, "the branch does not hold exactly one commit")
        return sha.also { commit = it }
    }

    /** Files that differ from the base, untracked ones included (build output is ignored by git). */
    private fun changedFiles(): List<String> {
        val tracked = git(worktree, "diff", "--name-only", baseSha)
        val untracked = git(worktree, "ls-files", "--others", "--exclude-standard")
        if (tracked.code != 0 || untracked.code != 0) throw IOException("git cannot list the changed files: ${tracked.output.take(200)}")
        return (tracked.output.lines() + untracked.output.lines()).filter { it.isNotBlank() }.distinct().sorted()
    }

    private fun blob(file: String): String = if (File(worktree, file).isFile) git(worktree, "hash-object", "--", file).output else "deleted"

    // --- send ------------------------------------------------------------------------------------------------------------------

    private fun send(): Int {
        val last = record.read()
        val ready = last?.text("commit")
        val readyBranch = last?.text("dal")
        if (last == null || last.text("sonuc") != Outcome.READY.recorded || ready == null || readyBranch == null || last.text("gonderildi") != null) {
            return fail("no maintenance commit is ready to send (last result: ${last?.text("sonuc") ?: "none"}${if (last?.text("gonderildi") != null) ", already sent" else ""})")
        }
        if (git(root, "rev-parse", "--verify", "--quiet", "refs/heads/$readyBranch").output != ready) {
            return fail("$readyBranch does not point at the tested commit; run the maintenance again")
        }
        git(root, "fetch", "--quiet", "origin", "main").let { if (it.code != 0) return fail("git fetch failed: ${it.output.take(300)}") }
        val main = git(root, "rev-parse", "origin/main").output
        var sha: String = ready
        if (git(root, "rev-parse", "$ready^1").output != main) {
            println("main has moved: the commit goes on top of the new main and the CI jobs run again.")
            sha = rebase(ready, main) ?: return 1
            if (git(root, "update-ref", "refs/heads/$readyBranch", sha, ready).code != 0) return fail("cannot update $readyBranch")
            record.update("commit" to sha)
            print("The CI jobs are green. Push to main? [y/N] ")
            if (readlnOrNull()?.trim()?.lowercase() !in setOf("y", "yes", "e", "evet")) return fail("not sent; run the same command to try again", 1)
        }
        println(git(root, "show", "--stat", "--format=%h %s%n%n%b", sha).output)
        // Never forced: git refuses when main cannot be fast-forwarded.
        val push = git(root, "push", "origin", "$sha:refs/heads/main")
        println(push.output)
        if (push.code != 0) return fail("the push failed; main did not change", 1)
        record.update("gonderildi" to now())
        git(root, "fetch", "--quiet", "origin", "main")
        git(root, "branch", "-D", readyBranch)
        val onMain = git(root, "rev-parse", "--abbrev-ref", "HEAD").output == "main"
        val synced = if (onMain) git(root, "merge", "--ff-only", "--quiet", "origin/main") else git(root, "fetch", "--quiet", "origin", "main:main")
        println(if (synced.code == 0) "Sent; the local main is up to date too." else "Sent. The local main has changes of its own; run 'git pull --ff-only' when it suits you.")
        return 0
    }

    /** The commit on top of [main] with green CI jobs, or null (the reason is printed). */
    private fun rebase(ready: String, main: String): String? {
        removeWorktree()
        val added = git(root, "worktree", "add", "--quiet", "--detach", worktree.path, ready)
        if (added.code != 0) return null.also { fail("cannot open the worktree: ${added.output.take(300)}") }
        try {
            if (git(worktree, "rebase", "--quiet", main).code != 0) {
                git(worktree, "rebase", "--abort")
                return null.also { fail("the commit conflicts with the new main; run the maintenance again") }
            }
            val sha = git(worktree, "rev-parse", "HEAD").output
            // The logs stay under build/ci-local; the report of the run is not touched.
            if (LocalCi.parse(listOf("--ref", sha))?.run() != 0) return null.also { fail("the CI jobs are not green on the new main; not sent") }
            return sha
        } finally {
            removeWorktree()
        }
    }

    // --- scan, register -----------------------------------------------------------------------------------------------------------

    private fun printScan(): Int = try {
        val log = File(root, "build/maintenance/scan/resolve.log")
        // A daemon is fine here: this is the user's folder, not a worktree that has to be deleted afterwards.
        val findings = CompletableFuture.supplyAsync { Osv.findings(ResolvedModules.read(root, root, log, environment, daemon = true)) }
        val result = UpdateScanner(root).scan()
        println(MaintenanceReport.tables(ReportData(date, Outcome.UP_TO_DATE, "", "", null, branch, "", result.candidates, emptyList(), result.skipped, findings.join(), findings.join(), null, null), scanOnly = true))
        0
    } catch (e: IOException) {
        fail("the scan did not finish: ${e.message}")
    } catch (e: CompletionException) {
        fail("the scan did not finish: ${e.cause?.message}")
    }

    private fun register(): Int {
        record.register(root, "scripts\\maintenance.cmd run --docker-wait 15", options.days)
        println("${MaintenanceRecord.PROJECT} is in the reminder's list (every ${options.days} days).")
        if (!record.reminderInstalled) println("The reminder itself is not installed on this machine yet; see tools/ci/README.md, \"Reminder\".")
        return 0
    }

    // --- helpers -----------------------------------------------------------------------------------------------------------------

    private fun withLock(action: () -> Int): Int {
        FileChannel.open(record.lockFile.toPath(), StandardOpenOption.CREATE, StandardOpenOption.WRITE).use { channel ->
            val lock: FileLock? = try {
                channel.tryLock()
            } catch (_: OverlappingFileLockException) {
                null
            }
            if (lock == null) return fail("another maintenance run or send is still going")
            return lock.use { action() }
        }
    }

    /** An unsent branch is replaced (the new run covers the same updates) unless someone committed to it. */
    private fun removeOldBranch(): String? {
        val last = record.read()
        for (name in listOfNotNull(last?.text("dal"), branch).distinct()) {
            val tip = git(root, "rev-parse", "--verify", "--quiet", "refs/heads/$name")
            if (tip.code != 0) continue
            if (!name.startsWith(BRANCH_PREFIX) || tip.output != last?.text("commit")) {
                return "'$name' does not point at the commit the maintenance made; check it, then rename or delete it (git branch -m $name <new-name>)"
            }
            removeWorktree()
            if (git(root, "branch", "-D", name).code != 0) return "cannot delete the old branch '$name'"
        }
        return null
    }

    private fun removeWorktree() {
        if (worktree.exists()) {
            git(root, "worktree", "remove", "--force", worktree.path)
            // Windows releases files of finished build processes with a delay.
            var attempts = 0
            while (worktree.exists() && !worktree.deleteRecursively() && ++attempts < 5) Thread.sleep(2000)
            if (worktree.exists()) System.err.println("maintenance: warning: cannot remove the temporary folder $worktree")
        }
        git(root, "worktree", "prune")
    }

    private fun waitForDocker(): Boolean {
        val limit = started.plus(options.dockerWaitMinutes, ChronoUnit.MINUTES)
        while (capture(root, "docker", "version", "--format", "{{.Server.Version}}").code != 0) {
            if (!Instant.now().isBefore(limit)) return false
            Thread.sleep(10_000)
        }
        return true
    }

    /** Child processes inherit it, so the computer stays usable during the run. */
    private fun lowerPriority() {
        if (isWindows) capture(root, "powershell", "-NoProfile", "-Command", "(Get-Process -Id ${ProcessHandle.current().pid()}).PriorityClass = 'BelowNormal'")
    }

    private fun androidHome(): String? = System.getenv("ANDROID_HOME") ?: System.getenv("ANDROID_SDK_ROOT")
        ?: File(root, "local.properties").takeIf { it.isFile }?.let { file ->
            java.util.Properties().apply { file.inputStream().use(::load) }.getProperty("sdk.dir")
        }

    /** Line-ending warnings are switched off because stdout and stderr are read together. */
    private fun git(dir: File, vararg arguments: String) = capture(dir, "git", "-c", "core.safecrlf=false", "-c", "core.quotepath=off", "-c", "core.longpaths=true", *arguments)

    private fun step(title: String) {
        val elapsed = Duration.between(started, Instant.now())
        println("[%02d:%02d:%02d] %s".format(elapsed.toHours(), elapsed.toMinutesPart(), elapsed.toSecondsPart(), title))
    }

    private fun now() = Instant.now().truncatedTo(ChronoUnit.SECONDS).toString()

    private fun fail(message: String, code: Int = 2): Int = code.also { System.err.println("maintenance: $message") }
}
