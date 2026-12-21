package com.example.tripsplit.sync

import kotlinx.serialization.Serializable

/*
 * Sync protocol (offline-first, last-write-wins)
 * ------------------------------------------------
 * Every record carries a client-generated UUID, `updatedAt` (client clock, epoch millis) and
 * an `isDeleted` tombstone flag. Rows are never hard-deleted, so deletions sync too.
 *
 * PUSH  POST /api/sync/push            — the client sends every row it changed offline.
 *       The server keeps a record only if its updatedAt is newer than what it has
 *       (last write wins) and stamps it with a server-wide, ever-increasing `version`.
 *
 * PULL  GET /api/trips/{id}/changes?since=N — returns every row of that trip whose version is
 *       greater than N, plus a new cursor. The client stores the cursor and passes it next
 *       time, so each pull only downloads what changed. since=0 returns the whole trip.
 *
 * Money is always integer minor units + ISO currency code. Exchange rates travel as decimal
 * strings so no precision is lost to floating point.
 */

@Serializable
data class TripDto(
    val id: String,
    val name: String,
    val baseCurrency: String,
    val plannedCurrencies: List<String> = emptyList(),
    val createdAt: Long,
    val updatedAt: Long,
    val isDeleted: Boolean = false,
)

@Serializable
data class MemberDto(
    val id: String,
    val tripId: String,
    val name: String,
    val homeCurrency: String,
    val updatedAt: Long,
    val isDeleted: Boolean = false,
)

/** One participant of an expense's split. Meaning of [value] depends on [ExpenseDto.splitType]. */
@Serializable
data class ShareDto(val memberId: String, val value: Long)

@Serializable
data class ExpenseDto(
    val id: String,
    val tripId: String,
    val description: String,
    val amountMinor: Long,
    val currency: String,
    val paidByMemberId: String,
    /** One of [SplitTypes]. */
    val splitType: String,
    val shares: List<ShareDto>,
    /** Decimal string, e.g. "1.0869565217391304". Rate from [currency] to [lockedRateTo]. */
    val lockedRate: String,
    val lockedRateTo: String,
    val lockedRateAsOf: Long,
    val occurredAt: Long,
    val createdAt: Long,
    val updatedAt: Long,
    val isDeleted: Boolean = false,
)

object SplitTypes {
    const val EQUAL = "EQUAL"
    const val EXACT = "EXACT"
    const val PERCENTAGE = "PERCENTAGE"
    const val SHARES = "SHARES"
    val ALL = setOf(EQUAL, EXACT, PERCENTAGE, SHARES)
}

@Serializable
data class SettlementDto(
    val id: String,
    val tripId: String,
    val fromMemberId: String,
    val toMemberId: String,
    val amountMinor: Long,
    val currency: String,
    val settledAt: Long,
    val updatedAt: Long,
    val isDeleted: Boolean = false,
)

@Serializable
data class PushRequest(
    /** Stable per-install ID; lets the server log/trace which device sent what. */
    val deviceId: String,
    val trips: List<TripDto> = emptyList(),
    val members: List<MemberDto> = emptyList(),
    val expenses: List<ExpenseDto> = emptyList(),
    val settlements: List<SettlementDto> = emptyList(),
)

@Serializable
data class PushResponse(
    /** IDs the server stored (they were newer than its copy, or new). */
    val accepted: List<String>,
    /** IDs ignored because the server already had a newer version; a pull will bring it. */
    val stale: List<String>,
    /** IDs the server refused (e.g. references an unknown trip), with reasons. */
    val rejected: List<RejectedRecord>,
)

@Serializable
data class RejectedRecord(val id: String, val reason: String)

@Serializable
data class ChangesResponse(
    val tripId: String,
    /** Pass this as `since` on the next pull. */
    val cursor: Long,
    val trips: List<TripDto>,
    val members: List<MemberDto>,
    val expenses: List<ExpenseDto>,
    val settlements: List<SettlementDto>,
)

@Serializable
data class HealthResponse(val status: String, val serverTime: Long)

@Serializable
data class ErrorResponse(val error: String)
