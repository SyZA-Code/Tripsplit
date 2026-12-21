package com.example.tripsplit.domain.model

/**
 * How an expense is divided among travelers. Member IDs are always processed in sorted
 * order so that rounding leftovers land on the same person on every device.
 */
sealed interface SplitMethod {
    val participantIds: Set<String>

    /** Split evenly between [participantIds]. */
    data class Equal(override val participantIds: Set<String>) : SplitMethod {
        init { require(participantIds.isNotEmpty()) { "Equal split needs at least one participant" } }
    }

    /** Explicit amounts, in minor units of the expense currency. Must sum to the total. */
    data class Exact(val amounts: Map<String, Long>) : SplitMethod {
        override val participantIds: Set<String> get() = amounts.keys
    }

    /** Percentages in basis points (10_000 = 100%). Must sum to 10_000. */
    data class Percentage(val basisPoints: Map<String, Int>) : SplitMethod {
        override val participantIds: Set<String> get() = basisPoints.keys
    }

    /** Weighted shares, e.g. a couple = 2, a single traveler = 1. */
    data class Shares(val shares: Map<String, Int>) : SplitMethod {
        override val participantIds: Set<String> get() = shares.keys
    }
}

/** One member's portion of an expense. */
data class Split(val memberId: String, val amount: Money)

data class Expense(
    val id: String,
    val tripId: String,
    val description: String,
    /** What was actually paid, in the local currency (e.g. 4500 JPY). */
    val amount: Money,
    val paidByMemberId: String,
    val split: SplitMethod,
    /** Rate from [amount]'s currency to the trip base currency, frozen at logging time. */
    val lockedRate: ExchangeRate,
    val occurredAtEpochMillis: Long,
) {
    init {
        require(amount.minorUnits > 0) { "Expense amount must be positive" }
        require(lockedRate.from == amount.currency) {
            "Locked rate ${lockedRate.from}->${lockedRate.to} does not match expense currency ${amount.currency}"
        }
    }

    /** The expense total in the trip base currency, using the locked rate. */
    val baseAmount: Money get() = lockedRate.convert(amount)
}

/** A payment actually made between two travelers to settle up (recorded by the user). */
data class Settlement(
    val id: String,
    val tripId: String,
    val fromMemberId: String,
    val toMemberId: String,
    /** Always in the trip base currency. */
    val amount: Money,
    val settledAtEpochMillis: Long,
) {
    init {
        require(fromMemberId != toMemberId) { "Cannot settle with yourself" }
        require(amount.minorUnits > 0) { "Settlement amount must be positive" }
    }
}

/** A suggested payment produced by the settle-up planner: [fromMemberId] pays [toMemberId]. */
data class Transfer(val fromMemberId: String, val toMemberId: String, val amount: Money)
