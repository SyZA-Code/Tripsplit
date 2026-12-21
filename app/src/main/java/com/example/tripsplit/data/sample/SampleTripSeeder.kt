package com.example.tripsplit.data.sample

import com.example.tripsplit.data.repository.ExchangeRateRepository
import com.example.tripsplit.domain.currency.RateTable
import com.example.tripsplit.domain.model.CurrencyCode
import java.math.BigDecimal
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * TEMPORARY: there is no pre-trip rate download yet, so on first launch this stores a small
 * table of *sample* exchange rates so multi-currency expenses work offline.
 * Delete once the real rate download exists. (Trips are now created from the trip list.)
 */
@Singleton
class SampleTripSeeder @Inject constructor(
    private val rates: ExchangeRateRepository,
    private val clock: Clock,
) {
    suspend fun seedIfEmpty() {
        if (rates.latestRateTable() == null) {
            rates.saveRateTable(sampleRates())
        }
    }

    /** Illustrative values only — not live market rates. 1 USD = x units. */
    private fun sampleRates() = RateTable(
        quoteBase = CurrencyCode("USD"),
        rates = mapOf(
            "EUR" to "0.92",
            "GBP" to "0.79",
            "JPY" to "150.00",
            "MXN" to "17.20",
            "CAD" to "1.37",
            "THB" to "35.50",
            "AUD" to "1.52",
        ).entries.associate { (code, rate) -> CurrencyCode(code) to BigDecimal(rate) },
        fetchedAtEpochMillis = clock.millis(),
    )
}
