package com.example.tripsplit.data.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.example.tripsplit.BuildConfig
import com.example.tripsplit.data.local.dao.SyncDao
import com.example.tripsplit.data.repository.SyncRepository
import com.example.tripsplit.data.repository.SyncResult
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Snapshot of sync health for the UI. */
data class SyncState(
    /** Local changes not yet on the server. */
    val pendingChanges: Int,
    val isSyncing: Boolean,
    /** Outcome of the last attempt in this app session, or null if none yet. */
    val lastResult: SyncResult?,
    /** Epoch millis of the last successful sync (persisted), or null if never. */
    val lastSuccessAt: Long?,
)

/**
 * Decides *when* to sync; [SyncRepository] decides *how*.
 *
 * - Any local write marks rows PENDING → [start] notices the pending count change and
 *   queues a sync (debounced, so a burst of edits becomes one request).
 * - Every app open queues a sync, to pull what other devices changed.
 * - A 15-minute periodic sync catches anything else.
 * All requests require a network connection, so offline edits simply wait in the queue.
 */
@Singleton
class SyncCoordinator @Inject constructor(
    @ApplicationContext context: Context,
    private val syncDao: SyncDao,
    private val syncRepository: SyncRepository,
) {
    private val workManager = WorkManager.getInstance(context)

    /** False until a server is deployed (see `tripsplit.syncEnabled` in app/build.gradle.kts). */
    val isEnabled: Boolean = BuildConfig.SYNC_ENABLED

    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** Call once from Application.onCreate. */
    @OptIn(FlowPreview::class)
    fun start(scope: CoroutineScope) {
        if (!isEnabled) {
            // Also clear anything scheduled by an earlier build that had sync on.
            workManager.cancelUniqueWork(PERIODIC_WORK)
            workManager.cancelUniqueWork(ONE_TIME_WORK)
            return
        }
        workManager.enqueueUniquePeriodicWork(
            PERIODIC_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).setConstraints(online).build(),
        )
        syncDao.observePendingCount()
            .distinctUntilChanged()
            .filter { it > 0 }
            .debounce(PENDING_DEBOUNCE_MS)
            .onEach { requestSync() }
            .launchIn(scope)
    }

    /**
     * Queue a sync as soon as the device is online. Cheap to call often:
     * - already queued → nothing to do, the queued run will pick up every pending row;
     * - running → queue one more run after it, so changes made mid-sync aren't missed;
     * - otherwise → queue a fresh run.
     * [force] (a manual "Retry") also replaces a run that is waiting out a retry backoff.
     */
    suspend fun requestSync(force: Boolean = false) {
        if (!isEnabled) return
        val states = workManager.getWorkInfosForUniqueWorkFlow(ONE_TIME_WORK).first().map { it.state }
        val queued = states.any { it == WorkInfo.State.ENQUEUED || it == WorkInfo.State.BLOCKED }
        if (queued && !force) return
        val policy = if (WorkInfo.State.RUNNING in states) ExistingWorkPolicy.APPEND_OR_REPLACE
        else ExistingWorkPolicy.REPLACE
        workManager.enqueueUniqueWork(
            ONE_TIME_WORK,
            policy,
            OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(online)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
                .build(),
        )
    }

    val state: Flow<SyncState> = combine(
        syncDao.observePendingCount(),
        isSyncing(),
        syncRepository.lastResult,
        syncRepository.lastSuccessAt,
    ) { pending, syncing, last, lastSuccess -> SyncState(pending, syncing, last, lastSuccess) }

    private fun isSyncing(): Flow<Boolean> = combine(
        workManager.getWorkInfosForUniqueWorkFlow(ONE_TIME_WORK),
        workManager.getWorkInfosForUniqueWorkFlow(PERIODIC_WORK),
    ) { oneTime, periodic -> (oneTime + periodic).any { it.state == WorkInfo.State.RUNNING } }
        .distinctUntilChanged()

    private companion object {
        const val ONE_TIME_WORK = "sync"
        const val PERIODIC_WORK = "sync-periodic"
        const val PENDING_DEBOUNCE_MS = 1_500L
    }
}
