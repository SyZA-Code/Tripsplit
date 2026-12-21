package com.example.tripsplit.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.example.tripsplit.data.local.entity.ExpenseWithShares
import com.example.tripsplit.data.local.entity.MemberEntity
import com.example.tripsplit.data.local.entity.SettlementEntity
import com.example.tripsplit.data.local.entity.SyncStateEntity
import com.example.tripsplit.data.local.entity.TripEntity
import kotlinx.coroutines.flow.Flow

/**
 * Queries used only by the sync engine.
 *
 * markSynced only flips a row if its updated_at still equals the version that was pushed:
 * if the user edited the row while the request was in flight, it stays PENDING and goes
 * out on the next sync instead of being silently dropped.
 */
@Dao
interface SyncDao {

    /** Number of local rows not yet pushed. Re-emits on every write to a synced table. */
    @Query(
        """
        SELECT (SELECT COUNT(*) FROM trips WHERE sync_status = 'PENDING')
             + (SELECT COUNT(*) FROM members WHERE sync_status = 'PENDING')
             + (SELECT COUNT(*) FROM expenses WHERE sync_status = 'PENDING')
             + (SELECT COUNT(*) FROM settlements WHERE sync_status = 'PENDING')
        """,
    )
    fun observePendingCount(): Flow<Int>

    // ---- cursors ----

    @Query("SELECT cursor FROM sync_state WHERE trip_id = :tripId")
    suspend fun getCursor(tripId: String): Long?

    @Upsert
    suspend fun upsertState(state: SyncStateEntity)

    /** Every trip known locally (including tombstoned ones, so their deletion keeps syncing). */
    @Query("SELECT id FROM trips")
    suspend fun getAllTripIds(): List<String>

    /** Trips with a cursor, including ones joined by ID whose rows haven't arrived yet. */
    @Query("SELECT trip_id FROM sync_state")
    suspend fun getTrackedTripIds(): List<String>

    // ---- lookups for conflict checks during pull ----

    @Query("SELECT * FROM trips WHERE id IN (:ids)")
    suspend fun getTrips(ids: List<String>): List<TripEntity>

    @Query("SELECT * FROM members WHERE id IN (:ids)")
    suspend fun getMembers(ids: List<String>): List<MemberEntity>

    @Transaction
    @Query("SELECT * FROM expenses WHERE id IN (:ids)")
    suspend fun getExpenses(ids: List<String>): List<ExpenseWithShares>

    @Query("SELECT * FROM settlements WHERE id IN (:ids)")
    suspend fun getSettlements(ids: List<String>): List<SettlementEntity>

    // ---- mark pushed rows as synced ----

    @Query("UPDATE trips SET sync_status = 'SYNCED' WHERE id = :id AND updated_at = :updatedAt")
    suspend fun markTripSynced(id: String, updatedAt: Long)

    @Query("UPDATE members SET sync_status = 'SYNCED' WHERE id = :id AND updated_at = :updatedAt")
    suspend fun markMemberSynced(id: String, updatedAt: Long)

    @Query("UPDATE expenses SET sync_status = 'SYNCED' WHERE id = :id AND updated_at = :updatedAt")
    suspend fun markExpenseSynced(id: String, updatedAt: Long)

    @Query("UPDATE settlements SET sync_status = 'SYNCED' WHERE id = :id AND updated_at = :updatedAt")
    suspend fun markSettlementSynced(id: String, updatedAt: Long)
}
