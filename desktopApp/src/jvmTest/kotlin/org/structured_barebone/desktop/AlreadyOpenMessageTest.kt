package org.structured_barebone.desktop

import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertTrue

class AlreadyOpenMessageTest {
    private val locale = Locale.getDefault()

    @AfterTest
    fun restoreLocale() = Locale.setDefault(locale)

    @Test
    fun it_names_the_app_in_the_language_of_the_process() {
        Locale.setDefault(Locale.ENGLISH)
        assertTrue(alreadyOpenMessage("Example").startsWith("Example is already open, "))

        Locale.setDefault(Locale.forLanguageTag("tr"))
        assertTrue(alreadyOpenMessage("Example").startsWith("Example zaten açık, "))
    }
}
