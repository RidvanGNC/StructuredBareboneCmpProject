package org.structured_barebone.shared.format

/**
 * An exact amount of money, as the backend sends it: a decimal number and a currency code. The amount is text and never
 * a floating-point number, which cannot hold most decimal fractions. Calculations belong to the backend.
 *
 * @property amount plain decimal notation, for example `1234.50` (see [isDecimal]).
 * @property currency three-letter ISO 4217 code, for example `TRY`.
 */
data class Money(val amount: String, val currency: String) {
    init {
        require(amount.isDecimal()) { "Not a plain decimal number: $amount" }
        require(currency.length == 3 && currency.all { it in 'A'..'Z' }) { "Not an ISO 4217 code: $currency" }
    }

    /** False for a zero, also when it is written with a sign. */
    internal val isNegative: Boolean get() = amount.startsWith('-') && amount.any { it in '1'..'9' }

    /**
     * Every digit of [amount], without its sign, for a platform whose formatter would round it.
     *
     * @param groupSize digits in the group next to the decimal separator; 0 writes no groups.
     * @param higherGroupSize digits in the groups before it, when they differ (two in India); 0 means the same.
     */
    internal fun exactDigits(
        minFractionDigits: Int,
        groupingSeparator: String,
        decimalSeparator: String,
        groupSize: Int = 3,
        higherGroupSize: Int = 0,
    ): String {
        val digits = amount.removePrefix("-")
        val whole = digits.substringBefore('.').trimStart('0').ifEmpty { "0" }
        val fraction = digits.substringAfter('.', missingDelimiterValue = "").trimEnd('0').padEnd(minFractionDigits, '0')

        val groups = mutableListOf<String>()
        var rest = whole
        var size = groupSize
        while (size > 0 && rest.length > size) {
            groups.add(0, rest.takeLast(size))
            rest = rest.dropLast(size)
            if (higherGroupSize > 0) size = higherGroupSize
        }
        groups.add(0, rest)
        return groups.joinToString(groupingSeparator) + if (fraction.isEmpty()) "" else decimalSeparator + fraction
    }
}
