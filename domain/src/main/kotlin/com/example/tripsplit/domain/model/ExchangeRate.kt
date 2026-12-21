package com.example.tripsplit.domain.model

import java.math.BigDecimal
import java.math.MathContext

/**
 * A conversion rate: 1 major unit of [from] equals [rate] major units of [to].
 *
 * When an expense is logged, the rate in effect at that moment is copied into the
 * expense ("locked"), so later rate refreshes never change historical balances.
 */
data class ExchangeRate(
    val from: CurrencyCode,
    val to: CurrencyCode,
    val rate: BigDecimal,
    /** When this rate was published/fetched; lets the UI show "rate from 3 days ago". */
    val asOfEpochMillis: Long,
) {
    init {
        require(rate.signum() > 0) { "Exchange rate must be positive, was $rate" }
        require(from != to || rate.compareTo(BigDecimal.ONE) == 0) {
            "Identity rate $from->$to must be 1, was $rate"
        }
    }

    /** Converts [money] (which must be in [from]) into [to], rounding half-even. */
    fun convert(money: Money): Money {
        require(money.currency == from) { "Rate is $from->$to but money is in ${money.currency}" }
        if (from == to) return money
        return Money.ofMajor(money.toMajor().multiply(rate), to)
    }

    fun inverse(): ExchangeRate = ExchangeRate(
        from = to,
        to = from,
        rate = if (from == to) BigDecimal.ONE else BigDecimal.ONE.divide(rate, MathContext.DECIMAL64),
        asOfEpochMillis = asOfEpochMillis,
    )

    companion object {
        fun identity(currency: CurrencyCode, asOfEpochMillis: Long = 0L) =
            ExchangeRate(currency, currency, BigDecimal.ONE, asOfEpochMillis)
    }
}
