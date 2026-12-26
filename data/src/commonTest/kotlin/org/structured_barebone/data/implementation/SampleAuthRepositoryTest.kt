package org.structured_barebone.data.implementation

import kotlinx.coroutines.test.runTest
import org.structured_barebone.data.client.InMemoryTokenProvider
import org.structured_barebone.data.model.UserProfile
import org.structured_barebone.shared.model.ErrorCodes
import org.structured_barebone.shared.model.Result
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SampleAuthRepositoryTest {
    private val tokens = InMemoryTokenProvider()
    private val accounts = SampleAccounts()
    private val repository = SampleAuthRepository(accounts, tokens)

    @Test
    fun every_sample_account_signs_in_and_sees_its_own_profile() = runTest {
        for (account in accounts.all) {
            assertIs<Result.Success<Unit>>(repository.login(" ${account.profile.email} ", account.password))

            assertEquals(account.profile, assertIs<Result.Success<UserProfile>>(repository.profile()).data)
        }
    }

    @Test
    fun a_wrong_password_is_refused_like_on_the_server() = runTest {
        val error = assertIs<Result.Error>(repository.login(accounts.all.first().profile.email, "wrong")).error

        assertEquals(ErrorCodes.INVALID_CREDENTIALS, error.code)
        assertFalse(tokens.isLoggedIn)
    }

    /** `example.test` can never belong to anybody (RFC 2606), and the password says what it is. */
    @Test
    fun the_accounts_are_obviously_made_up() {
        for (account in accounts.all) {
            assertTrue(account.profile.email.endsWith("@example.test"))
            assertTrue(account.password.startsWith("sample"))
        }
    }
}
