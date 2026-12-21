package com.example.tripsplit.domain.model

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Currency

/** ISO-4217 currency code, e.g. "EUR", "JPY", "MXN". */
@JvmInline
value class CurrencyCode(val value: String) {
    init {
        require(value.length == 3 && value.all { it in 'A'..'Z' }) {
            "Currency code must be 3 upper-case letters, was '$value'"
        }
    }

    /** Number of minor-unit digits: 2 for EUR (cents), 0 for JPY, 3 for BHD. */
    val fractionDigits: Int
        get() = runCatching { Currency.getInstance(value).defaultFractionDigits }
            .getOrDefault(DEFAULT_FRACTION_DIGITS)
            .coerceAtLeast(0) // pseudo-currencies like XXX report -1

    override fun toString(): String = value

    private companion object {
        const val DEFAULT_FRACTION_DIGITS = 2
    }
}

/**
 * An amount of money stored as an exact integer count of minor units
 * (cents, yen, centavos). Never use floating point for money.
 */
data class Money(val minorUnits: Long, val currency: CurrencyCode) : Comparable<Money> {

    operator fun plus(other: Money): Money {
        requireSameCurrency(other)
        return copy(minorUnits = Math.addExact(minorUnits, other.minorUnits))
    }

    operator fun minus(other: Money): Money {
        requireSameCurrency(other)
        return copy(minorUnits = Math.subtractExact(minorUnits, other.minorUnits))
    }

    operator fun unaryMinus(): Money = copy(minorUnits = Math.negateExact(minorUnits))

    override fun compareTo(other: Money): Int {
        requireSameCurrency(other)
        return minorUnits.compareTo(other.minorUnits)
    }

    val isZero: Boolean get() = minorUnits == 0L

    /** The amount in major units, e.g. 1234 EUR minor units -> 12.34. */
    fun toMajor(): BigDecimal = BigDecimal.valueOf(minorUnits, currency.fractionDigits)

    override fun toString(): String = "${toMajor().toPlainString()} $currency"

    private fun requireSameCurrency(other: Money) = require(currency == other.currency) {
        "Currency mismatch: $currency vs ${other.currency}"
    }

    companion object {
        fun zero(currency: CurrencyCode) = Money(0, currency)

        /** Builds Money from a major-unit amount, rounding half-even to the currency's precision. */
        fun ofMajor(amount: BigDecimal, currency: CurrencyCode): Money {
            val minor = amount.setScale(currency.fractionDigits, RoundingMode.HALF_EVEN)
                .unscaledValue()
                .longValueExact()
            return Money(minor, currency)
        }

        fun ofMajor(amount: String, currency: CurrencyCode) = ofMajor(BigDecimal(amount), currency)
    }
}
