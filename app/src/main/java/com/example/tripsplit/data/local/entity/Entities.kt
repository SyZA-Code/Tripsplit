package com.example.tripsplit.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import java.math.BigDecimal

/**
 * Sync bookkeeping shared by every row that is replicated to the backend.
 *
 * - IDs are client-generated UUIDs, so rows can be created offline on any device.
 * - [updatedAt] drives last-write-wins conflict resolution.
 * - Rows are never hard-deleted while syncing is possible; [isDeleted] is a tombstone
 *   so the deletion itself can be pushed to other devices.
 * - [syncStatus] marks rows that still need to be pushed.
 */
enum class SyncStatus { PENDING, SYNCED }

/** Which [com.example.tripsplit.domain.model.SplitMethod] an expense uses. */
enum class SplitType { EQUAL, EXACT, PERCENTAGE, SHARES }

@Entity(tableName = "trips")
data class TripEntity(
    @PrimaryKey val id: String,
    val name: String,
    @ColumnInfo(name = "base_currency") val baseCurrency: String,
    @ColumnInfo(name = "planned_currencies") val plannedCurrencies: Set<String>,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "is_deleted") val isDeleted: Boolean = false,
    @ColumnInfo(name = "sync_status") val syncStatus: SyncStatus = SyncStatus.PENDING,
)

@Entity(
    tableName = "members",
    foreignKeys = [
        ForeignKey(
            entity = TripEntity::class,
            parentColumns = ["id"],
            childColumns = ["trip_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("trip_id")],
)
data class MemberEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "trip_id") val tripId: String,
    val name: String,
    @ColumnInfo(name = "home_currency") val homeCurrency: String,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "is_deleted") val isDeleted: Boolean = false,
    @ColumnInfo(name = "sync_status") val syncStatus: SyncStatus = SyncStatus.PENDING,
)

@Entity(
    tableName = "expenses",
    foreignKeys = [
        ForeignKey(
            entity = TripEntity::class,
            parentColumns = ["id"],
            childColumns = ["trip_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = MemberEntity::class,
            parentColumns = ["id"],
            childColumns = ["paid_by_member_id"],
        ),
    ],
    indices = [Index("trip_id"), Index("paid_by_member_id")],
)
data class ExpenseEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "trip_id") val tripId: String,
    val description: String,
    /** Amount in minor units of [currency] (cents, yen...). */
    @ColumnInfo(name = "amount_minor") val amountMinor: Long,
    val currency: String,
    @ColumnInfo(name = "paid_by_member_id") val paidByMemberId: String,
    @ColumnInfo(name = "split_type") val splitType: SplitType,
    /** Rate [currency] -> [lockedRateTo], frozen when the expense was logged. */
    @ColumnInfo(name = "locked_rate") val lockedRate: BigDecimal,
    @ColumnInfo(name = "locked_rate_to") val lockedRateTo: String,
    @ColumnInfo(name = "locked_rate_as_of") val lockedRateAsOf: Long,
    @ColumnInfo(name = "occurred_at") val occurredAt: Long,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "is_deleted") val isDeleted: Boolean = false,
    @ColumnInfo(name = "sync_status") val syncStatus: SyncStatus = SyncStatus.PENDING,
)

/**
 * One participant row of an expense's split. The meaning of [value] depends on the
 * expense's [SplitType]: EQUAL -> 1 (participant flag), EXACT -> minor units,
 * PERCENTAGE -> basis points, SHARES -> share count.
 *
 * Shares are always written together with their expense, so they sync as part of it.
 */
@Entity(
    tableName = "expense_shares",
    primaryKeys = ["expense_id", "member_id"],
    foreignKeys = [
        ForeignKey(
            entity = ExpenseEntity::class,
            parentColumns = ["id"],
            childColumns = ["expense_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = MemberEntity::class,
            parentColumns = ["id"],
            childColumns = ["member_id"],
        ),
    ],
    indices = [Index("member_id")],
)
data class ExpenseShareEntity(
    @ColumnInfo(name = "expense_id") val expenseId: String,
    @ColumnInfo(name = "member_id") val memberId: String,
    val value: Long,
)

/** Query result for the trip list: a trip plus live counts. */
data class TripSummaryRow(
    @Embedded val trip: TripEntity,
    @ColumnInfo(name = "member_count") val memberCount: Int,
    @ColumnInfo(name = "expense_count") val expenseCount: Int,
)

data class ExpenseWithShares(
    @Embedded val expense: ExpenseEntity,
    @Relation(parentColumn = "id", entityColumn = "expense_id")
    val shares: List<ExpenseShareEntity>,
)

@Entity(
    tableName = "settlements",
    foreignKeys = [
        ForeignKey(
            entity = TripEntity::class,
            parentColumns = ["id"],
            childColumns = ["trip_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(entity = MemberEntity::class, parentColumns = ["id"], childColumns = ["from_member_id"]),
        ForeignKey(entity = MemberEntity::class, parentColumns = ["id"], childColumns = ["to_member_id"]),
    ],
    indices = [Index("trip_id"), Index("from_member_id"), Index("to_member_id")],
)
data class SettlementEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "trip_id") val tripId: String,
    @ColumnInfo(name = "from_member_id") val fromMemberId: String,
    @ColumnInfo(name = "to_member_id") val toMemberId: String,
    @ColumnInfo(name = "amount_minor") val amountMinor: Long,
    val currency: String,
    @ColumnInfo(name = "settled_at") val settledAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "is_deleted") val isDeleted: Boolean = false,
    @ColumnInfo(name = "sync_status") val syncStatus: SyncStatus = SyncStatus.PENDING,
)

/**
 * Per-trip pull cursor: the server `version` this device has seen up to. Device-local, not synced.
 * Deliberately no foreign key, so a cursor can be stored for a trip joined by ID before its
 * row arrives.
 */
@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey @ColumnInfo(name = "trip_id") val tripId: String,
    val cursor: Long,
    @ColumnInfo(name = "last_synced_at") val lastSyncedAt: Long,
)

/**
 * Cached exchange rate: 1 [quoteBase] = [rate] [currency]. Device-local cache filled by the
 * pre-trip download and refreshed whenever there is signal; not synced (each device fetches
 * its own). Expenses copy the rate they used, so overwriting this table never changes history.
 */
@Entity(tableName = "exchange_rates", primaryKeys = ["quote_base", "currency"])
data class ExchangeRateEntity(
    @ColumnInfo(name = "quote_base") val quoteBase: String,
    val currency: String,
    val rate: BigDecimal,
    @ColumnInfo(name = "fetched_at") val fetchedAt: Long,
)
