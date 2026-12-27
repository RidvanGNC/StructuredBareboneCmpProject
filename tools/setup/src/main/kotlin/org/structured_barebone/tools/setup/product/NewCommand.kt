package org.structured_barebone.tools.setup.product

import org.structured_barebone.tools.setup.Modules
import org.structured_barebone.tools.setup.ProjectFiles
import org.structured_barebone.tools.setup.SetupError
import org.structured_barebone.tools.setup.git
import java.io.File
import java.nio.file.Files

/** `new`: asks what a product needs and writes it into a new folder. This repository is only read. */
class NewCommand(
    private val root: File,
    private val readLine: () -> String? = System.console()?.let { console -> { console.readLine() } } ?: ::readlnOrNull,
    private val out: (String) -> Unit = ::println,
) {
    fun run(arguments: List<String>) {
        val (words, options) = parse(arguments)
        if (words.size > 1) throw SetupError("One folder only: ${words.joinToString(" ")}")
        val yes = "yes" in options
        val dryRun = "dry-run" in options

        val template = templateFiles(root)
        val questions = Questions(options, readLine.takeUnless { yes }, out)
        val product = ask(questions, template, words.firstOrNull())
        val folder = File(words.firstOrNull() ?: File(root.parentFile, product.slug).path).absoluteFile.normalize()
        refuseFolder(folder)

        val files = ProductFiles(product).from(template)
        out(plan(product, folder, files))
        if (dryRun) return out("Nothing was written (--dry-run).")
        if (!yes && Question("", "Create it? yes or no", "yes", Questions::readYesNo).let(questions::answer) == "no") return out("Nothing was written.")

        files.writeNew(folder)
        if ("no-git" !in options) startRepository(folder)
        out("Done. Next: cd \"$folder\", then read README.md.")
    }

    /** Options with a value become `key to value`; a switch becomes `key to ""`, or the answer of the question it stands for. */
    private fun parse(arguments: List<String>): Pair<List<String>, Map<String, String>> {
        val words = mutableListOf<String>()
        val options = mutableMapOf<String, String>()
        val rest = ArrayDeque(arguments)
        while (rest.isNotEmpty()) {
            val argument = rest.removeFirst()
            val key = argument.removePrefix("--")
            when {
                !argument.startsWith("-") -> words += argument
                key in VALUES && argument.startsWith("--") -> options[key] = rest.removeFirstOrNull()?.takeUnless { it.startsWith("--") }
                    ?: throw SetupError("$argument needs a value")
                key in setOf("yes", "dry-run", "no-git") -> options[key] = ""
                key in setOf("sample", "maintenance") -> options[key] = "yes"
                key in setOf("no-sample", "no-maintenance") -> options[key.removePrefix("no-")] = "no"
                else -> throw SetupError("Unknown option: $argument. See: scripts/setup.sh help")
            }
        }
        return words to options
    }

    private fun ask(questions: Questions, template: ProjectFiles, folder: String?): Product {
        fun ask(key: String, text: String, default: String, read: (String) -> String) = questions.answer(Question(key, text, default, read))

        val known = Modules(template)
        val available = known.names()
        val hasSample = SAMPLE in available
        val languages = listOf("system", "en") + template.paths
            .mapNotNull { Regex("""^composeApp/src/commonMain/composeResources/values-([^/]+)/strings\.xml$""").find(it)?.groupValues?.get(1) }

        val name = ask("name", "Name people see", defaultName(folder), Questions::readName)
        val id = ask("id", "Application id and base package", defaultId(name), Questions::readId)
        val platforms = ask("platforms", "Platforms, separated by commas: android, desktop, ios", "all") { text ->
            Questions.readSome(Platform.entries.map { it.key })(text).ifEmpty { throw SetupError("at least one platform") }
        }
        val backend = ask("backend", "Backend address, or none", "none", Questions::readBackend)
        val accounts = ask(
            "accounts", "Accounts: auto (required with a backend, none without), none, optional, required", "auto",
            Questions.readOne(listOf("auto", "none", "optional", "required")),
        )
        val language = ask("language", "First language: ${languages.joinToString()} (system follows the device)", "system", Questions.readOne(languages))
        val modules = (available - SAMPLE).let { optional ->
            val all = known.combinable() - SAMPLE
            val alternatives = (optional - all.toSet()).ifEmpty { null }?.let { " (without ${it.joinToString()})" }.orEmpty()
            ask("packages", "Optional modules, separated by commas: ${optional.joinToString()}, or all$alternatives, none", "none") { text ->
                Questions.readSome(optional, all)(text).also { answer -> known.checkCombination(answer.split(',').filter { it.isNotEmpty() }) }
            }
        }
        val sample = ask("sample", "Keep the sample pages? yes or no", if (hasSample) "yes" else "no") { text ->
            Questions.readYesNo(text).also { if (it == "yes" && !hasSample) throw SetupError("there is no packages/$SAMPLE here") }
        }
        val maintenance = ask("maintenance", "Keep the weekly maintenance of dependencies (Windows)? yes or no", "yes", Questions::readYesNo)
        return Product(
            name = name,
            id = id,
            platforms = platforms.split(',').map { key -> Platform.entries.first { it.key == key } }.toSet(),
            backend = backend,
            language = language.takeUnless { it == "system" }.orEmpty(),
            accounts = accounts.takeUnless { it == "auto" }.orEmpty(),
            modules = modules.split(',').filter { it.isNotEmpty() }.toSet() + if (sample == "yes") setOf(SAMPLE) else emptySet(),
            maintenance = maintenance == "yes",
        )
    }

    /** `field-notes` as a folder suggests the name `Field Notes`. */
    private fun defaultName(folder: String?): String = folder?.let { File(it).absoluteFile.normalize().name }.orEmpty()
        .split('-', '_', ' ').filter { it.isNotEmpty() }.joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }
        .let { words -> words.takeIf { runCatching { Questions.readName(it) }.isSuccess } ?: "My App" }

    private fun defaultId(name: String): String = "com.example.${Product.slug(name).replace('-', '_')}"
        .takeIf { runCatching { Questions.readId(it) }.isSuccess } ?: "com.example.app"

    private fun refuseFolder(folder: File) {
        // The rule tests read every source below this folder, and its git would see a repository inside.
        if (folder.startsWith(root)) throw SetupError("$folder is inside this repository. A product needs a folder outside, for example ${File(root.parentFile, folder.name)}")
        if (folder.exists() && !folder.isDirectory) throw SetupError("$folder is a file")
        if (folder.list().orEmpty().isNotEmpty()) throw SetupError("$folder is not empty. A product needs a new folder.")
    }

    private fun plan(product: Product, folder: File, files: ProjectFiles) = """
        |
        |  Folder      $folder (${files.paths.size} files)
        |  Name        ${product.name}, ${product.codeName} in the code
        |  Id          ${product.id}
        |  Platforms   ${product.platforms.joinToString { it.title }}
        |  Backend     ${product.backend.ifEmpty { "none, the app runs on fixture data" }}
        |  Accounts    ${product.accounts.ifEmpty { "auto" }}
        |  Language    ${product.language.ifEmpty { "that of the device" }}
        |  Modules     ${product.modules.joinToString().ifEmpty { "none" }}
        |  Maintenance ${if (product.maintenance) "weekly" else "none"}
        |
    """.trimMargin()

    /** A first index with the executable bits, which Windows cannot record by itself; committing is up to the user. */
    private fun startRepository(folder: File) {
        val scripts = listOf("gradlew", "scripts/setup.sh")
        val done = git(folder, "init", "--quiet", "--initial-branch=main") != null &&
            // The user's own git settings may ignore a file, but all of these belong to the product.
            git(folder, "add", "--all", "--force") != null &&
            git(folder, "update-index", "--chmod=+x", *scripts.toTypedArray()) != null
        out(
            if (done) "A git repository was started and everything is staged; commit it when you like."
            else "Git could not start a repository. Do it yourself, and record these as executable: ${scripts.joinToString()}",
        )
    }

    companion object {
        /** The module with the sample pages; it has a question of its own. */
        const val SAMPLE = "sample"
        private val VALUES = setOf("name", "id", "platforms", "backend", "accounts", "language", "packages")

        val OPTIONS = arrayOf(
            "    --name \"Field Notes\"                   name people see",
            "    --id com.example.field_notes            application id and base package; never changes after a release",
            "    --platforms android,desktop,ios         default all",
            "    --backend https://api.example.com       default none",
            "    --accounts auto|none|optional|required  default auto: required with a backend, none without",
            "    --language system|en|tr                 default system, the language of the device",
            "    --packages account,tenant,images        optional modules, or all that fit into one app; default none",
            "    --sample | --no-sample                  sample pages, default yes",
            "    --maintenance | --no-maintenance        weekly dependency maintenance, default yes",
            "    --no-git                                do not start a git repository",
            "    --yes                                   ask nothing",
        )

        /** The files git knows, or in a folder without git (a downloaded archive) those it would not ignore. */
        fun templateFiles(root: File): ProjectFiles {
            var reason = ""
            // In a worktree .git is a file. An incomplete copy of a repository is none for git.
            val isRepository = File(root, ".git").isFile || File(root, ".git/HEAD").isFile && File(root, ".git/refs").isDirectory
            val listed = if (isRepository) git(root, "ls-files", "-z") { reason = it } else {
                val index = Files.createTempDirectory("setup-git").toFile()
                try {
                    git(index, "init", "--quiet", "--bare", ".")
                    git(root, "--git-dir=$index", "--work-tree=$root", "ls-files", "-z", "--others", "--exclude-standard") { reason = it }
                } finally {
                    index.deleteRecursively()
                }
            } ?: throw SetupError("Git could not list the files of $root: $reason")
            return ProjectFiles.read(root, listed.split('\u0000').filter { it.isNotEmpty() && File(root, it).isFile })
        }
    }
}
