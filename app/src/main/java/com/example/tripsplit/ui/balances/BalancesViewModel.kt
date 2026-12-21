package com.example.tripsplit.ui.balances

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.tripsplit.data.repository.BalanceRepository
import com.example.tripsplit.data.repository.TripBalances
import com.example.tripsplit.ui.format.format
import com.example.tripsplit.ui.state.RetryTrigger
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

sealed interface BalancesUiState {
    data object Loading : BalancesUiState
    data object NotFound : BalancesUiState
    data object Error : BalancesUiState
    data class Ready(
        val tripName: String,
        val members: List<MemberBalanceUi>,
        val transfers: List<TransferUi>,
        val allSettled: Boolean,
    ) : BalancesUiState
}

enum class BalanceTone { OWED, OWES, EVEN }

data class MemberBalanceUi(
    val id: String,
    val name: String,
    /** "Gets back $45.20", "Owes $30.00" or "Settled up". */
    val status: String,
    val tone: BalanceTone,
    /** "Paid $120.00 · Share $74.80" */
    val paidAndShare: String,
    /** Net amount in the member's home currency when it differs from the trip's, e.g. "≈ CA$61.92". */
    val homeCurrencyAmount: String?,
)

data class TransferUi(val from: String, val to: String, val amount: String)

@HiltViewModel(assistedFactory = BalancesViewModel.Factory::class)
class BalancesViewModel @AssistedInject constructor(
    @Assisted tripId: String,
    balanceRepository: BalanceRepository,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(tripId: String): BalancesViewModel
    }

    private val retryTrigger = RetryTrigger()

    val uiState: StateFlow<BalancesUiState> =
        retryTrigger.guard(loading = BalancesUiState.Loading, error = { BalancesUiState.Error }) {
            balanceRepository.observeBalances(tripId).map { it?.toUiState() ?: BalancesUiState.NotFound }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BalancesUiState.Loading)

    fun onRetry() = retryTrigger.retry()

    private fun TripBalances.toUiState(): BalancesUiState.Ready {
        val names = members.associate { it.member.id to it.member.name }
        return BalancesUiState.Ready(
            tripName = trip.name,
            members = members
                .sortedByDescending { it.net.minorUnits }
                .map { balance ->
                    val net = balance.net
                    val absolute = if (net.minorUnits < 0) -net else net
                    val home = balance.member.homeCurrency
                    MemberBalanceUi(
                        id = balance.member.id,
                        name = balance.member.name,
                        status = when {
                            net.minorUnits > 0 -> "Gets back ${absolute.format()}"
                            net.minorUnits < 0 -> "Owes ${absolute.format()}"
                            else -> "Settled up"
                        },
                        tone = when {
                            net.minorUnits > 0 -> BalanceTone.OWED
                            net.minorUnits < 0 -> BalanceTone.OWES
                            else -> BalanceTone.EVEN
                        },
                        paidAndShare = "Paid ${balance.paid.format()} · Share ${balance.share.format()}",
                        homeCurrencyAmount = if (home == trip.baseCurrency || net.isZero) null
                        else rates?.convert(absolute, home)?.let { "≈ ${it.format()}" },
                    )
                },
            transfers = suggestedTransfers.map {
                TransferUi(
                    from = names[it.fromMemberId] ?: "Someone",
                    to = names[it.toMemberId] ?: "Someone",
                    amount = it.amount.format(),
                )
            },
            allSettled = suggestedTransfers.isEmpty(),
        )
    }
}
