package com.example.tripsplit

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.example.tripsplit.data.sample.SampleTripSeeder
import com.example.tripsplit.data.sync.SyncCoordinator
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Root of the Hilt dependency graph. Also provides WorkManager's configuration so workers
 * get their dependencies from Hilt (the default initializer is removed in the manifest).
 */
@HiltAndroidApp
class TripSplitApp : Application(), Configuration.Provider {

    @Inject lateinit var sampleTripSeeder: SampleTripSeeder
    @Inject lateinit var syncCoordinator: SyncCoordinator
    @Inject lateinit var workerFactory: HiltWorkerFactory

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        // TEMPORARY until the rate download screen exists.
        appScope.launch { sampleTripSeeder.seedIfEmpty() }
        syncCoordinator.start(appScope)
    }
}
