package org.structured_barebone.shared.format

private val DECIMAL = Regex("""-?\d+(\.\d+)?""")

/** True for plain decimal notation as in JSON: `1234.50`, `-3`. No grouping, no exponent, always a point. */
fun String.isDecimal(): Boolean = DECIMAL.matches(this)

/**
 * What a number field keeps after the user typed or pasted [typed], or null when it is no number and the field must
 * stay as it was. Both the point and the comma are taken as the decimal separator, because keyboards offer either;
 * text with thousands separators is refused instead of guessed. The result uses a point and may be unfinished ("12.").
 */
fun decimalInput(typed: String, maxFractionDigits: Int, allowNegative: Boolean): String? {
    val text = typed.trim().replace(',', '.')
    val digits = if (allowNegative) text.removePrefix("-") else text
    val fraction = digits.substringAfter('.', missingDelimiterValue = "")
    val valid = digits.all { it in '0'..'9' || it == '.' } &&
        digits.count { it == '.' } <= (if (maxFractionDigits > 0) 1 else 0) &&
        fraction.length <= maxFractionDigits
    return text.takeIf { valid }
}

/** The number in the text of a number field as plain decimal notation (`12.` is `12`, `.5` is `0.5`), or null. */
fun String.toDecimalOrNull(): String? {
    val negative = startsWith("-")
    val whole = removePrefix("-").substringBefore('.')
    val fraction = substringAfter('.', missingDelimiterValue = "")
    if (whole.isEmpty() && fraction.isEmpty()) return null
    val number = whole.trimStart('0').ifEmpty { "0" } + if (fraction.isEmpty()) "" else ".$fraction"
    return (if (negative) "-$number" else number).takeIf { it.isDecimal() }
}
