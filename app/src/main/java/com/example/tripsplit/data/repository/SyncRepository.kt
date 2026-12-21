package com.example.tripsplit.data.repository

import android.content.SharedPreferences
import android.util.Log
import androidx.room.withTransaction
import com.example.tripsplit.data.local.TripSplitDatabase
import com.example.tripsplit.data.local.dao.ExpenseDao
import com.example.tripsplit.data.local.dao.MemberDao
import com.example.tripsplit.data.local.dao.SettlementDao
import com.example.tripsplit.data.local.dao.SyncDao
import com.example.tripsplit.data.local.dao.TripDao
import com.example.tripsplit.data.local.entity.SyncStateEntity
import com.example.tripsplit.data.remote.NetworkError
import com.example.tripsplit.data.remote.SyncRemoteDataSource
import com.example.tripsplit.data.local.mapper.toDomain
import com.example.tripsplit.data.remote.mapper.toDomain
import com.example.tripsplit.data.remote.mapper.toDto
import com.example.tripsplit.data.remote.mapper.toEntities
import com.example.tripsplit.data.remote.mapper.toEntity
import com.example.tripsplit.sync.ChangesResponse
import com.example.tripsplit.sync.PushRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/** Outcome of one sync pass. */
sealed interface SyncResult {
    data class Success(val pushed: Int, val pulled: Int, val rejected: Int) : SyncResult

    /** No connection. Nothing is lost: local rows stay PENDING until the next attempt. */
    data object Offline : SyncResult

    data class Failed(val error: Throwable) : SyncResult
}

interface SyncRepository {
    /** Last result, or null before the first sync. Lets the UI show "last synced" later. */
    val lastResult: StateFlow<SyncResult?>

    /** Epoch millis of the last successful sync, persisted across restarts; null if never. */
    val lastSuccessAt: StateFlow<Long?>

    /** Push local changes, then pull remote changes for every known trip. Safe to call often. */
    suspend fun syncNow(): SyncResult

    /** Start following a trip created on another device (e.g. from a shared trip ID). */
    suspend fun joinTrip(tripId: String): SyncResult
}

/**
 * Push-then-pull sync against the TripSplit backend.
 *
 * Push: every PENDING row (tombstones included) goes up in one request. Rows the server
 * accepted, or already had newer, are marked SYNCED, but only if they weren't edited
 * locally in the meantime. Rejected rows stay PENDING and are logged.
 *
 * Pull: for each trip, fetch changes since the stored cursor and apply them in a single
 * transaction (parents before children, so foreign keys hold). A remote row replaces the
 * local one only if it's newer (last write wins); a newer local edit is kept and pushed later.
 */
@Singleton
class DefaultSyncRepository @Inject constructor(
    private val db: TripSplitDatabase,
    private val tripDao: TripDao,
    private val memberDao: MemberDao,
    private val expenseDao: ExpenseDao,
    private val settlementDao: SettlementDao,
    private val syncDao: SyncDao,
    private val remote: SyncRemoteDataSource,
    private val clock: Clock,
    @Named("deviceId") private val deviceId: String,
    @Named("syncPrefs") private val prefs: SharedPreferences,
) : SyncRepository {

    private val mutex = Mutex()
    private val _lastResult = MutableStateFlow<SyncResult?>(null)
    override val lastResult: StateFlow<SyncResult?> = _lastResult.asStateFlow()

    private val _lastSuccessAt = MutableStateFlow(prefs.getLong(KEY_LAST_SUCCESS, 0L).takeIf { it > 0 })
    override val lastSuccessAt: StateFlow<Long?> = _lastSuccessAt.asStateFlow()

    override suspend fun syncNow(): SyncResult = mutex.withLock {
        runSync().also { record(it) }
    }

    private fun record(result: SyncResult) {
        _lastResult.value = result
        if (result is SyncResult.Success) {
            val now = clock.millis()
            prefs.edit().putLong(KEY_LAST_SUCCESS, now).apply()
            _lastSuccessAt.value = now
        }
    }

    override suspend fun joinTrip(tripId: String): SyncResult = mutex.withLock {
        if (syncDao.getCursor(tripId) == null) {
            syncDao.upsertState(SyncStateEntity(tripId, cursor = 0, lastSyncedAt = 0))
        }
        runSync().also { record(it) }
    }

    private suspend fun runSync(): SyncResult {
        val pushOutcome = push()
        val (pushed, rejected) = pushOutcome.getOrElse { return it.toResult() }

        var pulled = 0
        val tripIds = (syncDao.getAllTripIds() + syncDao.getTrackedTripIds()).distinct()
        for (tripId in tripIds) {
            val since = syncDao.getCursor(tripId) ?: 0L
            val changes = remote.changes(tripId, since).getOrElse { error ->
                // 404: trip exists only on this device so far (e.g. its push was rejected). Skip it.
                if (error is NetworkError.NotFound) continue
                return error.toResult()
            }
            pulled += apply(changes)
        }
        Log.i(TAG, "sync ok: pushed=$pushed pulled=$pulled rejected=$rejected")
        return SyncResult.Success(pushed, pulled, rejected)
    }

    /** @return (rows pushed, rows rejected) */
    private suspend fun push(): Result<Pair<Int, Int>> {
        val trips = tripDao.getPendingSync()
        val members = memberDao.getPendingSync()
        val expenses = expenseDao.getPendingSync()
        val settlements = settlementDao.getPendingSync()
        val total = trips.size + members.size + expenses.size + settlements.size
        if (total == 0) return Result.success(0 to 0)

        val request = PushRequest(
            deviceId = deviceId,
            trips = trips.map { it.toDto() },
            members = members.map { it.toDto() },
            expenses = expenses.map { it.toDto() },
            settlements = settlements.map { it.toDto() },
        )
        val response = remote.push(request).getOrElse { return Result.failure(it) }

        // Stale = server already has something newer; the pull below brings it down.
        val done = (response.accepted + response.stale).toHashSet()
        db.withTransaction {
            trips.filter { it.id in done }.forEach { syncDao.markTripSynced(it.id, it.updatedAt) }
            members.filter { it.id in done }.forEach { syncDao.markMemberSynced(it.id, it.updatedAt) }
            expenses.filter { it.expense.id in done }
                .forEach { syncDao.markExpenseSynced(it.expense.id, it.expense.updatedAt) }
            settlements.filter { it.id in done }.forEach { syncDao.markSettlementSynced(it.id, it.updatedAt) }
        }
        response.rejected.forEach { Log.w(TAG, "server rejected ${it.id}: ${it.reason}") }
        return Result.success(response.accepted.size to response.rejected.size)
    }

    /** Applies one trip's changes atomically. @return number of rows written locally. */
    private suspend fun apply(changes: ChangesResponse): Int = db.withTransaction {
        var written = 0

        val localTrips = syncDao.getTrips(changes.trips.map { it.id }).associate { it.id to it.updatedAt }
        changes.trips.filter { it.updatedAt > (localTrips[it.id] ?: Long.MIN_VALUE) }.forEach {
            tripDao.upsert(it.toEntity()); written++
        }

        val localMembers = syncDao.getMembers(changes.members.map { it.id }).associate { it.id to it.updatedAt }
        changes.members.filter { it.updatedAt > (localMembers[it.id] ?: Long.MIN_VALUE) }.forEach {
            memberDao.upsert(it.toEntity()); written++
        }

        val localExpenses = syncDao.getExpenses(changes.expenses.map { it.id })
            .associate { it.expense.id to it.expense.updatedAt }
        changes.expenses.filter { it.updatedAt > (localExpenses[it.id] ?: Long.MIN_VALUE) }.forEach { dto ->
            // Tombstones are stored as-is; live rows must also be valid domain objects, or the
            // screens reading them would fail. Invalid rows are skipped rather than blocking sync.
            val row = runCatching { dto.toEntities().also { if (!dto.isDeleted) it.toDomain() } }.getOrElse {
                Log.w(TAG, "skipping invalid expense ${dto.id}", it); return@forEach
            }
            expenseDao.saveExpense(row.expense, row.shares); written++
        }

        val localSettlements = syncDao.getSettlements(changes.settlements.map { it.id })
            .associate { it.id to it.updatedAt }
        changes.settlements.filter { it.updatedAt > (localSettlements[it.id] ?: Long.MIN_VALUE) }.forEach { dto ->
            if (!dto.isDeleted && runCatching { dto.toDomain() }.isFailure) {
                Log.w(TAG, "skipping invalid settlement ${dto.id}"); return@forEach
            }
            settlementDao.upsert(dto.toEntity()); written++
        }

        syncDao.upsertState(SyncStateEntity(changes.tripId, changes.cursor, clock.millis()))
        written
    }

    private fun Throwable.toResult(): SyncResult = when (this) {
        is NetworkError.Offline -> SyncResult.Offline
        else -> SyncResult.Failed(this).also { Log.w(TAG, "sync failed", this) }
    }

    private companion object {
        const val TAG = "TripSplitSync"
        const val KEY_LAST_SUCCESS = "last_success_at"
    }
}
