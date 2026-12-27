package org.structured_barebone.tools.setup.product

import org.structured_barebone.tools.setup.SetupError
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class QuestionsTest {
    private fun product(name: String, id: String = "com.example.some_app") =
        Product(name, id, Platform.entries.toSet(), "", "", "", emptySet(), maintenance = true)

    @Test
    fun theNameGivesTheNameInTheCode() {
        assertEquals("FieldNotes" to "field-notes", product("Field Notes").run { codeName to slug })
        assertEquals("CicekIsiklari" to "cicek-isiklari", product("Çiçek ışıkları").run { codeName to slug })
        // Not a name for a class: the id decides.
        assertEquals("SomeApp" to "some-app", product("2048").run { codeName to slug })
        assertEquals("SomeApp" to "some-app", product("Заметки").run { codeName to slug })
        assertEquals("SomeApp" to "some-app", product("Мои Notes").run { codeName to slug })
    }

    @Test
    fun invalidAnswersAreRefused() {
        fun refused(read: (String) -> String, vararg texts: String) =
            texts.forEach { assertFailsWith<SetupError>("'$it'") { read(it) } }

        refused(Questions::readName, "", " \n", "a\"b", "a\\b", "\$a", "<a>", "Tom & Ann", "x".repeat(41), "Structured Barebone CMP", "my cmp-project", "...", "- -")
        refused(
            Questions::readId, "", "notes", "com.Example.app", "com..app", "com.example.", "com.2go.app", "com.my-app.x", "com.new.app", "com.example.object",
            "org.structured_barebone.cmp_project", "a." + "b".repeat(80), "com.example.build", "com.aux.app",
        )
        refused(
            Questions::readBackend, "api.example.com", "ftp://example.com", "http://example.com", "https://user:secret@example.com", "https://example.com?key=1",
            "https://exa mple.com", "https://",
        )
        refused(Questions.readOne(listOf("system", "en")), "", "de")
        refused(Questions.readSome(listOf("account", "tenant")), "account,shop")
        refused(Questions::readYesNo, "", "maybe")
    }

    @Test
    fun validAnswersAreNormalized() {
        assertEquals("https://api.example.com/base", Questions.readBackend("https://api.example.com/base/"))
        assertEquals("http://localhost:5080", Questions.readBackend("http://localhost:5080"))
        assertEquals("", Questions.readBackend("none"))
        assertEquals("account,tenant", Questions.readSome(listOf("account", "tenant"))("tenant, account"))
        assertEquals("account,tenant", Questions.readSome(listOf("account", "tenant"))("all"))
        assertEquals("account", Questions.readSome(listOf("account", "device"), all = listOf("account"))("all"))
        assertEquals("device", Questions.readSome(listOf("account", "device"), all = listOf("account"))("device"))
        assertEquals("", Questions.readSome(emptyList())("all"))
        assertEquals("no", Questions.readYesNo("N"))
    }

    @Test
    fun aWrongAnswerIsAskedAgainAndAnEmptyOneIsTheDefault() {
        val output = mutableListOf<String>()
        val lines = ArrayDeque(listOf("maybe", ""))
        val questions = Questions(emptyMap(), lines::removeFirstOrNull, output::add)
        val question = Question("sample", "Keep it?", "yes", Questions::readYesNo)

        assertEquals("yes", questions.answer(question))
        assertEquals(listOf("Keep it? [yes]: ", "  yes or no", "Keep it? [yes]: "), output)
        assertContains(assertFailsWith<SetupError> { questions.answer(question) }.message!!, "--yes")
    }

    @Test
    fun anOptionIsNotAskedAndNamedWhenItIsWrong() {
        val questions = Questions(mapOf("id" to "notes"), { error("nothing to ask") }) {}
        assertContains(assertFailsWith<SetupError> { questions.answer(Question("id", "", "", Questions::readId)) }.message!!, "--id: ")
    }
}
