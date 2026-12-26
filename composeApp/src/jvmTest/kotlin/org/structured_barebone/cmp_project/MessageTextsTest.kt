package org.structured_barebone.cmp_project

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import org.structured_barebone.cmp_project.resources.Res
import org.structured_barebone.cmp_project.resources.update_required_title
import org.structured_barebone.shared.format.Money
import org.structured_barebone.shared.model.AppError
import org.structured_barebone.shared.model.CodedText
import org.structured_barebone.shared.model.ErrorKind
import org.structured_barebone.shared.model.FormErrors
import org.structured_barebone.ui.BaseMessageTexts
import org.structured_barebone.ui.LocalMessageTexts
import org.structured_barebone.ui.MessageTexts
import org.structured_barebone.ui.errorText
import org.structured_barebone.ui.fieldErrorText
import org.structured_barebone.ui.relativeTime
import org.structured_barebone.ui.resources.message_reference
import org.structured_barebone.ui.resources.time_days_ago
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import org.structured_barebone.ui.resources.Res as UiRes

/** Texts made of data in English and Turkish: errors by code, waiting times and relative times. */
@OptIn(ExperimentalTestApi::class)
class MessageTextsTest {
    private val originalLocale = Locale.getDefault()

    @AfterTest
    fun tearDown() = Locale.setDefault(originalLocale)

    /** What [text] says in [language]. */
    private fun textIn(language: String, text: @Composable () -> String): String {
        Locale.setDefault(Locale.forLanguageTag(language))
        var result = ""
        runDesktopComposeUiTest {
            setContent { result = text().also { Text(it) } }
            waitForIdle()
        }
        return result.replace('\u00A0', ' ')
    }

    private fun assertTexts(english: String, turkish: String, text: @Composable () -> String) {
        assertEquals(english, textIn("en", text))
        assertEquals(turkish, textIn("tr", text))
    }

    private fun limited(seconds: Long?) = AppError(ErrorKind.RATE_LIMITED, "request.rate_limited", retryAfterSeconds = seconds)

    @Test
    fun a_rate_limit_says_how_long_to_wait() {
        assertTexts("Too many requests. Try again in 30 seconds.", "Çok fazla istek gönderildi. 30 saniye sonra tekrar deneyin.") { errorText(limited(30)) }
        assertTexts("Too many requests. Try again in 1 second.", "Çok fazla istek gönderildi. 1 saniye sonra tekrar deneyin.") { errorText(limited(1)) }
        assertTexts("Too many requests. Try again in 2 minutes.", "Çok fazla istek gönderildi. 2 dakika sonra tekrar deneyin.") { errorText(limited(61)) }
        assertTexts("Too many requests. Wait a moment and try again.", "Çok fazla istek gönderildi. Biraz bekleyip tekrar deneyin.") { errorText(limited(null)) }
    }

    @Test
    fun a_code_with_a_text_of_its_own_wins_over_the_kind() {
        assertTexts("A record with this value already exists.", "Bu değere sahip bir kayıt zaten var.") {
            errorText(AppError(ErrorKind.CONFLICT, "persistence.duplicate_key"))
        }
    }

    @Test
    fun a_feature_adds_texts_for_its_own_codes() {
        val feature = MessageTexts(mapOf("notes.locked" to Res.string.update_required_title, "notes.limit" to UiRes.string.message_reference))

        assertTexts("Update required / Reference: $1,234.50", "Güncelleme gerekli / Referans: $1.234,50") {
            var text = ""
            CompositionLocalProvider(LocalMessageTexts provides BaseMessageTexts + feature) {
                val field = FormErrors(mapOf("title" to CodedText("notes.limit", Money("1234.5", "USD"))))
                text = errorText(AppError(ErrorKind.CONFLICT, "notes.locked")) + " / " + fieldErrorText(field, "title")
            }
            text
        }
    }

    @Test
    fun a_text_with_a_count_uses_the_plural_form_of_its_first_argument() {
        val feature = MessageTexts(emptyMap(), plurals = mapOf("notes.age" to UiRes.plurals.time_days_ago))
        fun age(days: Int): @Composable () -> String = {
            var text: String? = null
            CompositionLocalProvider(LocalMessageTexts provides BaseMessageTexts + feature) {
                text = fieldErrorText(FormErrors(mapOf("title" to CodedText("notes.age", days))), "title")
            }
            text.orEmpty()
        }

        assertTexts("1 day ago", "1 gün önce", age(1))
        assertTexts("1,200 days ago", "1.200 gün önce", age(1200))
    }

    @Test
    fun relative_times_use_the_plural_forms_of_the_language() {
        val now = Instant.parse("2026-03-09T12:00:00Z")
        fun after(distance: Duration): @Composable () -> String = { relativeTime(now + distance, now) }

        assertTexts("just now", "şimdi", after(-20.seconds))
        assertTexts("1 minute ago", "1 dakika önce", after(-1.minutes))
        assertTexts("59 minutes ago", "59 dakika önce", after(-59.minutes - 59.seconds))
        assertTexts("1 hour ago", "1 saat önce", after(-1.hours))
        assertTexts("6 days ago", "6 gün önce", after(-6.days))
        assertTexts("in 5 minutes", "5 dakika sonra", after(5.minutes))
        assertTexts("in 1 day", "1 gün sonra", after(1.days))
        assertTexts("Mar 2, 2026", "2 Mar 2026", after(-7.days))
    }
}
