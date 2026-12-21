package com.example.tripsplit.ui.trips

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.tripsplit.data.repository.ExchangeRateRepository
import com.example.tripsplit.data.repository.SyncResult
import com.example.tripsplit.data.repository.TripRepository
import com.example.tripsplit.data.repository.TripSummary
import com.example.tripsplit.domain.currency.RateTable
import com.example.tripsplit.data.sync.SyncCoordinator
import com.example.tripsplit.data.sync.SyncState
import com.example.tripsplit.domain.model.CurrencyCode
import com.example.tripsplit.domain.model.Member
import com.example.tripsplit.domain.model.Trip
import com.example.tripsplit.ui.format.formatDateTime
import com.example.tripsplit.ui.state.RetryTrigger
import kotlinx.coroutines.CancellationException
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.util.Currency
import java.util.Locale
import java.util.UUID
import javax.inject.Inject

data class TripListUiState(
    val isLoading: Boolean = true,
    /** True when the trip list couldn't be read; the screen shows a retry. */
    val loadFailed: Boolean = false,
    val sync: SyncStatusUi? = null,
    val trips: List<TripRowUi> = emptyList(),
    /** Currencies with a cached rate, offered as home/local currency choices. */
    val currencies: List<String> = emptyList(),
    /** Non-null while the "New trip" sheet is open. */
    val form: NewTripFormUi? = null,
)

enum class SyncTone { SYNCED, WAITING, SYNCING, PROBLEM }

data class SyncStatusUi(
    /** e.g. "Synced Dec 20, 14:05" or "3 changes waiting to sync". */
    val text: String,
    val tone: SyncTone,
    val canRetry: Boolean,
)

data class TripRowUi(
    val id: String,
    val name: String,
    /** e.g. "3 travelers · 12 expenses" */
    val details: String,
    val currency: String,
)

data class NewTripFormUi(
    val name: String,
    val baseCurrency: String,
    val localCurrencies: Set<String>,
    val travelerInput: String,
    val travelers: List<String>,
    val nameError: String?,
    val travelersError: String?,
    /** Error not tied to a field, e.g. the save failed. */
    val generalError: String?,
    val isSaving: Boolean,
)

@HiltViewModel
class TripListViewModel @Inject constructor(
    private val tripRepository: TripRepository,
    rateRepository: ExchangeRateRepository,
    private val syncCoordinator: SyncCoordinator,
    private val clock: Clock,
) : ViewModel() {

    private val retryTrigger = RetryTrigger()

    private val form = MutableStateFlow<FormInput?>(null)
    private val createdTrips = Channel<String>(Channel.BUFFERED)

    /** One-shot events: ID of a trip that was just created, so the screen can open it. */
    val tripCreated: Flow<String> = createdTrips.receiveAsFlow()

    val uiState: StateFlow<TripListUiState> = retryTrigger.guard(
        loading = TripListUiState(),
        error = { TripListUiState(isLoading = false, loadFailed = true) },
    ) {
        combine(
            tripRepository.observeTripSummaries(),
            rateRepository.observeRateTable(),
            form,
            syncCoordinator.state,
        ) { summaries, rates, input, sync -> buildState(summaries, rates, input, sync) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TripListUiState())

    private fun buildState(
        summaries: List<TripSummary>,
        rates: RateTable?,
        input: FormInput?,
        sync: SyncState,
    ): TripListUiState {
        val currencies = (listOfNotNull(rates?.quoteBase) + rates?.rates?.keys.orEmpty())
            .map { it.value }
            .distinct()
            .sorted()
            .ifEmpty { listOf(defaultCurrency(emptyList())) }
        return TripListUiState(
            isLoading = false,
            sync = if (syncCoordinator.isEnabled) sync.toUi() else null,
            trips = summaries.map { s ->
                val travelers = if (s.memberCount == 1) "1 traveler" else "${s.memberCount} travelers"
                val expenses = if (s.expenseCount == 1) "1 expense" else "${s.expenseCount} expenses"
                TripRowUi(s.trip.id, s.trip.name, "$travelers · $expenses", s.trip.baseCurrency.value)
            },
            currencies = currencies,
            form = input?.toUi(currencies),
        )
    }

    private fun SyncState.toUi(): SyncStatusUi {
        val changes = if (pendingChanges == 1) "1 change" else "$pendingChanges changes"
        val lastFailed = lastResult is SyncResult.Offline || lastResult is SyncResult.Failed
        return when {
            isSyncing -> SyncStatusUi("Syncing…", SyncTone.SYNCING, canRetry = false)
            pendingChanges > 0 && lastFailed ->
                SyncStatusUi("$changes not synced · can't reach server", SyncTone.PROBLEM, canRetry = true)
            pendingChanges > 0 -> SyncStatusUi("$changes waiting to sync", SyncTone.WAITING, canRetry = false)
            lastResult is SyncResult.Failed -> SyncStatusUi("Last sync failed", SyncTone.PROBLEM, canRetry = true)
            lastSuccessAt != null ->
                SyncStatusUi("Synced ${formatDateTime(lastSuccessAt, clock.zone)}", SyncTone.SYNCED, canRetry = false)
            else -> SyncStatusUi("Not synced yet", SyncTone.WAITING, canRetry = true)
        }
    }

    // region Events

    fun onRetryLoad() = retryTrigger.retry()

    fun onRetrySync() {
        viewModelScope.launch { syncCoordinator.requestSync(force = true) }
    }

    fun onNewTripClick() {
        form.value = FormInput(baseCurrency = defaultCurrency(uiState.value.currencies))
    }

    fun onDismissForm() {
        if (form.value?.isSaving != true) form.value = null
    }

    fun onNameChange(value: String) = form.update { it?.copy(name = value) }

    fun onBaseCurrencySelect(code: String) =
        form.update { it?.copy(baseCurrency = code, localCurrencies = it.localCurrencies - code) }

    fun onLocalCurrencyToggle(code: String) = form.update { input ->
        input?.copy(
            localCurrencies = if (code in input.localCurrencies) input.localCurrencies - code
            else input.localCurrencies + code,
        )
    }

    fun onTravelerInputChange(value: String) = form.update { it?.copy(travelerInput = value.take(40)) }

    fun onAddTraveler() = form.update { input ->
        val name = input?.travelerInput?.trim().orEmpty()
        when {
            input == null -> null
            name.isEmpty() -> input
            input.travelers.any { it.equals(name, ignoreCase = true) } -> input.copy(travelerInput = "")
            else -> input.copy(travelers = input.travelers + name, travelerInput = "")
        }
    }

    fun onRemoveTraveler(name: String) = form.update { it?.copy(travelers = it.travelers - name) }

    fun onCreateTrip() {
        // A name still sitting in the input box counts as added.
        onAddTraveler()
        val input = form.value ?: return
        if (input.isSaving) return
        val name = input.name.trim()
        if (name.isEmpty() || input.travelers.size < MIN_TRAVELERS) {
            form.value = input.copy(showErrors = true)
            return
        }
        form.value = input.copy(isSaving = true)

        viewModelScope.launch {
            try {
                createTrip(input, name)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                form.value = input.copy(isSaving = false, generalError = "Couldn't save the trip. Please try again.")
            }
        }
    }

    private suspend fun createTrip(input: FormInput, name: String) {
        val base = CurrencyCode(input.baseCurrency)
        val trip = Trip(
            id = UUID.randomUUID().toString(),
            name = name,
            baseCurrency = base,
            plannedCurrencies = input.localCurrencies.map(::CurrencyCode).toSet() - base,
            createdAtEpochMillis = clock.millis(),
        )
        val members = input.travelers.map { traveler ->
            Member(id = UUID.randomUUID().toString(), tripId = trip.id, name = traveler, homeCurrency = base)
        }
        tripRepository.createTrip(trip, members)
        form.value = null
        createdTrips.send(trip.id)
    }

    // endregion

    private data class FormInput(
        val name: String = "",
        val baseCurrency: String,
        val localCurrencies: Set<String> = emptySet(),
        val travelerInput: String = "",
        val travelers: List<String> = listOf("You"),
        val showErrors: Boolean = false,
        val generalError: String? = null,
        val isSaving: Boolean = false,
    ) {
        fun toUi(currencies: List<String>) = NewTripFormUi(
            name = name,
            baseCurrency = baseCurrency,
            localCurrencies = localCurrencies.filterTo(LinkedHashSet()) { it in currencies },
            travelerInput = travelerInput,
            travelers = travelers,
            nameError = "Give the trip a name".takeIf { showErrors && name.isBlank() },
            travelersError = "Add at least $MIN_TRAVELERS travelers".takeIf {
                showErrors && travelers.size < MIN_TRAVELERS
            },
            generalError = generalError,
            isSaving = isSaving,
        )
    }

    /** The device's currency if we have a rate for it, else USD. */
    private fun defaultCurrency(available: List<String>): String {
        val local = runCatching { Currency.getInstance(Locale.getDefault()).currencyCode }.getOrNull()
        return when {
            local != null && (available.isEmpty() || local in available) -> local
            "USD" in available || available.isEmpty() -> "USD"
            else -> available.first()
        }
    }

    private companion object {
        const val MIN_TRAVELERS = 2
    }
}
