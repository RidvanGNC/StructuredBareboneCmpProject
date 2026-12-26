package org.structured_barebone.navigation

import kotlinx.serialization.Serializable
import org.structured_barebone.data.client.AccountMode
import org.structured_barebone.data.client.AppConfig
import org.structured_barebone.feature.FeatureModule
import org.structured_barebone.shared.model.AppMessages
import org.structured_barebone.shared.model.CodedText
import org.structured_barebone.shared.model.TextCodes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Which links the app takes and what it reads from them. What happens then is in `LinksInAppTest`. */
class AppLinksTest {
    @Serializable
    data object Home

    enum class Tab { NEW, OLD }

    @Serializable
    data class Note(val id: Int)

    @Serializable
    data object NewNote

    @Serializable
    data class Text(val name: String)

    @Serializable
    data class Folder(val name: String, val archived: Boolean, val tab: Tab, val size: Long, val sort: String = "name") {
        init {
            require(size >= 0)
        }
    }

    private val base = AppFeature(
        FeatureModule("base", "1"),
        pages = listOf(
            page<Home> { _, _ -> },
            page<Note>(links = listOf("/notes/{id}", "/n/{id}")) { _, _ -> },
            page<NewNote>(links = listOf("/notes/new")) { _, _ -> },
            page<Folder>(links = listOf("/folders/{name}/{archived}/{tab}/{size}")) { _, _ -> },
        ),
        startPage = Home,
        signInLinks = listOf("/reset-password"),
    )
    private val messages = AppMessages()
    private val backend = AppConfig("https://api.test", linkHost = "app.test", linkScheme = "exampleapp")

    private fun links(config: AppConfig = backend) = AppLinks(AppFeatures(base), config, messages)

    private fun pageOf(link: String): Any? = links().run {
        open(link)
        page.value
    }

    private fun refusal() = (messages.current.value?.content as CodedText?)?.code

    private fun assertRefused(link: String, config: AppConfig = backend) {
        messages.dismiss()
        val links = links(config)
        links.open(link)
        assertNull(links.page.value, link)
        assertNull(links.signIn.value, link)
        assertEquals(TextCodes.LINK_NOT_OPENED, refusal(), link)
    }

    @Test
    fun a_link_with_the_host_or_the_scheme_of_the_app_opens_the_declared_page() {
        assertEquals(Note(7), pageOf("https://app.test/notes/7"))
        assertEquals(Note(-7), pageOf("HTTPS://App.Test/n/-7/"))
        assertEquals(Note(7), pageOf("https://app.test/notes/7?utm_source=mail#part"))
        assertEquals(Note(7), pageOf("exampleapp://notes/7"))
        assertEquals(Note(7), pageOf("exampleapp:///notes/7"))
        assertEquals(Folder("Übersicht 1", archived = true, Tab.OLD, 5_000_000_000), pageOf("https://app.test/folders/%C3%9Cbersicht%201/true/OLD/5000000000"))
        // A fixed path wins over a placeholder, whatever the order of the declarations.
        assertEquals(NewNote, pageOf("https://app.test/notes/new"))
        assertNull(refusal())
    }

    @Test
    fun another_address_is_refused() = listOf(
        "https://other.test/notes/7",
        "https://app.test.other.test/notes/7",
        "https://sub.app.test/notes/7",
        "https://app.test@other.test/notes/7",
        "https://user@app.test/notes/7",
        "https://app.test:8443/notes/7",
        "https:\\\\app.test\\notes\\7",
        "https:/app.test/notes/7",
        "http://app.test/notes/7",
        "other://notes/7",
        "javascript:alert(1)",
        "intent://app.test/notes/7",
        "android-app://androidx.navigation/org.structured_barebone.navigation.AppLinksTest.Note/7",
        "/notes/7",
        "",
    ).forEach { assertRefused(it) }

    @Test
    fun an_undeclared_path_is_refused() = listOf(
        "https://app.test/unknown",
        "https://app.test/notes",
        "https://app.test/notes/7/edit",
        "https://app.test//notes/7",
        "https://app.test/Notes/7",
        "https://app.test/x/../notes/7",
        "exampleapp://user@notes/7",
    ).forEach { assertRefused(it) }

    @Test
    fun a_value_of_the_wrong_type_is_refused() = listOf(
        "/notes/seven",
        "/notes/7.5",
        "/notes/0x7",
        "/notes/+7",
        "/notes/%D9%A7",
        "/notes/99999999999",
        "/notes/99999999999999999999999",
        "/folders/a/yes/OLD/5",
        "/folders/a/true/old/5",
        // The route itself refuses it.
        "/folders/a/true/OLD/-5",
    ).forEach { assertRefused("https://app.test$it") }

    /** Such a value could change the address of the request it is put into. */
    @Test
    fun a_text_that_could_change_an_address_is_refused() = listOf(
        "..", ".", "%2E%2E", "a%2Fb", "a%5Cb", "a%3Fb", "a%23b", "a%2525", "a%00", "a%0Ab", "a%", "a%2", "a%zz", "%FF", "",
    ).forEach { assertRefused("https://app.test/folders/$it/true/OLD/5") }

    @Test
    fun a_very_long_link_is_refused() {
        assertEquals(Note(7), pageOf("https://app.test/notes/7?x=" + "a".repeat(1_000)))
        assertRefused("https://app.test/notes/7?x=" + "a".repeat(3_000))
    }

    @Test
    fun without_an_address_in_the_build_nothing_happens() {
        val links = links(AppConfig("https://api.test"))
        listOf("https://app.test/notes/7", "exampleapp://notes/7", "null://notes/7", "").forEach(links::open)

        assertNull(links.page.value)
        assertNull(messages.current.value)
        assertRefused("exampleapp://notes/7", AppConfig(linkHost = "app.test"))
        assertRefused("https://app.test/notes/7", AppConfig(linkScheme = "exampleapp"))
    }

    @Test
    fun the_bare_address_only_opens_the_app() {
        listOf("https://app.test", "https://app.test/", "exampleapp://", "https://app.test/?a=b").forEach { assertNull(pageOf(it), it) }
        assertNull(messages.current.value)
    }

    @Test
    fun a_new_link_replaces_the_waiting_one_and_a_refused_one_does_not() {
        val links = links()
        links.open("https://app.test/reset-password#token=secret")
        assertEquals("/reset-password", links.signIn.value.toString())
        assertEquals("https://app.test/reset-password#token=secret", links.signIn.value?.text)

        links.open("https://app.test/unknown")
        assertEquals("/reset-password", links.signIn.value?.path)
        links.open("https://app.test/notes/7")

        assertNull(links.signIn.value)
        assertEquals(Note(7), links.page.value)
        assertNull(messages.current.value, "The message about the refused link is out of date")
        links.open("https://app.test/reset-password")
        assertNull(links.page.value)
    }

    @Test
    fun a_link_of_the_sign_in_needs_a_server_with_accounts() {
        val link = "https://app.test/reset-password"
        assertRefused(link, AppConfig(linkHost = "app.test"))
        assertRefused(link, AppConfig("https://api.test", linkHost = "app.test", accountMode = AccountMode.NONE))
        assertRefused(link, AppConfig(linkHost = "app.test", accountMode = AccountMode.REQUIRED, debugBuild = true))
    }

    @Test
    fun a_path_around_the_sign_in_wins_over_the_placeholder_of_a_page() {
        val folders = AppFeature(FeatureModule("texts", "1"), listOf(page<Text>(links = listOf("/{name}")) { _, _ -> }))
        val links = AppLinks(AppFeatures(base, listOf(folders)), backend, messages)
        links.open("https://app.test/other")
        assertEquals(Text("other"), links.page.value)

        links.open("https://app.test/reset-password")

        assertEquals("/reset-password", links.signIn.value?.path)
        assertNull(links.page.value, "One link opens one page")
    }
}
