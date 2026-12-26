package org.structured_barebone.packages.account

import org.structured_barebone.packages.account.data.MailedCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private const val USER_ID = "0197a3c4-5b6d-7e8f-9a0b-1c2d3e4f5a6b"
private const val TOKEN = "q3-Zk_8vYxW2mN5bT7rL0pQ4sD6fG9hJ1aC3eU5iO-_"

/** What users paste. The message is that of the backend's `AccountMailer`. */
class MailedCodeTest {
    private val message = """
        Hesabınızı etkinleştirmek için e-posta adresinizi doğrulayın.

        POST /api/v1/identity/confirm-email
          userId: $USER_ID
          token:  $TOKEN

        Bu kod 24 saat içinde, yalnız bir kez kullanılabilir.
    """.trimIndent()

    private fun assertRead(text: String) {
        val code = assertNotNull(MailedCode.read(text), text)
        assertEquals(USER_ID, code.userId, text)
        assertEquals(TOKEN, code.token, text)
    }

    @Test
    fun the_whole_message_is_understood() {
        assertRead(message)
        assertRead(message.replace("\n", "\r\n"))
        assertRead(message.replace(' ', '\u00A0'))
        assertRead(message.replace("\n", " "))
    }

    @Test
    fun the_two_values_are_understood_with_and_without_their_names() {
        assertRead("userId: $USER_ID\ntoken:  $TOKEN")
        assertRead("token=$TOKEN userId=$USER_ID")
        assertRead("  $USER_ID $TOKEN  ")
        assertRead("$TOKEN\n$USER_ID")
        assertRead("\"userId\": \"$USER_ID\", \"token\": \"$TOKEN\"")
    }

    @Test
    fun the_address_of_a_link_is_understood() {
        assertRead("https://app.example.invalid/confirm-email#userId=$USER_ID&token=$TOKEN")
        assertRead("https://app.example.invalid/a-long-path-that-is-not-the-token-at-all?token=$TOKEN&userId=$USER_ID&lang=tr")
    }

    @Test
    fun half_of_it_is_not_enough() {
        listOf("", "hello", "userId: $USER_ID", "token: $TOKEN", "$USER_ID ${TOKEN.take(20)}", "${USER_ID}0 $TOKEN")
            .forEach { assertNull(MailedCode.read(it), it) }
    }
}
