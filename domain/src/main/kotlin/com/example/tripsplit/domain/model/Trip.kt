package com.example.tripsplit.domain.model

/**
 * A trip is the "group" that expenses are shared within.
 *
 * IDs are client-generated UUID strings so trips, members and expenses can be created
 * fully offline on any device and merged on sync without ID collisions.
 */
data class Trip(
    val id: String,
    val name: String,
    /**
     * The currency all balances are computed in. Every expense locks a rate from its own
     * currency into this one. It must not change once expenses exist.
     */
    val baseCurrency: CurrencyCode,
    /** Currencies the travelers expect to use; drives the pre-trip rate download. */
    val plannedCurrencies: Set<CurrencyCode> = emptySet(),
    val createdAtEpochMillis: Long,
)

/** A traveler on a trip. */
data class Member(
    val id: String,
    val tripId: String,
    val name: String,
    /** Currency this traveler wants to see their totals in (e.g. CAD for a Canadian). */
    val homeCurrency: CurrencyCode,
)
