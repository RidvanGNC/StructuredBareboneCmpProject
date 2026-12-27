package org.structured_barebone.desktop

import org.structured_barebone.data.client.AccountMode
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppPropertiesTest {
    private fun app(vararg values: Pair<String, String>) = AppProperties(
        Properties().apply {
            putAll(
                mapOf(
                    // setup:if template
                    "adoptsLegacyData" to "false",
                    // setup:end
                    "applicationId" to "org.example.app", "name" to "App", "version" to "1.0.0",
                    "apiBaseUrl" to "", "updateUrl" to "", "accountMode" to "", "offlineNotice" to "false", "defaultLanguage" to "",
                    "linkHost" to "", "linkScheme" to "", "windowSize" to "1280x800", "windowMinSize" to "360x480",
                ) + values,
            )
        },
    )

    @Test
    fun the_build_decides_about_the_backend_and_the_accounts() {
        val config = app("apiBaseUrl" to "https://api.test", "accountMode" to "none", "offlineNotice" to "true", "updateUrl" to "https://example.test/app").config()

        assertTrue(config.hasBackend)
        assertEquals(AccountMode.NONE, config.accounts)
        assertTrue(config.showsOfflineNotice)
        assertEquals("https://example.test/app", config.updateUrl)
        assertFalse(app("apiBaseUrl" to "https://api.test").config().showsOfflineNotice)
    }

    @Test
    fun without_a_link_address_there_is_none() {
        assertEquals(null to null, app().config().let { it.linkHost to it.linkScheme })
        assertEquals("exampleapp", app("linkScheme" to "exampleapp").config().linkScheme)
    }

    @Test
    fun the_build_decides_about_the_language_until_the_user_does() {
        assertEquals("tr", app("defaultLanguage" to "tr").config().defaultLanguage.tag)
        assertEquals(null, app().config().defaultLanguage.tag)
        assertFailsWith<IllegalArgumentException> { app("defaultLanguage" to "xx") }
    }

    /** The packaged app is started without the property that Gradle's run tasks set. */
    @Test
    fun a_packaged_app_has_no_sample_accounts() {
        val app = app("accountMode" to "required")

        assertFalse(app.config().usesSampleAccounts)
        assertTrue(app.config(debugBuild = true).usesSampleAccounts)
    }
}
