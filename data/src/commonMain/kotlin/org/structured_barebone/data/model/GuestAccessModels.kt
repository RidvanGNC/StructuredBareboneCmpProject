package org.structured_barebone.data.model

import kotlinx.serialization.Serializable

/** How much of a content a guest gets. Any other level the server may name counts as closed. */
enum class GuestLevel {
    /** Fewer fields, a limited number of records, or both. */
    PREVIEW,

    /** Everything that may be shown to guests at all. */
    FULL,
}

/**
 * One content that is open to guests.
 *
 * @property key the name both sides know it by, for example `catalog.items`.
 * @property fields the name of the smaller set of fields, for example `reduced`; null for all of them.
 * @property maxRecords a guest sees only the first records of the list; null without such a limit.
 */
data class GuestContent(val key: String, val level: GuestLevel, val fields: String? = null, val maxRecords: Int? = null)

/**
 * What the server opens to guests. The default is closed; content that is not listed is closed too.
 *
 * @property content empty unless [enabled].
 */
data class GuestSetting(val enabled: Boolean = false, val content: List<GuestContent> = emptyList())

/** The answer of `GET /guest-access`. Every field has a default, so an entry the app does not understand is only skipped. */
@Serializable
internal data class GuestAccessResponse(val enabled: Boolean = false, val content: List<Content> = emptyList()) {
    @Serializable
    data class Content(val key: String = "", val level: String = "", val fields: String? = null, val maxRecords: Int? = null)

    fun toSetting(): GuestSetting = if (!enabled) GuestSetting() else GuestSetting(
        enabled = true,
        content = content.mapNotNull { entry ->
            val level = GuestLevel.entries.find { it.name.equals(entry.level, ignoreCase = true) }
            if (level == null || entry.key.isBlank()) null else GuestContent(entry.key, level, entry.fields, entry.maxRecords)
        },
    )
}
