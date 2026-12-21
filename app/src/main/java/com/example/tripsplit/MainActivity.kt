package com.example.tripsplit

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import com.example.tripsplit.data.sync.SyncCoordinator
import com.example.tripsplit.ui.navigation.TripSplitNavHost
import com.example.tripsplit.ui.theme.TripSplitTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var syncCoordinator: SyncCoordinator

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            TripSplitTheme {
                TripSplitNavHost()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Pull what other devices changed whenever the app comes to the foreground.
        lifecycleScope.launch { syncCoordinator.requestSync() }
    }
}
