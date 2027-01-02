package org.structured_barebone.tools.setup.product

import org.structured_barebone.tools.setup.Modules
import org.structured_barebone.tools.setup.ProjectFiles
import org.structured_barebone.tools.setup.SetupError
import java.io.File
import java.util.Locale

/**
 * What the `new` command asks, in this order, for the questions line by line as well as for the [Menu].
 *
 * @param folder what the user gave as the folder of the product; it suggests a name.
 */
class ProductQuestions(private val root: File, template: ProjectFiles, private val folder: String?) {
    private val known = Modules(template)
    private val available = known.names()
    private val optional = available - SAMPLE
    private val combinable = known.combinable() - SAMPLE
    private val hasSample = SAMPLE in available
    private val languages = listOf("system", "en") + template.paths
        .mapNotNull { Regex("""^composeApp/src/commonMain/composeResources/values-([^/]+)/strings\.xml$""").find(it)?.groupValues?.get(1) }

    /** The values of the questions the user has answered with [options]. */
    fun given(options: Map<String, String>): Map<String, String> {
        val given = mutableMapOf<String, String>()
        list(emptyMap()).filter { it.key in options }.forEach { question ->
            given[question.key] = try {
                question.read(options.getValue(question.key).trim())
            } catch (e: SetupError) {
                throw if (question.key == FOLDER) e else SetupError("--${question.key}: ${e.message}")
            }
        }
        return given
    }

    /** All questions. A default may depend on the [answers] before it. */
    fun list(answers: Map<String, String>): List<Question> {
        val name = answers["name"] ?: defaultName()
        val id = answers["id"] ?: defaultId(name)
        val alternatives = (optional - combinable.toSet()).ifEmpty { null }?.let { " (without ${it.joinToString()})" }.orEmpty()
        return listOf(
            Question(
                "name", "Name people see", defaultName(), Questions::readName,
                MenuPage("What is the app called?", "Name", "The name people see. The name in the code is made from it."),
            ),
            Question(
                "id", "Application id and base package", defaultId(name), Questions::readId,
                MenuPage("Which id does it have?", "Id", "Like a web address backwards, and also the base package of the code. It never changes after the first release."),
            ),
            Question(
                FOLDER, "Folder", File(root.parentFile, Product.slug(name, id)).path, ::readFolder,
                MenuPage("Where should it go?", "Folder", "A new or empty folder outside this repository."),
            ),
            Question(
                "platforms", "Platforms, separated by commas: android, desktop, ios", "all",
                { text -> Questions.readSome(Platform.entries.map { it.key })(text).ifEmpty { throw SetupError("at least one platform") } },
                MenuPage(
                    "Which platforms?", "Platforms", "The others are left out; the shared code stays ready for them.",
                    listOf(Platform.ANDROID to "APK and AAB", Platform.DESKTOP to "MSI installer", Platform.IOS to "Building it needs a Mac")
                        .map { (platform, detail) -> Choice(platform.key, platform.title, detail) },
                    many = true,
                ),
            ),
            Question(
                "backend", "Backend address, or none", "none", Questions::readBackend,
                MenuPage("Is there a backend?", "Backend", "Its address, such as https://api.example.com. Leave it empty to start with sample data; it can be set later."),
            ),
            Question(
                "accounts", "Accounts: auto (required with a backend, none without), none, optional, required", "auto",
                Questions.readOne(listOf("auto", "none", "optional", "required")),
                MenuPage(
                    "Do people sign in?", "Accounts", "Sign-in with an email address and a password.",
                    listOf(
                        Choice("auto", "Automatic", "Required with a backend, none without"),
                        Choice("none", "No", "Nobody signs in"),
                        Choice("optional", "Optional", "The app also works without signing in"),
                        Choice("required", "Required", "The app opens after signing in"),
                    ),
                ),
            ),
            Question(
                "language", "First language: ${languages.joinToString()} (system follows the device)", "system", Questions.readOne(languages),
                MenuPage(
                    "Which language comes first?", "First language", "People can change it in the app.",
                    languages.map { if (it == "system") Choice(it, "That of the device") else Choice(it, Locale.forLanguageTag(it).getDisplayLanguage(Locale.ENGLISH)) },
                ),
            ),
            Question(
                "packages", "Optional modules, separated by commas: ${optional.joinToString()}, or all$alternatives, none", "none",
                { text -> Questions.readSome(optional, combinable)(text).also { answer -> known.checkCombination(answer.split(',').filter { it.isNotEmpty() }) } },
                MenuPage(
                    "Which optional modules?", "Modules", "Not sure? Choose none. What you leave out can be copied from here later.",
                    optional.map { Choice(it, it.replaceFirstChar { first -> first.uppercase() }, MODULES[it].orEmpty()) }, many = true,
                ),
            ),
            Question(
                SAMPLE, "Keep the sample pages? yes or no", if (hasSample) "yes" else "no",
                { text -> Questions.readYesNo(text).also { if (it == "yes" && !hasSample) throw SetupError("there is no packages/$SAMPLE here") } },
                MenuPage("Keep the sample pages?", "Sample pages", "They show how a page, a list and a form are made. One command removes them later.", yesNo("Something to look at from the start", "An empty app")),
            ),
            Question(
                "maintenance", "Keep the weekly maintenance of dependencies (Windows)? yes or no", "yes", Questions::readYesNo,
                MenuPage("Keep the weekly maintenance?", "Maintenance", "A tool for Windows that prepares tested updates of the libraries once a week.", yesNo("Updates as one tested commit a week", "You update the libraries yourself")),
            ),
        )
    }

    /** @param answers one to every question. */
    fun product(answers: Map<String, String>) = Product(
        name = answers.getValue("name"),
        id = answers.getValue("id"),
        platforms = answers.getValue("platforms").split(',').map { key -> Platform.entries.first { it.key == key } }.toSet(),
        backend = answers.getValue("backend"),
        language = answers.getValue("language").takeUnless { it == "system" }.orEmpty(),
        accounts = answers.getValue("accounts").takeUnless { it == "auto" }.orEmpty(),
        modules = answers.getValue("packages").split(',').filter { it.isNotEmpty() }.toSet() + if (answers[SAMPLE] == "yes") setOf(SAMPLE) else emptySet(),
        maintenance = answers["maintenance"] == "yes",
    )

    private fun yesNo(yes: String, no: String) = listOf(Choice("yes", "Yes", yes), Choice("no", "No", no))

    /** `field-notes` as a folder suggests the name `Field Notes`. */
    private fun defaultName(): String = folder?.let { File(it).absoluteFile.normalize().name }.orEmpty()
        .split('-', '_', ' ').filter { it.isNotEmpty() }.joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }
        .let { words -> words.takeIf { runCatching { Questions.readName(it) }.isSuccess } ?: "My App" }

    private fun defaultId(name: String): String = "com.example.${Product.slug(name).replace('-', '_')}"
        .takeIf { runCatching { Questions.readId(it) }.isSuccess } ?: "com.example.app"

    private fun readFolder(text: String): String {
        if (text.isEmpty()) throw SetupError("a folder is needed")
        // In the menu no shell has replaced the ~.
        val path = Regex("""^~(?=$|[/\\])""").replace(text) { System.getProperty("user.home") }
        val folder = runCatching { File(path).toPath().toAbsolutePath().normalize().toFile() }.getOrElse { throw SetupError("$text is not the path of a folder") }
        // The rule tests read every source below this folder, and its git would see a repository inside.
        if (folder.startsWith(root)) throw SetupError("$folder is inside this repository. A product needs a folder outside, for example ${File(root.parentFile, folder.name)}")
        if (folder.exists() && !folder.isDirectory) throw SetupError("$folder is a file")
        if (folder.list().orEmpty().isNotEmpty()) throw SetupError("$folder is not empty. A product needs a new folder.")
        return folder.path
    }

    companion object {
        const val FOLDER = "folder"

        /** The module with the sample pages; it has a question of its own. */
        private const val SAMPLE = "sample"

        /** What the modules are for, in the menu. */
        private val MODULES = mapOf(
            "account" to "Registration, password reset, sessions, deleting the account",
            "device" to "Sign-in with the key of a paired device; not together with Account",
            "images" to "Pictures from a server, with a cache",
            "tenant" to "Several organizations, each with its own features",
        )
    }
}
