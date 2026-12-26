package org.structured_barebone.tools.ci

import java.io.File
import java.time.Duration
import java.time.Instant

/** A job of the workflow. Only jobs for [LOCAL_RUNNER] can run here: act has no container for a Mac. */
data class WorkflowJob(val id: String, val runsOn: String) {
    val isLocal get() = runsOn == LOCAL_RUNNER

    /** Why a full run leaves the job out, or null when it runs. */
    val leftOut: String?
        get() = when {
            !isLocal -> "needs $runsOn"
            id in ON_REQUEST -> "only with --job $id"
            else -> null
        }

    companion object {
        const val LOCAL_RUNNER = "ubuntu-latest"

        /** They repeat the tests of the other jobs on the same dependencies, which is not worth the time of a full run. */
        private val ON_REQUEST = setOf<String>(
            // setup:if template
            "variants",
            // setup:end
        )

        /** Top-level jobs of a workflow file (two-space keys under `jobs:`) with their `runs-on` label. */
        fun read(workflow: String): List<WorkflowJob> {
            val jobs = mutableListOf<WorkflowJob>()
            for (line in workflow.lines().dropWhile { it.trimEnd() != "jobs:" }.drop(1)) {
                if (line.isNotBlank() && !line.startsWith(" ") && !line.startsWith("#")) break
                Regex("^ {2}([A-Za-z0-9_-]+):\\s*$").find(line)?.let { jobs += WorkflowJob(it.groupValues[1], "") }
                Regex("^ {4}runs-on:\\s*(\\S+)").find(line)?.let { jobs[jobs.lastIndex] = jobs.last().copy(runsOn = it.groupValues[1]) }
            }
            return jobs
        }
    }
}

/**
 * Runs `.github/workflows/ci.yml` locally with act (Docker) instead of GitHub Actions and, with `--status`, writes the result
 * as one commit status (tools/ci/README.md).
 *
 * The commit is tested in a fresh checkout under `build/ci-local/<sha8>/src` (line endings exactly as stored, so `gradlew` keeps
 * LF on Windows). The Android SDK comes from a Docker volume: the licenses accepted on this machine are copied into it once and
 * the Android Gradle plugin downloads the Linux packages it needs into the same volume.
 * Jobs for another runner than Linux (iOS) and those that run on request only are left out ([WorkflowJob.leftOut]); the
 * summary and the commit status name them.
 * A job counts as green only when act exits 0 and its log says "Job succeeded" without any "Job failed".
 */
class LocalCi private constructor(
    private val pr: Int?,
    private val ref: String?,
    private val jobs: List<String>,
    private val statusContext: String?,
    private val keep: Boolean,
) {
    private val root = File(".").canonicalFile

    /** Local image tag derived from the Dockerfile content, so a changed definition builds a new image. */
    private val runnerImage: String by lazy {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            // A CRLF checkout must not build the same image again.
            .digest(File(root, RUNNER_DOCKERFILE).readText().replace("\r\n", "\n").toByteArray())
        "cmp-ci-runner:" + digest.joinToString("") { "%02x".format(it) }.take(12)
    }

    companion object {
        /** Runner image definition: act's pinned ubuntu-24.04 image plus the native libraries the UI tests need. */
        const val RUNNER_DOCKERFILE = "tools/ci/runner/Dockerfile"
        const val WORKFLOW = ".github/workflows/ci.yml"
        const val SDK_VOLUME = "cmp-ci-android-sdk"
        const val GRADLE_VOLUME = "cmp-ci-gradle"
        const val NETWORK = "cmp-ci"
        const val SDK_PATH = "/opt/android-sdk"
        private const val CI_REF = "refs/ci-local/head"
        private val SHA = Regex("^[0-9a-f]{40}$")

        /** Folder with the job logs and `summary.txt` of a tested commit. */
        fun reportDir(root: File, sha: String) = File(root, "build/ci-local/${sha.take(8)}")

        fun parse(args: List<String>): LocalCi? {
            var pr: Int? = null
            var ref: String? = null
            val jobs = mutableListOf<String>()
            var status: String? = null
            var keep = false
            var i = 0
            fun value(): String? = args.getOrNull(++i)
            while (i < args.size) {
                when (args[i]) {
                    "--pr" -> pr = value()?.toIntOrNull()?.takeIf { it > 0 } ?: return usage("--pr needs a pull request number")
                    "--ref" -> ref = value()?.takeIf { Regex("^[A-Za-z0-9._/^~-]{1,200}$").matches(it) }
                        ?: return usage("--ref needs a revision")
                    "--job" -> jobs += value()?.takeIf { Regex("^[A-Za-z0-9_-]{1,64}$").matches(it) }
                        ?: return usage("--job needs a job id")
                    "--status" -> status = value()?.takeIf { Regex("^[A-Za-z0-9._/-]{1,64}$").matches(it) }
                        ?: return usage("--status needs a context name (letters, digits, . _ / -)")
                    "--keep" -> keep = true
                    else -> return usage("unknown option: ${args[i]}")
                }
                i++
            }
            if (pr != null && ref != null) return usage("--pr and --ref cannot be combined")
            if (status != null && jobs.isNotEmpty()) return usage("--status needs a full run (no --job): the gate is every ci.yml job that runs here")
            return LocalCi(pr, ref, jobs, status, keep)
        }

        private fun usage(message: String): LocalCi? {
            System.err.println("ci-local: $message (see --help)")
            return null
        }
    }

    fun run(): Int {
        if (!File(root, WORKFLOW).isFile) return fail("$WORKFLOW not found; run from the repository root")
        val tools = listOf(
            listOf("git", "--version"),
            listOf("docker", "version", "--format", "{{.Server.Version}}"),
            listOf("act", "--version"),
        ) + if (pr != null || statusContext != null) listOf(listOf("gh", "auth", "status")) else emptyList()
        for (command in tools) {
            val result = capture(root, *command.toTypedArray())
            if (result.code != 0) return fail("'${command.first()}' does not work (Docker running? act installed? gh signed in?): ${result.output.take(300)}")
        }

        val all = WorkflowJob.read(File(root, WORKFLOW).readText())
        val local = all.filter { it.isLocal }
        if (local.isEmpty()) return fail("no job for ${WorkflowJob.LOCAL_RUNNER} found in $WORKFLOW")
        val localIds = local.map { it.id }
        val unknown = jobs.filter { it !in localIds }
        if (unknown.isNotEmpty()) return fail("cannot run $unknown here; $WORKFLOW has $localIds for ${WorkflowJob.LOCAL_RUNNER}")
        val selected = jobs.ifEmpty { all.filter { it.leftOut == null }.map { it.id } }
        val notRun = if (jobs.isEmpty()) all.filter { it.leftOut != null } else emptyList()

        val sha = resolveCommit() ?: return 2
        val out = reportDir(root, sha)
        val src = File(out, "src")
        if (!checkout(sha, src)) return 2
        if (!restoreExecutableBits(src)) return 2
        if (!ensureImage() || !ensureNetwork() || !ensureAndroidSdk()) return 2

        println("ci-local: commit $sha, jobs ${selected.joinToString()}")
        val started = Instant.now()
        var finished = false
        val interrupted = Thread { if (!finished) postStatus(sha, "error", "act: interrupted") }
        Runtime.getRuntime().addShutdownHook(interrupted)
        postStatus(sha, "pending", "act: running")

        val results = selected.associateWith { job -> runJob(job, src, out) }
        val minutes = Duration.between(started, Instant.now()).toMinutes()
        val failed = results.filterValues { it != 0 }.keys
        val verdict = if (failed.isEmpty()) "green" else "red"
        val summary = buildString {
            appendLine("commit $sha · ${minutes} min · $verdict")
            results.forEach { (job, code) -> appendLine("$job: ${if (code == 0) "succeeded" else "failed"} (log: act-$job.log)") }
            notRun.forEach { appendLine("${it.id}: not run here (${it.leftOut})") }
        }
        File(out, "summary.txt").writeText(summary)
        print(summary)

        val description = if (failed.isEmpty()) "act: green (${(selected + notRun.map { "${it.id} not run" }).joinToString()}; $minutes min)"
        else "act: red (${failed.joinToString()} failed; $minutes min)"
        postStatus(sha, if (failed.isEmpty()) "success" else "failure", description)
        finished = true
        if (!keep) src.deleteRecursively()
        return if (failed.isEmpty()) 0 else 1
    }

    private fun fail(message: String): Int {
        System.err.println("ci-local: $message")
        return 2
    }

    /** Puts the commit under test at [CI_REF] in this repository and returns its SHA. */
    private fun resolveCommit(): String? {
        val sha: String
        if (pr != null) {
            val head = capture(root, "gh", "pr", "view", pr.toString(), "--json", "headRefOid", "--jq", ".headRefOid")
            if (head.code != 0 || !SHA.matches(head.output)) return null.also { fail("cannot read pull request #$pr: ${head.output.take(300)}") }
            val fetch = capture(root, "git", "fetch", "-q", "origin", "+refs/pull/$pr/head:$CI_REF")
            if (fetch.code != 0) return null.also { fail("cannot fetch pull request #$pr: ${fetch.output.take(300)}") }
            sha = capture(root, "git", "rev-parse", CI_REF).output
            if (sha != head.output) return null.also { fail("pull request #$pr moved while fetching; run again") }
        } else {
            val revision = ref ?: "HEAD"
            val parsed = capture(root, "git", "rev-parse", "--verify", "--quiet", "$revision^{commit}")
            if (parsed.code != 0 || !SHA.matches(parsed.output)) return null.also { fail("unknown revision: $revision") }
            sha = parsed.output
            if (ref == null && capture(root, "git", "status", "--porcelain", "--untracked-files=no").output.isNotEmpty()) {
                println("ci-local: warning: uncommitted changes are not tested; only commit ${sha.take(8)} is")
            }
            if (capture(root, "git", "update-ref", CI_REF, sha).code != 0) return null.also { fail("cannot set $CI_REF") }
        }
        return sha
    }

    /** Fresh checkout of [sha] in [src] with line endings exactly as stored; removes [CI_REF] afterwards. */
    private fun checkout(sha: String, src: File): Boolean {
        try {
            if (src.exists() && !src.deleteRecursively()) return false.also { fail("cannot clear ${src.path}") }
            src.mkdirs()
            val origin = capture(root, "git", "remote", "get-url", "origin")
            val steps = listOf(
                listOf("git", "init", "-q", "."),
                listOf("git", "config", "core.autocrlf", "false"),
                listOf("git", "config", "core.longpaths", "true"),
                listOf("git", "fetch", "-q", "--depth", "1", "file:///" + root.invariantSeparatorsPath.trimStart('/'), CI_REF),
                listOf("git", "checkout", "-q", "--detach", "FETCH_HEAD"),
            ) + if (origin.code == 0) listOf(listOf("git", "remote", "add", "origin", origin.output)) else emptyList()
            for (step in steps) {
                val result = capture(src, *step.toTypedArray())
                if (result.code != 0) return false.also { fail("checkout failed at '${step.take(3).joinToString(" ")}': ${result.output.take(300)}") }
            }
            val head = capture(src, "git", "rev-parse", "HEAD").output
            return (head == sha).also { if (!it) fail("checkout is at $head, expected $sha") }
        } finally {
            capture(root, "git", "update-ref", "-d", CI_REF)
        }
    }

    /**
     * act copies the checkout into the job container, and on Windows the copy has no executable bits (`./gradlew: Permission
     * denied`), while actions/checkout on GitHub sets them from git. In the test checkout only, a step after every
     * actions/checkout step restores the bits git records (mode 100755); no other step changes.
     */
    private fun restoreExecutableBits(src: File): Boolean {
        // act does not copy .git into the container, so the list comes from git here and is written into the step.
        val index = capture(src, "git", "ls-files", "-s")
        if (index.code != 0) return false.also { fail("cannot list the checkout's files: ${index.output.take(300)}") }
        val executables = index.output.lineSequence()
            .mapNotNull { Regex("^100755 [0-9a-f]+ \\d+\\t(.+)$").find(it)?.groupValues?.get(1) }
            .toList()
        val unsafe = executables.filterNot { Regex("^[A-Za-z0-9._/-]+$").matches(it) }
        if (unsafe.isNotEmpty()) return false.also { fail("executable paths with unexpected characters: $unsafe") }
        if (executables.isEmpty()) return true
        val workflow = File(src, WORKFLOW)
        val lines = workflow.readLines().toMutableList()
        val checkout = Regex("^(\\s*)- uses: actions/checkout@")
        var inserted = 0
        var i = 0
        while (i < lines.size) {
            val match = checkout.find(lines[i])
            if (match == null) {
                i++
                continue
            }
            val indent = match.groupValues[1]
            var end = i + 1
            while (end < lines.size && (lines[end].isBlank() || lines[end].startsWith("$indent  "))) end++
            while (end > i + 1 && lines[end - 1].isBlank()) end--
            val step = listOf(
                "$indent- name: Restore executable bits (ci-local)",
                "$indent  working-directory: \${{ github.workspace }}",
                "$indent  run: chmod +x ${executables.joinToString(" ")}",
            )
            lines.addAll(end, step)
            inserted++
            i = end + step.size
        }
        if (inserted == 0) return false.also { fail("no actions/checkout step found in $WORKFLOW; the executable-bit step has no anchor") }
        workflow.writeText(lines.joinToString("\n", postfix = "\n"))
        return true
    }

    private fun ensureImage(): Boolean {
        if (!File(root, RUNNER_DOCKERFILE).isFile) return false.also { fail("$RUNNER_DOCKERFILE not found") }
        if (capture(root, "docker", "image", "inspect", runnerImage).code == 0) return true
        println("ci-local: building the runner image $runnerImage (once per Dockerfile change; the base image is about 2.3 GB)")
        val dockerfile = File(root, RUNNER_DOCKERFILE)
        val code = ProcessBuilder("docker", "build", "-t", runnerImage, dockerfile.parentFile.path)
            .directory(root).inheritIO().start().waitFor()
        return (code == 0).also { if (!it) fail("cannot build $runnerImage") }
    }

    private fun ensureNetwork(): Boolean {
        if (capture(root, "docker", "network", "inspect", NETWORK).code == 0) return true
        val created = capture(root, "docker", "network", "create", NETWORK)
        return (created.code == 0).also { if (!it) fail("cannot create the Docker network $NETWORK: ${created.output.take(300)}") }
    }

    /** Seeds the SDK volume with this machine's accepted Android SDK licenses once. */
    private fun ensureAndroidSdk(): Boolean {
        val probe = capture(root, "docker", "run", "--rm", "-v", "$SDK_VOLUME:/sdk", runnerImage, "test", "-s", "/sdk/licenses/android-sdk-license")
        if (probe.code == 0) return true
        val home = System.getenv("ANDROID_HOME") ?: System.getenv("ANDROID_SDK_ROOT")
        val licenses = home?.let { File(it, "licenses") }
        if (licenses == null || !File(licenses, "android-sdk-license").isFile) {
            return false.also {
                fail("no accepted Android SDK licenses found: accept them once in Android Studio (SDK Manager) or with 'sdkmanager --licenses'; ANDROID_HOME must point to that SDK")
            }
        }
        println("ci-local: copying the accepted Android SDK licenses into the '$SDK_VOLUME' volume (once)")
        val seed = capture(
            root, "docker", "run", "--rm", "-v", "$SDK_VOLUME:/sdk", "-v", "${licenses.absolutePath}:/licenses:ro", runnerImage,
            "sh", "-c", "mkdir -p /sdk/licenses && cp /licenses/* /sdk/licenses/",
        )
        return (seed.code == 0).also { if (!it) fail("cannot seed the Android SDK volume: ${seed.output.take(300)}") }
    }

    /** 0 when act exits 0 and the log shows the job succeeded; 1 otherwise. */
    private fun runJob(job: String, src: File, out: File): Int {
        val log = File(out, "act-$job.log")
        println("ci-local: job $job running (log: ${log.relativeTo(root).invariantSeparatorsPath})")
        val command = listOf(
            "act", "push", "-W", WORKFLOW, "-j", job,
            "-P", "${WorkflowJob.LOCAL_RUNNER}=$runnerImage", "--pull=false", "--rm",
            // act's default "host" network breaks loopback on Docker Desktop (the Gradle client cannot reach its own daemon);
            // act adds network aliases, which Docker allows on user-defined networks only.
            "--network", NETWORK,
            // The job container cannot reach act's cache server through the Windows firewall, and setup-gradle then waits
            // about ten minutes for its save to time out. Without a cache server the cache steps skip at once.
            "--no-cache-server",
            // The jobs of a matrix would share the Gradle volume, whose locks do not work across containers.
            "--concurrent-jobs", "1",
            "--container-options", "-v $SDK_VOLUME:$SDK_PATH -v $GRADLE_VOLUME:/root/.gradle",
            "--env", "ANDROID_HOME=$SDK_PATH", "--env", "ANDROID_SDK_ROOT=$SDK_PATH",
        )
        val code = stream(src, command, log) { line ->
            "Job succeeded" in line || "Job failed" in line || "Failure - " in line
        }
        val text = log.readText()
        val succeeded = "Job succeeded" in text && "Job failed" !in text
        println("ci-local: job $job ${if (code == 0 && succeeded) "succeeded" else "failed"} (act exit $code)")
        return if (code == 0 && succeeded) 0 else 1
    }

    private fun postStatus(sha: String, state: String, description: String) {
        val context = statusContext ?: return
        val result = capture(
            root, "gh", "api", "--method", "POST", "repos/{owner}/{repo}/statuses/$sha",
            "-f", "state=$state", "-f", "context=$context", "-f", "description=$description",
        )
        if (result.code == 0) println("ci-local: commit status $context = $state")
        else System.err.println("ci-local: warning: commit status not written (gh session or permission?): ${result.output.take(300)}")
    }
}
