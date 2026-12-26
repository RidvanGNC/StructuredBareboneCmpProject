package org.structured_barebone.tools.setup

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The commands on a real folder with a git repository. */
class CommandsTest {
    private val root = createTempDirectory("setup-commands-test").toFile()
    private val output = mutableListOf<String>()

    @BeforeTest
    fun createProject() {
        val files = mapOf(
            "settings.gradle.kts" to "include(\":composeApp\")\n",
            "composeApp/build.gradle.kts" to "kotlin { sourceSets {\n    commonMain.dependencies {\n        implementation(project(\":data\"))\n    }\n} }\n",
            "composeApp/src/commonMain/kotlin/com/example/InstalledFeatures.kt" to
                "import com.example.navigation.AppFeatures\n\nval installedFeatures = AppFeatures(\n    features = emptyList(),\n)\n",
            ".gitignore" to "build/\n",
        )
        // As a checkout on Windows has them.
        files.forEach { (path, text) -> File(root, path).apply { parentFile.mkdirs(); writeText(text.replace("\n", "\r\n")) } }
        assertNotNull(git(root, "init", "--quiet"))
        assertNotNull(git(root, "config", "core.autocrlf", "false"))
        commit()
    }

    @AfterTest
    fun cleanUp() {
        root.deleteRecursively()
    }

    private fun commit() {
        assertNotNull(git(root, "add", "--all"))
        assertNotNull(git(root, "-c", "user.name=test", "-c", "user.email=test@example.com", "-c", "commit.gpgsign=false", "commit", "--quiet", "-m", "x"))
    }

    private fun status() = git(root, "status", "--porcelain")

    private fun module(vararg arguments: String) = ModuleCommand(root, output::add).run(arguments.toList())
    private fun feature(vararg arguments: String) = FeatureCommand(root, output::add).run(arguments.toList())

    @Test
    fun aDryRunWritesNothing() {
        feature("new", "notes", "--dry-run")

        assertEquals("", status())
        assertContains(output, "+ packages/notes/README.md")
        assertTrue(output.any { "    + include(\":packages:notes\")" in it }, output.joinToString("\n"))
    }

    @Test
    fun addingAndRemovingLeaveNoDifference() {
        feature("new", "notes")
        module("remove", "notes")
        commit()

        module("add", "notes")
        assertTrue(status()!!.isNotEmpty())
        module("list")
        assertEquals("notes                installed", output.last())

        module("remove", "notes")
        assertEquals("", status())
    }

    @Test
    fun workThatIsNotCommittedIsNotDeleted() {
        feature("new", "notes")
        assertContains(assertFailsWith<SetupError> { module("remove", "notes", "--delete") }.message!!, "not committed")
        commit()

        val own = File(root, "packages/notes/src/Own.kt").apply { writeText("own") }
        assertContains(assertFailsWith<SetupError> { module("remove", "notes", "--delete") }.message!!, "Own.kt")
        assertTrue(own.isFile)
        own.delete()

        File(root, "packages/notes/build/output.txt").apply { parentFile.mkdirs(); writeText("built") }
        module("remove", "notes", "--delete", "--dry-run")
        assertTrue(File(root, "packages/notes/README.md").isFile)

        module("remove", "notes", "--delete")
        assertFalse(File(root, "packages/notes").exists())
        assertEquals("", git(root, "diff", "HEAD~1", "--stat"), "nothing of the module is left")
    }

    @Test
    fun aRefusalOfGitIsPassedOn() {
        feature("new", "notes")
        File(root, ".git").deleteRecursively()
        File(root, ".git").writeText("no repository")

        assertContains(assertFailsWith<SetupError> { module("remove", "notes", "--delete") }.message!!, "fatal: ")
        assertTrue(File(root, "packages/notes/README.md").isFile)
    }

    @Test
    fun wrongArgumentsAreExplained() {
        listOf(listOf("add"), listOf("add", "a", "b"), listOf("install", "a"), emptyList()).forEach {
            assertContains(assertFailsWith<SetupError> { module(*it.toTypedArray()) }.message!!, "Usage")
        }
        assertFailsWith<SetupError> { module("add", "notes", "--delete") }
        assertFailsWith<SetupError> { feature("notes") }
    }
}
