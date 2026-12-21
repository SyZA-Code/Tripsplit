package com.example.tripsplit.domain.currency

import com.example.tripsplit.domain.model.CurrencyCode
import com.example.tripsplit.domain.model.ExchangeRate
import com.example.tripsplit.domain.model.Money
import java.math.BigDecimal
import java.math.MathContext

/**
 * A snapshot of cached exchange rates, all quoted against one [quoteBase] currency
 * (the shape most rate APIs return: "1 USD = 0.92 EUR, 149.3 JPY, ...").
 *
 * This is what the pre-trip download stores. Offline, new expenses lock whichever rate
 * the latest cached table gives; online refreshes simply produce a newer table.
 */
data class RateTable(
    val quoteBase: CurrencyCode,
    /** Units of each currency per 1 unit of [quoteBase]. [quoteBase] itself is implicitly 1. */
    val rates: Map<CurrencyCode, BigDecimal>,
    val fetchedAtEpochMillis: Long,
) {
    init {
        require(rates.values.all { it.signum() > 0 }) { "All rates must be positive" }
    }

    private fun unitsPerBase(currency: CurrencyCode): BigDecimal? =
        if (currency == quoteBase) BigDecimal.ONE else rates[currency]

    fun supports(currency: CurrencyCode): Boolean = unitsPerBase(currency) != null

    /** Cross rate [from] -> [to], or null if either currency is not cached. */
    fun rate(from: CurrencyCode, to: CurrencyCode): ExchangeRate? {
        if (from == to) return ExchangeRate.identity(from, fetchedAtEpochMillis)
        val fromPerBase = unitsPerBase(from) ?: return null
        val toPerBase = unitsPerBase(to) ?: return null
        return ExchangeRate(
            from = from,
            to = to,
            rate = toPerBase.divide(fromPerBase, MathContext.DECIMAL64),
            asOfEpochMillis = fetchedAtEpochMillis,
        )
    }

    /** Converts for display (e.g. base -> a member's home currency) with the cached rate. */
    fun convert(money: Money, to: CurrencyCode): Money? = rate(money.currency, to)?.convert(money)
}
