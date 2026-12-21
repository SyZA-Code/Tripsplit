package com.example.tripsplit.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.example.tripsplit.data.local.entity.MemberEntity
import com.example.tripsplit.data.local.entity.TripEntity
import com.example.tripsplit.data.local.entity.TripSummaryRow
import kotlinx.coroutines.flow.Flow

@Dao
interface TripDao {

    @Query("SELECT * FROM trips WHERE is_deleted = 0 ORDER BY created_at DESC")
    fun observeTrips(): Flow<List<TripEntity>>

    @Query("SELECT * FROM trips WHERE id = :tripId AND is_deleted = 0")
    fun observeTrip(tripId: String): Flow<TripEntity?>

    /** Trip list rows with counts. Re-emits when trips, members or expenses change. */
    @Query(
        """
        SELECT t.*,
            (SELECT COUNT(*) FROM members m WHERE m.trip_id = t.id AND m.is_deleted = 0) AS member_count,
            (SELECT COUNT(*) FROM expenses e WHERE e.trip_id = t.id AND e.is_deleted = 0) AS expense_count
        FROM trips t
        WHERE t.is_deleted = 0
        ORDER BY t.created_at DESC
        """,
    )
    fun observeTripSummaries(): Flow<List<TripSummaryRow>>

    @Query("SELECT * FROM trips WHERE id = :tripId")
    suspend fun getTrip(tripId: String): TripEntity?

    @Upsert
    suspend fun upsert(trip: TripEntity)

    @Query("UPDATE trips SET is_deleted = 1, updated_at = :now, sync_status = 'PENDING' WHERE id = :tripId")
    suspend fun softDelete(tripId: String, now: Long)

    @Query("SELECT * FROM trips WHERE sync_status = 'PENDING'")
    suspend fun getPendingSync(): List<TripEntity>
}

@Dao
interface MemberDao {

    @Query("SELECT * FROM members WHERE trip_id = :tripId AND is_deleted = 0 ORDER BY name COLLATE NOCASE")
    fun observeMembers(tripId: String): Flow<List<MemberEntity>>

    @Query("SELECT * FROM members WHERE trip_id = :tripId AND is_deleted = 0")
    suspend fun getMembers(tripId: String): List<MemberEntity>

    @Upsert
    suspend fun upsert(member: MemberEntity)

    @Upsert
    suspend fun upsertAll(members: List<MemberEntity>)

    @Query("UPDATE members SET is_deleted = 1, updated_at = :now, sync_status = 'PENDING' WHERE id = :memberId")
    suspend fun softDelete(memberId: String, now: Long)

    @Query("SELECT * FROM members WHERE sync_status = 'PENDING'")
    suspend fun getPendingSync(): List<MemberEntity>
}
