package org.structured_barebone.data.client

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AccountModeTest {
    private val backend = "https://api.test"

    @Test
    fun without_a_setting_the_backend_address_decides() {
        assertEquals(AccountMode.REQUIRED, AppConfig(backend).accounts)
        for (address in listOf(null, "", " ")) assertEquals(AccountMode.NONE, AppConfig(address, debugBuild = true).accounts, "'$address'")
    }

    @Test
    fun a_backend_works_with_every_mode_in_every_build() {
        for (mode in AccountMode.entries) for (debugBuild in listOf(true, false)) {
            val config = AppConfig(backend, accountMode = mode, debugBuild = debugBuild)
            assertEquals(mode, config.accounts)
            assertFalse(config.usesSampleAccounts)
        }
    }

    @Test
    fun a_release_build_never_has_sample_accounts() {
        for (mode in listOf(AccountMode.OPTIONAL, AccountMode.REQUIRED)) {
            assertTrue(AppConfig(accountMode = mode, debugBuild = true).usesSampleAccounts, "$mode")

            // The default as well: a host that says nothing about its build counts as a release.
            for (release in listOf(AppConfig(accountMode = mode), AppConfig(accountMode = mode, debugBuild = false))) {
                assertEquals(AccountMode.NONE, release.accounts, "$mode")
                assertFalse(release.usesSampleAccounts, "$mode")
            }
        }
    }

    @Test
    fun the_build_setting_names_a_mode_or_nothing() {
        assertNull(AccountMode.fromSetting(""))
        assertEquals(AccountMode.OPTIONAL, AccountMode.fromSetting("optional"))
        assertEquals(AccountMode.REQUIRED, AccountMode.fromSetting(" REQUIRED "))
        assertFailsWith<IllegalArgumentException> { AccountMode.fromSetting("requird") }
    }
}
