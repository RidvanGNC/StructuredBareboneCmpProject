package org.structured_barebone.tools.setup.product

import org.structured_barebone.tools.setup.FeatureTemplate
import org.structured_barebone.tools.setup.Modules
import org.structured_barebone.tools.setup.ProjectFiles
import org.structured_barebone.tools.setup.Regions
import org.structured_barebone.tools.setup.SetupError
import org.structured_barebone.tools.setup.git
import java.io.File
import java.util.Properties
import java.util.UUID
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Products made from the files of this repository. A test that fails here usually means that a change of the template needs
 * a mark (see "What a product does not get" in tools/setup/README.md).
 */
class NewProductTest {
    private val root = File("../..").canonicalFile
    private val folder = createTempDirectory("new-product-test").toFile()
    private val output = mutableListOf<String>()
    private val template by lazy { NewCommand.templateFiles(root) }

    @AfterTest
    fun cleanUp() {
        folder.deleteRecursively()
    }

    private fun create(vararg arguments: String, answers: List<String> = emptyList()) {
        val lines = ArrayDeque(answers)
        NewCommand(root, lines::removeFirstOrNull, output::add, openScreen = { null }).run(arguments.toList())
    }

    private fun createIn(name: String, vararg options: String): ProjectFiles {
        create(File(folder, name).path, "--yes", *options)
        return ProjectFiles.inFolder(File(folder, name))
    }

    /** Every link of a document leads to a file, and every module of the settings is there. */
    private fun assertWhole(files: ProjectFiles) {
        assertEquals(emptyList(), TemplateNames.findIn(files))
        assertEquals(emptyList(), files.texts().filter { Regions.conditions(it.second).isNotEmpty() }.map { it.first }, "marks left")
        val broken = files.texts().filter { it.first.endsWith(".md") }.flatMap { (path, text) ->
            Regex("""\]\(([^)#:\s]+)(?:#[^)]*)?\)""").findAll(text).map { it.groupValues[1] }
                .filter { link ->
                    val target = File("/" + path).parentFile.resolve(link).normalize().invariantSeparatorsPath.substringAfter('/')
                    target !in files.paths && !files.existsIn(target.trimEnd('/'))
                }.map { "$path: $it" }
        }
        assertEquals(emptyList(), broken, "links to files the product does not have")
        val missing = Regex("""(?m)^include\("([^"]+)"\)""").findAll(files.text("settings.gradle.kts")).map { it.groupValues[1].trim(':').replace(':', '/') }
            .filter { "$it/build.gradle.kts" !in files.paths }.toList()
        assertEquals(emptyList(), missing, "modules without a folder")
    }

    private fun properties(files: ProjectFiles) = Properties().apply { load(files.bytes("gradle.properties").inputStream()) }

    @Test
    fun aProductWithEverything() {
        val files = createIn("field-notes", "--name", "Çiçek Defteri", "--id", "com.acme.flower_book", "--packages", "all", "--backend", "https://api.example.com/", "--accounts", "optional", "--language", "tr")

        assertWhole(files)
        val values = properties(files)
        assertEquals("Çiçek Defteri", values["app.name"])
        assertEquals("com.acme.flower_book", values["app.id"])
        assertEquals("https://api.example.com", values["apiBaseUrl"])
        assertEquals("optional", values["accountMode"])
        assertEquals("tr", values["defaultLanguage"])
        UUID.fromString(values["desktop.upgradeUuid"] as String)
        assertContains(files.text("settings.gradle.kts"), "rootProject.name = \"CicekDefteri\"")
        assertContains(files.text("iosApp/Configuration/Config.xcconfig"), "PRODUCT_BUNDLE_IDENTIFIER=com.acme.flower-book\n")
        assertContains(files.paths, "androidApp/src/main/kotlin/com/acme/flower_book/application/MainActivity.kt")
        val modules = Modules(files)
        assertEquals(modules.names(), modules.names().filter(modules::isInstalled))
        assertTrue(modules.names().containsAll(listOf("account", "images", "tenant")))
        // It signs in another way than the account module, so an app has one of them.
        assertFalse("device" in modules.names())
        assertFalse("contracts/backend/v1.devices.json" in files.paths)
    }

    @Test
    fun aProductWithDevicesInsteadOfAccounts() {
        val files = createIn("kiosk", "--packages", "device,images,tenant", "--backend", "https://api.example.com", "--no-git")

        assertWhole(files)
        val modules = Modules(files)
        assertEquals(listOf("device", "images", "sample", "tenant"), modules.names().filter(modules::isInstalled).sorted())
        assertEquals(4, modules.names().size)
        assertContains(files.paths, "contracts/backend/v1.devices.json")
        val tests = files.paths.filter { it.startsWith("composeApp/src/jvmTest/") }.map { it.substringAfterLast('/') }
        assertContains(tests, "DeviceSignInTest.kt")
        assertFalse("AccountPackageTest.kt" in tests)
    }

    @Test
    fun aProductWithTwoWaysToSignInIsRefused() {
        val target = File(folder, "both")
        val error = assertFailsWith<SetupError> { create(target.path, "--yes", "--packages", "account,device") }
        assertContains(error.message!!, "--packages: packages/device and packages/account cannot be in one app")
        assertFalse(target.exists())
    }

    @Test
    fun aSmallProduct() {
        val files = createIn(
            "ledger", "--id", "net.example.ledger", "--platforms", "desktop", "--packages", "none", "--no-sample", "--no-maintenance", "--no-git",
        )

        assertWhole(files)
        assertEquals("Ledger", properties(files)["app.name"])
        assertEquals(emptyList(), Modules(files).names())
        val folders = files.paths.map { it.substringBefore('/') }.toSet()
        assertFalse("androidApp" in folders || "iosApp" in folders || "packages" in folders)
        assertFalse(".claude" in File(folder, "ledger").list().orEmpty())
        // As a downloaded archive: git still says which files belong to it.
        assertFalse(File(folder, "ledger/.git").exists())
        assertEquals(files.paths, NewCommand.templateFiles(File(folder, "ledger")).paths)
        // act (tools/ci) copies no empty folders, and without .git/refs it is no repository for git.
        File(folder, "ledger/.git").mkdirs()
        File(folder, "ledger/.git/HEAD").writeText("ref: refs/heads/main\n")
        assertEquals(files.paths, NewCommand.templateFiles(File(folder, "ledger")).paths)
        val workflows = files.text(".github/workflows/ci.yml") + files.text(".github/workflows/release.yml")
        listOf("androidApp", "xcodebuild", "variants", "KEYSTORE", "- android").forEach { assertFalse(it in workflows, it) }
        assertContains(workflows, ":desktopApp:compileKotlinJvm")
        listOf("APK", "keystore", "signing key").forEach { assertFalse(it in files.text("docs/release.md") + files.text(".github/workflows/release.yml"), it) }
        assertEquals(emptyList(), files.texts().filter { Regex("""setup\S* new\b""").containsMatchIn(it.second) }.map { it.first }, "a product has no `new`")
    }

    @Test
    fun everyChoiceOfPlatformsIsWhole() {
        for (choice in 1..7) {
            val platforms = Platform.entries.filterIndexed { index, _ -> choice shr index and 1 == 1 }.toSet()
            val product = Product("Field Notes", "com.example.field_notes", platforms, "", "", "", emptySet(), maintenance = choice % 2 == 0)
            val files = ProductFiles(product).from(template)

            assertWhole(files)
            assertEquals(platforms, Platform.entries.filter { files.existsIn("${it.key}App") }.toSet())
        }
    }

    @Test
    fun aProductNeverTouchesTheDataOfOldTemplateInstallations() {
        val files = ProductFiles(Product("Notes", "com.example.notes", Platform.entries.toSet(), "", "", "", emptySet(), true)).from(template)

        assertEquals(emptyList(), files.texts().filter { Regex("(?i)adopt\\w*legacy|legacyDesktop").containsMatchIn(it.second) }.map { it.first })
        assertContains(files.paths, "data/src/jvmTest/kotlin/com/example/notes/data/implementation/DesktopStorageTest.kt")
    }

    @Test
    fun everyProductHasItsOwnInstallerCode() {
        val codes = listOf("a", "b").map { properties(createIn(it, "--no-git"))["desktop.upgradeUuid"] }
        assertEquals(2, codes.toSet().size)
    }

    @Test
    fun onlyTrackedFilesAreTakenAndTheyKeepTheirBytes() {
        val files = createIn("notes")
        assertFalse("local.properties" in files.paths)
        assertFalse("iosApp/Configuration/Generated.xcconfig" in files.paths)
        for (path in listOf("gradle/wrapper/gradle-wrapper.jar", "gradlew", "gradlew.bat")) {
            assertContentEquals(File(root, path).readBytes(), files.bytes(path), path)
        }
        val executable = git(File(folder, "notes"), "ls-files", "--stage").orEmpty().lines().filter { it.startsWith("100755") }.map { it.substringAfter('\t') }
        assertEquals(listOf("gradlew", "scripts/setup.sh"), executable)
    }

    /** Git would leave the code out of the repository, and the commands would not see it. */
    @Test
    fun noPartOfAPackageIsAFolderGitIgnores() {
        val ignored = File(root, ".gitignore").readLines().mapNotNull { Regex("""(?:\*\*/)?([A-Za-z0-9_]+)/?""").matchEntire(it.trim())?.groupValues?.get(1) }
        assertContains(ignored, "build")
        for (name in ignored.map { it.lowercase() }) {
            assertFailsWith<SetupError>(name) { Questions.readId("com.example.$name") }
            assertFailsWith<SetupError>(name) { FeatureTemplate.checkName(name) }
        }
    }

    @Test
    fun aNameThatIsNoPackageHasADefaultIdAllTheSame() {
        for (name in listOf("New", "Build")) assertEquals("com.example.app", properties(createIn(name, "--no-git"))["app.id"])
    }

    @Test
    fun everyFileOfTheProductIsStaged() {
        createIn("notes")
        val target = File(folder, "notes")
        val written = target.walkTopDown().onEnter { it.name != ".git" }.filter { it.isFile }.map { it.relativeTo(target).invariantSeparatorsPath }
        assertEquals(written.toSet(), git(target, "ls-files", "-z").orEmpty().split('\u0000').filter { it.isNotEmpty() }.toSet())
    }

    /** The rule tests of the template read every source below its folder. */
    @Test
    fun aProductInsideTheTemplateIsRefused() {
        val inside = File(root, "build/new-product-test")
        try {
            assertContains(assertFailsWith<SetupError> { create(inside.path, "--yes") }.message!!, "inside")
            assertFalse(inside.exists())
        } finally {
            inside.deleteRecursively()
        }
    }

    @Test
    fun nothingIsWrittenWhenSomethingIsWrong() {
        val target = File(folder, "target")
        val wrong = listOf(
            listOf("--id", "notes"), listOf("--platforms", "web"), listOf("--packages", "shop"), listOf("--unknown"), listOf("--name"),
            listOf("--backend", "http://example.com"), listOf("--language", "xx"), listOf("--accounts", "some"), listOf("second"),
        )
        assertContains(assertFailsWith<SetupError> { create(target.path, "--id", "notes") }.message!!, "--id: ")
        wrong.forEach { options -> assertFailsWith<SetupError>(options.joinToString(" ")) { create(target.path, "--yes", *options.toTypedArray()) } }
        create(target.path, "--yes", "--dry-run")
        assertFalse(target.exists())

        val used = File(target, "notes.txt").apply { parentFile.mkdirs(); writeText("mine") }
        assertContains(assertFailsWith<SetupError> { create(target.path, "--yes") }.message!!, "not empty")
        assertEquals(listOf(used), target.listFiles()?.toList())
    }

    @Test
    fun aNameTheToolDoesNotKnowStopsIt() {
        val changed = template.copy()
        // Another spelling than those in TemplateNames.
        changed.write("docs/new.md", "one\nBARE" + "BONE\n")
        val product = Product("Notes", "com.example.notes", Platform.entries.toSet(), "", "", "", emptySet(), true)
        assertContains(assertFailsWith<SetupError> { ProductFiles(product).from(changed) }.message!!, "docs/new.md:2")
    }

    @Test
    fun theQuestionsCoverEveryOption() {
        val target = File(folder, "asked")
        val answers = listOf("Field Notes", "com.example.field_notes", "android,ios", "none", "auto", "en", "account", "no", "no", "yes")

        create(target.path, answers = answers)

        val files = ProjectFiles.inFolder(target)
        assertWhole(files)
        assertEquals(listOf("account"), Modules(files).names())
        assertEquals("en", properties(files)["defaultLanguage"])
        assertFalse(files.existsIn("desktopApp"))

        create(File(folder, "refused").path, answers = answers.dropLast(1) + "no")
        assertFalse(File(folder, "refused").exists())
    }
}
