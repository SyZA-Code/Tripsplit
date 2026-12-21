package com.example.tripsplit.data.sync

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.tripsplit.data.remote.NetworkError
import com.example.tripsplit.data.repository.SyncRepository
import com.example.tripsplit.data.repository.SyncResult
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/**
 * Runs one push + pull pass. Only scheduled with a "network connected" constraint, so
 * WorkManager holds it until the device is online, survives process death and reboots,
 * and retries with exponential backoff when the server can't be reached.
 */
@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val syncRepository: SyncRepository,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val result = syncRepository.syncNow()
        return when {
            result is SyncResult.Success -> Result.success()
            runAttemptCount >= MAX_ATTEMPTS -> {
                // Give up on this request; the periodic sync (or the next local change) tries again.
                Log.w(TAG, "giving up after $runAttemptCount attempts: $result")
                Result.failure()
            }
            result.isRetryable() -> Result.retry()
            else -> Result.failure()
        }
    }

    /** Connectivity problems and server-side errors are worth retrying; client errors are not. */
    private fun SyncResult.isRetryable(): Boolean = when (this) {
        is SyncResult.Success -> false
        SyncResult.Offline -> true
        is SyncResult.Failed -> (error as? NetworkError.Http)?.let { it.code >= 500 || it.code == 429 } ?: false
    }

    private companion object {
        const val TAG = "TripSplitSync"
        const val MAX_ATTEMPTS = 8
    }
}
