package org.structured_barebone.tools.setup.product

import org.structured_barebone.tools.setup.Modules
import org.structured_barebone.tools.setup.ProjectFiles
import org.structured_barebone.tools.setup.SetupError
import org.structured_barebone.tools.setup.git
import java.io.File
import java.nio.file.Files

/**
 * `new`: asks what a product needs and writes it into a new folder. This repository is only read.
 *
 * @param openScreen the terminal for the [Menu], or null where there is none; the questions then come line by line.
 */
class NewCommand(
    private val root: File,
    private val readLine: () -> String? = System.console()?.let { console -> { console.readLine() } } ?: ::readlnOrNull,
    private val out: (String) -> Unit = ::println,
    private val openScreen: () -> Screen? = TerminalScreen::open,
) {
    fun run(arguments: List<String>) {
        val (words, options) = parse(arguments)
        if (words.size > 1) throw SetupError("One folder only: ${words.joinToString(" ")}")
        val yes = "yes" in options
        val dryRun = "dry-run" in options

        val template = templateFiles(root)
        val questions = ProductQuestions(root, template, words.firstOrNull())
        val given = questions.given(options + words.take(1).associateBy { ProductQuestions.FOLDER })
        val screen = if (yes || "plain" in options) null else openScreen()
        val answers = when (screen) {
            null -> askLineByLine(questions, given, readLine.takeUnless { yes })
            else -> screen.use { Menu(it, logo(), dryRun).ask(given, questions::list) } ?: return out("Nothing was written.")
        }
        val product = questions.product(answers)
        val folder = File(answers.getValue(ProductQuestions.FOLDER))

        val files = ProductFiles(product).from(template)
        out(plan(product, folder, files))
        if (dryRun) return out("Nothing was written (--dry-run).")
        if (!yes && screen == null) {
            val create = Questions(readLine, out).answer(Question("", "Create it? yes or no", "yes", Questions::readYesNo))
            if (create == "no") return out("Nothing was written.")
        }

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
                key in setOf("yes", "dry-run", "no-git", "plain") -> options[key] = ""
                key in setOf("sample", "maintenance") -> options[key] = "yes"
                key in setOf("no-sample", "no-maintenance") -> options[key.removePrefix("no-")] = "no"
                else -> throw SetupError("Unknown option: $argument. See: scripts/setup.sh help")
            }
        }
        return words to options
    }

    private fun askLineByLine(questions: ProductQuestions, given: Map<String, String>, readLine: (() -> String?)?): Map<String, String> {
        val asker = Questions(readLine, out)
        val answers = given.toMutableMap()
        while (true) {
            val question = questions.list(answers).firstOrNull { it.key !in answers } ?: return answers
            answers[question.key] = asker.answer(question)
        }
    }

    private fun logo(): Logo? = File(root, "docs/images/logo.svg").takeIf { it.isFile }?.let { Logo(it.readText()) }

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
            "    --plain                                 ask line by line instead of showing the menu",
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
