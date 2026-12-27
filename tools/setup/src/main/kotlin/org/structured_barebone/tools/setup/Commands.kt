package org.structured_barebone.tools.setup

import java.io.File
import java.io.IOException
import java.util.concurrent.CompletableFuture

/** Runs git in [folder] and returns its output, or null when that did not work; [onError] then gets the reason. */
fun git(folder: File, vararg arguments: String, onError: (String) -> Unit = {}): String? = try {
    val process = ProcessBuilder("git", *arguments).directory(folder).start()
    process.outputStream.close()
    // Read at the same time: git would wait for a reader of its many warnings.
    val errors = CompletableFuture.supplyAsync { process.errorStream.bufferedReader().readText() }
    val output = process.inputStream.bufferedReader().readText()
    if (process.waitFor() == 0) output else null.also { onError(errors.get().trim()) }
} catch (e: IOException) {
    null.also { onError("git has to be installed (${e.message})") }
}

/** `module list|add|remove`, see tools/setup/README.md. Works in the template and in a product. */
class ModuleCommand(private val root: File, private val out: (String) -> Unit = ::println) {
    fun run(arguments: List<String>) {
        val options = arguments.filter { it.startsWith("--") }
        val words = arguments - options.toSet()
        val action = words.firstOrNull()
        val known = if (action == "remove") setOf("--dry-run", "--delete") else setOf("--dry-run")
        (options - known).firstOrNull()?.let { throw SetupError("Unknown option: $it") }
        if (action == "list" && words.size == 1) return list()
        val name = words.getOrNull(1)
        if (action !in setOf("add", "remove") || name == null || words.size > 2) throw SetupError("Usage: module list | add <name> | remove <name> [--delete]")

        change("--dry-run" in options) { files ->
            val modules = Modules(files)
            when {
                action == "add" -> modules.add(name)
                "--delete" in options -> {
                    val before = files.paths.toSet()
                    val mentions = modules.delete(name)
                    refuseUnsaved(name, before - files.paths.toSet())
                    if (mentions.isNotEmpty()) out("Still mentioned in: ${mentions.joinToString()}")
                }
                else -> modules.remove(name)
            }
        }
        if ("--delete" in options && "--dry-run" !in options) File(root, "packages/$name").deleteRecursively()
    }

    private fun list() {
        val modules = Modules(ProjectFiles.inFolder(root))
        val names = modules.names()
        if (names.isEmpty()) out("No optional modules. Create one with: feature new <name>")
        names.forEach { out("${it.padEnd(20)} ${if (modules.isInstalled(it)) "installed" else "not installed"}") }
    }

    /** Whatever git has not recorded would be gone for good. */
    private fun refuseUnsaved(name: String, deleted: Set<String>) {
        val folder = "packages/$name"
        val places = listOf(folder) + deleted.filterNot { it.startsWith("$folder/") }
        var reason = ""
        val status = git(root, "status", "--porcelain", "--untracked-files=all", "--", *places.toTypedArray()) { reason = it }
            ?: throw SetupError("Git cannot say whether packages/$name has unsaved changes. Nothing was deleted.\n$reason")
        if (status.isNotBlank()) throw SetupError("These changes are not committed and would be lost. Nothing was deleted.\n${status.trimEnd()}")
    }

    /** Applies [edit] to the files of the project and writes the result, or only prints it. */
    fun change(dryRun: Boolean, edit: (ProjectFiles) -> Unit) {
        val before = ProjectFiles.inFolder(root)
        val after = before.copy()
        edit(after)
        val changes = after.changes(before)
        if (changes.isEmpty()) return out("Nothing to change.")
        changes.forEach { out(it.describe()) }
        if (dryRun) out("Nothing was written (--dry-run).") else after.writeChanges(root, before)
    }
}

/** `feature new <name>`, see tools/setup/README.md. */
class FeatureCommand(private val root: File, private val out: (String) -> Unit = ::println) {
    fun run(arguments: List<String>) {
        val words = arguments.filterNot { it == "--dry-run" }
        if (words.size != 2 || words[0] != "new") throw SetupError("Usage: feature new <name> [--dry-run]")
        val name = words[1]
        FeatureTemplate.checkName(name)
        ModuleCommand(root, out).change("--dry-run" in arguments) { files ->
            FeatureTemplate(name, Modules(files).basePackage).write(files)
            Modules(files).add(name)
        }
    }
}
