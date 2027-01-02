package org.structured_barebone.tools.setup.product

import org.structured_barebone.tools.setup.Modules
import org.structured_barebone.tools.setup.ProjectFiles
import org.structured_barebone.tools.setup.product.Key.Special.BACKSPACE
import org.structured_barebone.tools.setup.product.Key.Special.CANCEL
import org.structured_barebone.tools.setup.product.Key.Special.DELETE
import org.structured_barebone.tools.setup.product.Key.Special.DOWN
import org.structured_barebone.tools.setup.product.Key.Special.ENTER
import org.structured_barebone.tools.setup.product.Key.Special.ESCAPE
import org.structured_barebone.tools.setup.product.Key.Special.UP
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MenuTest {
    private class FakeScreen(private val keys: ArrayDeque<Key?>, override val width: Int = 100, override val height: Int = 40, override val colors: Boolean = false) : Screen {
        val pages = mutableListOf<List<String>>()
        var closed = false

        override fun draw(lines: List<String>) {
            pages += lines
        }

        override fun read(): Key? = keys.removeFirst()

        override fun close() {
            closed = true
        }
    }

    private val root = File("../..").canonicalFile
    private val folder = createTempDirectory("menu-test").toFile()
    private val questions by lazy { ProductQuestions(root, NewCommand.templateFiles(root), File(folder, "field-notes").path) }
    private val given = mapOf(ProductQuestions.FOLDER to File(folder, "field-notes").path)
    private val logo = Logo(File(root, "docs/images/logo.svg").readText())

    @AfterTest
    fun cleanUp() {
        folder.deleteRecursively()
    }

    private fun typed(text: String): Array<Key> = text.map { Key.Typed(it) }.toTypedArray()

    private fun ask(vararg keys: Key?): Pair<Map<String, String>?, FakeScreen> {
        val screen = FakeScreen(ArrayDeque(keys.toList()))
        return Menu(screen, null).ask(given, questions::list) to screen
    }

    /** The start page, [count] accepted defaults, and the last page. */
    private fun enter(count: Int): Array<Key> = Array(count) { ENTER }

    @Test
    fun enterAloneGivesTheSameAsTheDefaults() {
        val (answers, screen) = ask(*enter(11))

        val defaults = mutableMapOf<String, String>().apply {
            putAll(given)
            questions.list(emptyMap()).forEach { question -> getOrPut(question.key) { question.read(question.default) } }
        }
        assertEquals<Map<String, String>?>(defaults, answers)
        assertContains(screen.pages[1].joinToString("\n"), "Question 1/9")
        assertContains(screen.pages.last().joinToString("\n"), "Summary")
    }

    @Test
    fun theKeysChooseAndType() {
        val (answers, _) = ask(
            ENTER,
            BACKSPACE, *typed("x"), ENTER,
            DELETE, *typed("com.acme.notes"), ENTER,
            DOWN, Key.Typed(' '), ENTER,
            *typed("https://api.example.com/"), ENTER,
            UP, ENTER,
            Key.Typed('2'), ENTER,
            Key.Typed(' '), UP, Key.Typed(' '), ENTER,
            DOWN, ENTER,
            ENTER,
            ENTER,
        )

        val product = questions.product(assertNotNull(answers))
        assertEquals("Field Notex", product.name)
        assertEquals("com.acme.notes", product.id)
        assertEquals(setOf(Platform.ANDROID, Platform.IOS), product.platforms)
        assertEquals("https://api.example.com", product.backend)
        assertEquals("required", product.accounts)
        assertEquals("en", product.language)
        assertEquals(setOf("account", "tenant"), product.modules)
        assertTrue(product.maintenance)
    }

    @Test
    fun aWrongAnswerStaysOnThePageAndSaysWhy() {
        val (answers, screen) = ask(ENTER, DELETE, ENTER, *typed("Notes"), *enter(10))

        assertEquals("Notes", answers?.get("name"))
        assertContains(screen.pages[3].joinToString("\n"), "A name has 1 to 40 characters")
        assertFalse("A name has" in screen.pages[4].joinToString("\n"))
    }

    @Test
    fun modulesThatExcludeEachOtherAreRefusedOnThePage() {
        val (answers, screen) = ask(*enter(7), Key.Typed(' '), DOWN, Key.Typed(' '), ENTER, Key.Typed(' '), *enter(4))

        assertEquals("account", answers?.get("packages"))
        assertTrue(screen.pages.any { page -> "cannot be in one app" in page.joinToString(" ") })
    }

    /** A new name changes the suggested id, and not an id the user has typed. */
    @Test
    fun goingBackKeepsWhatWasTypedAndMakesSuggestionsAgain() {
        val (suggested, _) = ask(ENTER, ENTER, ENTER, ESCAPE, ESCAPE, DELETE, *typed("Ledger"), *enter(10))
        assertEquals("com.example.ledger", suggested?.get("id"))

        val (kept, _) = ask(ENTER, ENTER, DELETE, *typed("com.acme.x"), ENTER, ESCAPE, ESCAPE, DELETE, *typed("Ledger"), *enter(10))
        assertEquals("Ledger" to "com.acme.x", kept?.let { it["name"] to it["id"] })

        // From the first question back to the start page, and from the last page with its second choice.
        assertNotNull(ask(ENTER, ESCAPE, *enter(10), DOWN, ENTER, ENTER, ENTER).first)
    }

    /** Esc on an unfinished page is for looking at an earlier answer, not for losing this one. */
    @Test
    fun goingBackKeepsAnUnfinishedPage() {
        val (typed, _) = ask(ENTER, ENTER, DELETE, *typed("com.acme.half"), ESCAPE, *enter(10))
        assertEquals("com.acme.half", typed?.get("id"))

        // Two modules that exclude each other are no answer, but still what the user has ticked.
        val (picked, screen) = ask(*enter(7), Key.Typed(' '), DOWN, Key.Typed(' '), ESCAPE, ENTER, ENTER, Key.Typed(' '), *enter(4))
        assertEquals("device", picked?.get("packages"))
        assertEquals(3, screen.pages.count { page -> page.count { "[x]" in it } == 2 && page.any { "Device" in it } }, "ticked, back again, refused")
    }

    @Test
    fun aFolderBelowTheHomeFolderCanBeTypedWithATilde() {
        fun read(text: String) = questions.list(emptyMap()).first { it.key == ProductQuestions.FOLDER }.read(text)
        assertEquals(File(System.getProperty("user.home"), "no-such-folder/notes").path, read("~/no-such-folder/notes"))
        assertEquals("~notes", File(read(File(folder, "~notes").path)).name)
    }

    @Test
    fun leavingGivesNoAnswers() {
        assertNull(ask(ESCAPE).first)
        assertNull(ask(ENTER, ENTER, CANCEL).first)
        assertNull(ask(*enter(10), UP, ENTER).first)
    }

    @Test
    fun aNewSizeDrawsThePageAgain() {
        val (answers, screen) = ask(ENTER, *typed("x"), null, *enter(10))
        assertEquals("Field Notesx", answers?.get("name"))
        assertEquals(screen.pages[2], screen.pages[3])
    }

    @Test
    fun everyPageFitsTheWindow() {
        for ((width, height) in listOf(80 to 24, 60 to 20, 120 to 50)) {
            val screen = FakeScreen(ArrayDeque(enter(11).toList()), width, height)
            Menu(screen, logo).ask(given, questions::list)
            screen.pages.forEach { page ->
                assertTrue(page.size < height, "${page.size} lines at $width x $height:\n${page.joinToString("\n")}")
                page.forEach { assertTrue(it.length <= width, "wider than $width: $it") }
            }
        }
    }

    @Test
    fun theLogoIsOnTheStartPageWhereItFits() {
        fun startPage(width: Int, height: Int, colors: Boolean) =
            FakeScreen(ArrayDeque(listOf(ESCAPE)), width, height, colors).also { Menu(it, logo).ask(given, questions::list) }.pages.single()

        assertEquals(56 to 17, logo.width to logo.height)
        assertEquals(logo.height, logo.lines().size)
        assertTrue(startPage(100, 40, colors = true).any { "▀" in it })
        assertFalse(startPage(100, 20, colors = true).any { "▀" in it })
        assertFalse(startPage(100, 40, colors = false).any { "▀" in it || "\u001B" in it })
    }

    @Test
    fun everyOptionalModuleSaysWhatItIsFor() {
        val page = questions.list(emptyMap()).first { it.key == "packages" }.page
        assertEquals(emptyList(), page.choices.orEmpty().filter { it.detail.isEmpty() }.map { it.value }, "add them to MODULES in ProductQuestions.kt")
    }

    @Test
    fun theMenuMakesTheProduct() {
        val target = File(folder, "ledger")
        val screen = FakeScreen(ArrayDeque(enter(11).toList()))
        val output = mutableListOf<String>()
        NewCommand(root, { error("the menu asks") }, output::add) { screen }.run(listOf(target.path, "--no-git"))

        assertTrue(screen.closed)
        assertEquals(listOf("sample"), Modules(ProjectFiles.inFolder(target)).names())
        assertContains(output.joinToString("\n"), "Done.")

        val cancelled = FakeScreen(ArrayDeque(listOf(ESCAPE)))
        NewCommand(root, { null }, output::add) { cancelled }.run(listOf(File(folder, "other").path))
        assertTrue(cancelled.closed)
        assertFalse(File(folder, "other").exists())
        assertEquals("Nothing was written.", output.last())
    }
}
