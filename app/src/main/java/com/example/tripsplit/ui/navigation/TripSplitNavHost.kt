package com.example.tripsplit.ui.navigation

import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.example.tripsplit.ui.balances.BalancesRoute
import com.example.tripsplit.ui.expenses.TripExpensesRoute
import com.example.tripsplit.ui.settleup.SettleUpRoute
import com.example.tripsplit.ui.trips.TripListRoute
import kotlinx.serialization.Serializable

// Navigation keys. Serializable so the back stack survives rotation and process death.
@Serializable data object TripListKey : NavKey
@Serializable data class ExpensesKey(val tripId: String) : NavKey
@Serializable data class BalancesKey(val tripId: String) : NavKey
@Serializable data class SettleUpKey(val tripId: String) : NavKey

/**
 * App navigation (Navigation 3). The back stack is a plain list of keys we own; each screen
 * gets its own ViewModel scoped to its entry, created with the key's trip ID.
 */
@Composable
fun TripSplitNavHost() {
    val backStack = rememberNavBackStack(TripListKey)
    val back: () -> Unit = { backStack.removeLastOrNull() }

    NavDisplay(
        backStack = backStack,
        onBack = back,
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        entryProvider = entryProvider {
            entry<TripListKey> {
                TripListRoute(onOpenTrip = { tripId -> backStack.add(ExpensesKey(tripId)) })
            }
            entry<ExpensesKey> { key ->
                TripExpensesRoute(
                    tripId = key.tripId,
                    onBack = dropUnlessResumed(block = back),
                    onOpenBalances = dropUnlessResumed { backStack.add(BalancesKey(key.tripId)) },
                    onOpenSettleUp = dropUnlessResumed { backStack.add(SettleUpKey(key.tripId)) },
                )
            }
            entry<BalancesKey> { key ->
                BalancesRoute(
                    tripId = key.tripId,
                    onBack = dropUnlessResumed(block = back),
                    onOpenSettleUp = dropUnlessResumed {
                        // Replace Balances with Settle up so Back returns to the expenses screen.
                        backStack.removeLastOrNull()
                        backStack.add(SettleUpKey(key.tripId))
                    },
                )
            }
            entry<SettleUpKey> { key ->
                SettleUpRoute(tripId = key.tripId, onBack = dropUnlessResumed(block = back))
            }
        },
    )
}
