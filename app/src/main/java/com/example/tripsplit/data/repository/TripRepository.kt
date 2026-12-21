package com.example.tripsplit.data.repository

import androidx.room.withTransaction
import com.example.tripsplit.data.local.TripSplitDatabase
import com.example.tripsplit.data.local.dao.MemberDao
import com.example.tripsplit.data.local.dao.TripDao
import com.example.tripsplit.data.local.mapper.toDomain
import com.example.tripsplit.data.local.mapper.toEntity
import com.example.tripsplit.domain.model.Member
import com.example.tripsplit.domain.model.Trip
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Single source of truth for trips and their travelers. Callers only ever see domain
 * models; Room entities never leave the data layer. Today it reads/writes Room only —
 * the sync layer will later push PENDING rows and merge remote changes behind this same API.
 */
/** A trip plus live counts, for the trip list. */
data class TripSummary(val trip: Trip, val memberCount: Int, val expenseCount: Int)

interface TripRepository {
    fun observeTrips(): Flow<List<Trip>>
    fun observeTripSummaries(): Flow<List<TripSummary>>
    fun observeTrip(tripId: String): Flow<Trip?>
    fun observeMembers(tripId: String): Flow<List<Member>>

    /** Creates a trip together with its initial travelers, atomically. */
    suspend fun createTrip(trip: Trip, members: List<Member>)
    suspend fun addMember(member: Member)
}

@Singleton
class RoomTripRepository @Inject constructor(
    private val database: TripSplitDatabase,
    private val tripDao: TripDao,
    private val memberDao: MemberDao,
    private val clock: Clock,
) : TripRepository {

    override fun observeTrips(): Flow<List<Trip>> =
        tripDao.observeTrips().map { rows -> rows.map { it.toDomain() } }

    override fun observeTripSummaries(): Flow<List<TripSummary>> =
        tripDao.observeTripSummaries().map { rows ->
            rows.map { TripSummary(it.trip.toDomain(), it.memberCount, it.expenseCount) }
        }

    override fun observeTrip(tripId: String): Flow<Trip?> =
        tripDao.observeTrip(tripId).map { it?.toDomain() }

    override fun observeMembers(tripId: String): Flow<List<Member>> =
        memberDao.observeMembers(tripId).map { rows -> rows.map { it.toDomain() } }

    override suspend fun createTrip(trip: Trip, members: List<Member>) {
        require(members.all { it.tripId == trip.id }) { "All members must belong to trip ${trip.id}" }
        val now = clock.millis()
        database.withTransaction {
            tripDao.upsert(trip.toEntity(now))
            memberDao.upsertAll(members.map { it.toEntity(now) })
        }
    }

    override suspend fun addMember(member: Member) {
        memberDao.upsert(member.toEntity(clock.millis()))
    }
}
