package com.example.tripsplit.ui.settleup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.tripsplit.data.repository.BalanceRepository
import com.example.tripsplit.data.repository.SettlementRepository
import com.example.tripsplit.data.repository.TripBalances
import com.example.tripsplit.domain.model.CurrencyCode
import com.example.tripsplit.domain.model.Money
import com.example.tripsplit.ui.format.format
import com.example.tripsplit.ui.format.formatShortDate
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import com.example.tripsplit.ui.state.RetryTrigger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock

sealed interface SettleUpUiState {
    data object Loading : SettleUpUiState
    data object NotFound : SettleUpUiState
    data object Error : SettleUpUiState
    data class Ready(
        val tripName: String,
        val suggestions: List<SuggestionUi>,
        val history: List<SettlementRowUi>,
        val allSettled: Boolean,
    ) : SettleUpUiState
}

data class SuggestionUi(
    /** Stable key for the row and for "mark paid". */
    val key: String,
    val fromId: String,
    val toId: String,
    /** "Sam pays Alex" */
    val title: String,
    val amount: String,
    val amountMinor: Long,
    val currency: String,
    /** True while this payment is being recorded. */
    val isSaving: Boolean,
)

data class SettlementRowUi(
    val id: String,
    /** "Sam paid Alex" */
    val title: String,
    val date: String,
    val amount: String,
)

@HiltViewModel(assistedFactory = SettleUpViewModel.Factory::class)
class SettleUpViewModel @AssistedInject constructor(
    @Assisted private val tripId: String,
    balanceRepository: BalanceRepository,
    private val settlementRepository: SettlementRepository,
    private val clock: Clock,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(tripId: String): SettleUpViewModel
    }

    /** Keys of suggestions currently being saved, so the button can't be double-tapped. */
    private val saving = MutableStateFlow<Set<String>>(emptySet())
    private val retryTrigger = RetryTrigger()
    private val messageChannel = Channel<String>(Channel.BUFFERED)

    /** One-shot messages for a snackbar, e.g. a payment that failed to save. */
    val messages: Flow<String> = messageChannel.receiveAsFlow()

    val uiState: StateFlow<SettleUpUiState> =
        retryTrigger.guard(loading = SettleUpUiState.Loading, error = { SettleUpUiState.Error }) {
            combine(balanceRepository.observeBalances(tripId), saving) { balances, savingKeys ->
                balances?.toUiState(savingKeys) ?: SettleUpUiState.NotFound
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettleUpUiState.Loading)

    /** Records the suggested payment as done. Balances (and the suggestions) update automatically. */
    fun onMarkPaid(suggestion: SuggestionUi) {
        if (suggestion.key in saving.value) return
        saving.update { it + suggestion.key }
        viewModelScope.launch {
            try {
                settlementRepository.recordSettlement(
                    tripId = tripId,
                    fromMemberId = suggestion.fromId,
                    toMemberId = suggestion.toId,
                    amount = Money(suggestion.amountMinor, CurrencyCode(suggestion.currency)),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                messageChannel.send("Couldn't record the payment. Please try again.")
            } finally {
                saving.update { it - suggestion.key }
            }
        }
    }

    /** Removes a recorded payment (e.g. tapped by mistake). */
    fun onUndo(settlementId: String) {
        viewModelScope.launch {
            try {
                settlementRepository.deleteSettlement(settlementId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                messageChannel.send("Couldn't undo that payment. Please try again.")
            }
        }
    }

    fun onRetry() = retryTrigger.retry()

    private fun TripBalances.toUiState(savingKeys: Set<String>): SettleUpUiState.Ready {
        val names = members.associate { it.member.id to it.member.name }
        fun name(id: String) = names[id] ?: "Someone"
        return SettleUpUiState.Ready(
            tripName = trip.name,
            suggestions = suggestedTransfers.map { t ->
                val key = "${t.fromMemberId}->${t.toMemberId}:${t.amount.minorUnits}"
                SuggestionUi(
                    key = key,
                    fromId = t.fromMemberId,
                    toId = t.toMemberId,
                    title = "${name(t.fromMemberId)} pays ${name(t.toMemberId)}",
                    amount = t.amount.format(),
                    amountMinor = t.amount.minorUnits,
                    currency = t.amount.currency.value,
                    isSaving = key in savingKeys,
                )
            },
            history = settlements.map { s ->
                SettlementRowUi(
                    id = s.id,
                    title = "${name(s.fromMemberId)} paid ${name(s.toMemberId)}",
                    date = formatShortDate(s.settledAtEpochMillis, clock.zone),
                    amount = s.amount.format(),
                )
            },
            allSettled = suggestedTransfers.isEmpty(),
        )
    }
}
