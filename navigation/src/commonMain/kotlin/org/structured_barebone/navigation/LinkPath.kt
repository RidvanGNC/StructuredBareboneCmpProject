package org.structured_barebone.navigation

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind
import kotlinx.serialization.descriptors.elementNames
import kotlinx.serialization.json.JsonPrimitive

/** The path of the links that open one page, such as `/notes/{id}`; a placeholder names a property of the route. */
internal class LinkPath(private val text: String) {
    private val segments = text.removePrefix("/").split('/')
    private val placeholders = segments.mapNotNull(::placeholder)

    /** The same for two paths that take the same links. In this order a fixed segment comes before a placeholder. */
    val shape: String = segments.joinToString("/", prefix = "/") { if (placeholder(it) == null) it else "{}" }

    private fun placeholder(segment: String): String? = segment.takeIf { it.startsWith('{') }?.trim('{', '}')

    /** The values of the placeholders, or null when [link] is another path. */
    fun match(link: List<String>): Map<String, String>? {
        if (link.size != segments.size) return null
        val pairs = segments.zip(link)
        if (pairs.any { (own, given) -> placeholder(own) == null && own != given }) return null
        return pairs.mapNotNull { (own, given) -> placeholder(own)?.let { it to given } }.toMap()
    }

    /** What keeps this path from opening pages of the [route], or a fixed place when that is null. */
    fun problems(route: SerialDescriptor?): List<String> {
        if (!FORM.matches(text)) return listOf("The link $text is not a path such as /notes/{id}")
        val properties = route?.let { type -> (0 until type.elementsCount).associateBy(type::getElementName) }.orEmpty()
        return buildList {
            if (placeholders.size != placeholders.toSet().size) add("The link $text names a value twice")
            placeholders.filterNot { name -> properties[name]?.let { route!!.getElementDescriptor(it).isLinkValue } == true }
                .forEach { add("The link $text has {$it}, which is no text, whole number, boolean or enum of its route") }
            properties.filter { (name, index) -> name !in placeholders && !route!!.isElementOptional(index) }.keys
                .forEach { add("The link $text lacks {$it}, which has no default value") }
        }
    }

    private companion object {
        val FORM = Regex("""(/([A-Za-z0-9._-]+|\{\w+\}))+""")
    }
}

private val WHOLE_NUMBERS = setOf(PrimitiveKind.BYTE, PrimitiveKind.SHORT, PrimitiveKind.INT, PrimitiveKind.LONG)
private val WHOLE_NUMBER = Regex("-?[0-9]+")

private val SerialDescriptor.isLinkValue: Boolean
    get() = kind in WHOLE_NUMBERS || kind == PrimitiveKind.STRING || kind == PrimitiveKind.BOOLEAN || kind == SerialKind.ENUM

/** [text] as a value of this type, null when it is none. Whether a number fits its type is up to the serializer. */
@OptIn(ExperimentalSerializationApi::class)
internal fun SerialDescriptor.linkValue(text: String): JsonPrimitive? = when (kind) {
    PrimitiveKind.STRING -> JsonPrimitive(text)
    PrimitiveKind.BOOLEAN -> text.toBooleanStrictOrNull()?.let(::JsonPrimitive)
    SerialKind.ENUM -> text.takeIf { it in elementNames }?.let(::JsonPrimitive)
    else -> text.takeIf(WHOLE_NUMBER::matches)?.toLongOrNull()?.let(::JsonPrimitive)
}
