package org.structured_barebone.tools.setup.product

import java.text.Normalizer
import java.util.UUID

enum class Platform(val title: String) {
    ANDROID("Android"), DESKTOP("Windows desktop"), IOS("iOS");

    val key = name.lowercase()
}

/** The answers that make a product. The values are checked by the questions (see [Questions]). */
data class Product(
    /** Shown to people: launcher label, window title. */
    val name: String,
    /** Application id on every platform and base package of the code. */
    val id: String,
    val platforms: Set<Platform>,
    /** Empty for an app without a backend. */
    val backend: String,
    /** Empty follows the device. */
    val language: String,
    /** The build setting `accountMode`; empty is its default. */
    val accounts: String,
    /** Modules under `packages/` the app installs; the others are left out. */
    val modules: Set<String>,
    val maintenance: Boolean,
    /** Tells Windows which installers belong together. */
    val upgradeUuid: UUID = UUID.randomUUID(),
) {
    /** `Field Notes` as part of a type name: `FieldNotes`. */
    val codeName: String = codeName(name).ifEmpty { codeName(id.substringAfterLast('.').replace('_', ' ')) }

    /** `field-notes`, for files and records. */
    val slug: String = slug(name, id)

    companion object {
        private fun words(text: String): List<String> {
            // Turkish dotless i has no decomposition.
            val plain = Normalizer.normalize(text.replace('ı', 'i'), Normalizer.Form.NFD).replace(Regex("""\p{M}"""), "")
            // Half of a name in another script would be a name nobody chose.
            if (plain.any { it.isLetter() && it.code > 127 }) return emptyList()
            return Regex("[A-Za-z0-9]+").findAll(plain).map { it.value }.toList().takeIf { it.firstOrNull()?.first()?.isLetter() == true }.orEmpty()
        }

        private fun codeName(text: String) = words(text).joinToString("") { word -> word.replaceFirstChar { it.uppercaseChar() } }

        fun slug(text: String) = words(text).joinToString("-") { it.lowercase() }

        /** The id decides for a name without Latin letters. */
        fun slug(name: String, id: String) = slug(name).ifEmpty { id.substringAfterLast('.').replace('_', '-') }
    }
}
