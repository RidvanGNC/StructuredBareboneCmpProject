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
}
