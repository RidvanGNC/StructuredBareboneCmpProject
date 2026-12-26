package org.structured_barebone.data.client

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.SerializationException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

class AppLogTest {
    private class Entry(val level: AppLog.Level, val message: String, val cause: Throwable?)

    private val entries = mutableListOf<Entry>()

    private fun listen() {
        AppLog.sink = LogSink { level, message, cause -> entries += Entry(level, message, cause) }
    }

    @AfterTest
    fun silence() {
        AppLog.sink = null
    }

    @Test
    fun it_is_silent_until_someone_listens() {
        assertFalse(AppLog.debug)
        AppLog.e("nobody hears this")
        listen()
        AppLog.w("heard")

        assertEquals(listOf("heard"), entries.map { it.message })
        assertEquals(AppLog.Level.WARNING, entries.single().level)
    }

    @Test
    fun secrets_are_masked_and_the_rest_stays() {
        val cases = mapOf(
            "Authorization: Bearer abc.def-123" to "Authorization: ***",
            "sent Bearer abcdefgh12345" to "sent Bearer ***",
            """{"email":"a@b.test","password":"p\"w d","page":2}""" to """{"email":"***","password":***,"page":2}""",
            "accessToken=abc123, refreshToken=def456" to "accessToken=***, refreshToken=***",
            "Set-Cookie: session=1; Path=/" to "Set-Cookie: ***",
            "GET https://api.test/users?email=a%40b.test&page=2" to "GET https://api.test/users?email=***&page=***",
            "https://files.test/a.png?X-Amz-Signature=0af&X-Amz-Expires=60 failed" to
                "https://files.test/a.png?X-Amz-Signature=***&X-Amz-Expires=*** failed",
            "opened https://app.test/confirm-email#userId=0af-17&token=xyz" to "opened https://app.test/confirm-email#userId=***&token=***",
            "https://user:pw@api.test/items" to "https://***@api.test/items",
            "stored eyJhbGciOi.eyJzdWIi.c2ln" to "stored ***",
            "no account for first.last+tag@mail.example.test" to "no account for ***",
            "GET https://api.test/users/a%40b.test" to "GET https://api.test/users/***",
        )
        listen()
        cases.keys.forEach { AppLog.d(it) }

        assertEquals(cases.values.toList(), entries.map { it.message })
    }

    @Test
    fun ordinary_entries_are_not_changed() {
        val texts = listOf(
            "Token refresh failed: IOException",
            "HTTP: REQUEST: https://api.test/api/v1/catalog/items/42",
            "Request failed: HTTP 412 (catalog.item.version_mismatch)",
            "at org.example.TokenRefresher.exchange(TokenRefresher.kt:71)",
            "org.example.TokenExpiredException: too late",
        )
        listen()
        texts.forEach { AppLog.d(it) }

        assertEquals(texts, entries.map { it.message })
    }

    @Test
    fun long_texts_are_masked_without_delay() {
        val long = "a".repeat(50_000)
        val duration = measureTime {
            assertEquals(long, redactSecrets(long))
            assertEquals("a-".repeat(20_000), redactSecrets("a-".repeat(20_000)))
            assertEquals("""{"token":***}""", redactSecrets("""{"token":"$long"}"""))
        }

        assertTrue(duration < 5.seconds, "$duration")
    }

    @Test
    fun a_cause_without_secrets_keeps_its_stack_trace() {
        val cause = IllegalStateException("broken", RuntimeException("deeper"))
        listen()
        AppLog.e("failed", cause)

        assertSame(cause, entries.single().cause)
    }

    @Test
    fun a_secret_in_any_cause_is_masked() {
        val input = SerializationException("Unexpected token at offset 3\nJSON input: {\"name\":\"Jane Roe\"}")
        listen()
        AppLog.e("failed", IllegalStateException("GET https://api.test/a?code=4711", input))

        val cause = assertIs<RedactedException>(entries.single().cause)
        assertContains(cause.message.orEmpty(), "IllegalStateException: GET https://api.test/a?code=***")
        assertContains(cause.originalTrace, "Unexpected token at offset 3")
        for (secret in listOf("4711", "Jane")) assertFalse(secret in cause.stackTraceToString() + cause.originalTrace, secret)
    }

    @Test
    fun a_failing_hook_is_reported_and_a_failing_sink_disturbs_nobody() = runTest {
        listen()
        runIsolated("Startup hook") { error("no disk") }
        assertEquals("Startup hook failed", entries.single().message)
        assertEquals("no disk", entries.single().cause?.message)

        AppLog.sink = LogSink { _, _, _ -> error("the report service is down") }
        runIsolated("Startup hook") { error("no disk") }
    }
}
