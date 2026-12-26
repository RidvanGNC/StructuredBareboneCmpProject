package org.structured_barebone.data.model

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonUnquotedLiteral
import kotlinx.serialization.json.jsonPrimitive
import org.structured_barebone.shared.format.isDecimal

/**
 * A decimal JSON number, such as a price, as text with exactly the digits of the document; a `Double` would change
 * some. The backend sends and accepts amounts as numbers only. Use it on a `String` property of a DTO:
 * `@Serializable(with = DecimalNumberSerializer::class) val price: String`, and make a `Money` of it.
 */
object DecimalNumberSerializer : KSerializer<String> {
    override val descriptor = PrimitiveSerialDescriptor("DecimalNumber", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): String {
        val number = (decoder as JsonDecoder).decodeJsonElement().jsonPrimitive.content
        if (!number.isDecimal()) throw SerializationException("Not a plain decimal number: $number")
        return number
    }

    @OptIn(ExperimentalSerializationApi::class)
    override fun serialize(encoder: Encoder, value: String) {
        require(value.isDecimal()) { "Not a plain decimal number: $value" }
        (encoder as JsonEncoder).encodeJsonElement(JsonUnquotedLiteral(value))
    }
}
