package org.structured_barebone.packages.account.data

/**
 * What a message to the user's address contains to prove that it was read. The token is a secret: it is sent to the
 * server and goes nowhere else, neither into a log nor into saved state.
 *
 * This is the one place that knows its form. Today the backend mails two values. Its gap BE-04 adds a short code, which
 * becomes a second form here and in the requests of [AccountRepository], and a link, which [read] understands already:
 * `https://app.example.invalid/confirm-email#userId=…&token=…`.
 */
internal class MailedCode(val userId: String, val token: String) {
    companion object {
        private val USER_ID = Regex("""(?<![\w-])[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}(?![\w-])""", RegexOption.IGNORE_CASE)

        /** 256 random bits are 43 characters; no ordinary word is that long. */
        private const val TOKEN = "[A-Za-z0-9_-]{32,128}"
        private val NAMED_TOKEN = Regex("""token[^A-Za-z0-9_-]{1,10}($TOKEN)(?![\w-])""", RegexOption.IGNORE_CASE)
        private val ANY_TOKEN = Regex("""(?<![\w-])$TOKEN(?![\w-])""")

        /**
         * Finds both values in [text]: the whole message, only its two lines, the bare values in any order, or the
         * address of a link that carries them as `userId` and `token`. Null when one of them is missing.
         */
        fun read(text: String): MailedCode? {
            val userId = USER_ID.find(text)?.value ?: return null
            val rest = text.replace(userId, " ")
            val token = NAMED_TOKEN.find(rest)?.groupValues?.get(1) ?: ANY_TOKEN.find(rest)?.value ?: return null
            return MailedCode(userId, token)
        }
    }
}
