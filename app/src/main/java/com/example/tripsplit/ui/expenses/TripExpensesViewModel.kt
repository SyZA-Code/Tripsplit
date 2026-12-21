package com.example.tripsplit.ui.expenses

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.tripsplit.data.repository.ExchangeRateRepository
import com.example.tripsplit.data.repository.ExpenseRepository
import com.example.tripsplit.data.repository.MissingExchangeRateException
import com.example.tripsplit.data.repository.NewExpense
import com.example.tripsplit.data.repository.TripRepository
import com.example.tripsplit.domain.currency.RateTable
import com.example.tripsplit.domain.model.CurrencyCode
import com.example.tripsplit.domain.model.Expense
import com.example.tripsplit.domain.model.Member
import com.example.tripsplit.domain.model.Money
import com.example.tripsplit.domain.model.SplitMethod
import com.example.tripsplit.domain.model.Trip
import com.example.tripsplit.ui.format.format
import com.example.tripsplit.ui.format.formatDateTime
import com.example.tripsplit.ui.format.formatShortDate
import com.example.tripsplit.ui.state.RetryTrigger
import kotlinx.coroutines.CancellationException
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.MathContext
import java.time.Clock

/**
 * Drives the expense list + add-expense form for one trip.
 *
 * Data flows one way: repositories (Room Flows) + the in-progress form are combined into a
 * single [TripExpensesUiState]. Any DB change — including ones made by sync later — updates
 * the screen automatically.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = TripExpensesViewModel.Factory::class)
class TripExpensesViewModel @AssistedInject constructor(
    @Assisted private val tripId: String,
    tripRepository: TripRepository,
    private val expenseRepository: ExpenseRepository,
    exchangeRateRepository: ExchangeRateRepository,
    private val clock: Clock,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(tripId: String): TripExpensesViewModel
    }

    private val retryTrigger = RetryTrigger()

    private val tripData: StateFlow<TripData> =
        retryTrigger.guard(loading = TripData.Loading, error = { TripData.Failed }) {
            tripRepository.observeTrip(tripId)
                .distinctUntilChanged()
                .flatMapLatest { trip ->
                    if (trip == null) {
                        flowOf(TripData.None)
                    } else {
                        combine(
                            tripRepository.observeMembers(trip.id),
                            expenseRepository.observeExpenses(trip.id),
                            exchangeRateRepository.observeRateTable(),
                        ) { members, expenses, rates -> TripData.Loaded(trip, members, expenses, rates) }
                    }
                }
        }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), TripData.Loading)

    /** Raw form input; null = sheet closed. Unset fields fall back to sensible defaults. */
    private val form = MutableStateFlow<FormInput?>(null)

    val uiState: StateFlow<TripExpensesUiState> =
        combine(tripData, form) { data, input ->
            when (data) {
                TripData.Loading -> TripExpensesUiState.Loading
                TripData.None -> TripExpensesUiState.NoTrip
                TripData.Failed -> TripExpensesUiState.Error
                is TripData.Loaded -> data.toUiState(input)
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), TripExpensesUiState.Loading)

    // region Events

    fun onRetry() = retryTrigger.retry()

    fun onAddExpenseClick() {
        form.value = FormInput()
    }

    fun onDismissForm() {
        if (form.value?.isSaving != true) form.value = null
    }

    fun onDescriptionChange(value: String) = form.update { it?.copy(description = value, generalError = null) }

    fun onAmountChange(value: String) {
        val cleaned = value.filter { it.isDigit() || it == '.' || it == ',' }.take(MAX_AMOUNT_LENGTH)
        form.update { it?.copy(amount = cleaned, generalError = null) }
    }

    fun onCurrencySelect(code: String) = form.update { it?.copy(currency = code, generalError = null) }

    fun onPaidBySelect(memberId: String) = form.update { it?.copy(paidById = memberId) }

    fun onParticipantToggle(memberId: String) {
        val data = tripData.value as? TripData.Loaded ?: return
        form.update { input ->
            input ?: return@update null
            val current = input.participantIds ?: data.members.map { it.id }.toSet()
            input.copy(participantIds = if (memberId in current) current - memberId else current + memberId)
        }
    }

    fun onSaveExpense() {
        val data = tripData.value as? TripData.Loaded ?: return
        val input = form.value ?: return
        if (input.isSaving) return

        val resolved = input.resolve(data)
        val validation = validate(resolved, data)
        val amount = validation.amount
        if (!validation.isValid || amount == null || resolved.paidById == null) {
            form.value = input.copy(showErrors = true)
            return
        }

        form.value = input.copy(isSaving = true, showErrors = true, generalError = null)
        viewModelScope.launch {
            try {
                expenseRepository.logExpense(
                    NewExpense(
                        tripId = data.trip.id,
                        description = resolved.description,
                        amount = amount,
                        paidByMemberId = resolved.paidById,
                        split = SplitMethod.Equal(resolved.participantIds),
                    ),
                )
                form.value = null
            } catch (e: MissingExchangeRateException) {
                form.update {
                    it?.copy(
                        isSaving = false,
                        generalError = "No saved rate for ${e.from}. Connect once to download rates.",
                    )
                }
            } catch (e: IllegalArgumentException) {
                form.update { it?.copy(isSaving = false, generalError = e.message ?: "Couldn't save expense") }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                form.update { it?.copy(isSaving = false, generalError = "Couldn't save the expense. Please try again.") }
            }
        }
    }

    // endregion

    // region Mapping

    private fun TripData.Loaded.toUiState(input: FormInput?): TripExpensesUiState.Ready {
        val base = trip.baseCurrency
        val names = members.associate { it.id to it.name }
        val zone = clock.zone

        val rows = expenses.map { expense ->
            val payer = names[expense.paidByMemberId] ?: "Someone"
            val details = listOf(
                "$payer paid",
                formatShortDate(expense.occurredAtEpochMillis, zone),
                splitLabel(expense, names),
            ).joinToString(" · ")
            ExpenseRowUi(
                id = expense.id,
                description = expense.description,
                details = details,
                amount = expense.amount.format(),
                convertedAmount = if (expense.amount.currency == base) null else expense.baseAmount.format(),
            )
        }

        val total = Money(expenses.sumOf { it.baseAmount.minorUnits }, base)
        val travelers = if (members.size == 1) "1 traveler" else "${members.size} travelers"

        return TripExpensesUiState.Ready(
            tripName = trip.name,
            tripSubtitle = "$travelers · $base",
            totalSpent = total.format(),
            ratesStatus = rates?.let { "Rates updated ${formatDateTime(it.fetchedAtEpochMillis, zone)}" }
                ?: "No rates downloaded",
            expenses = rows,
            members = members.map { MemberUi(it.id, it.name) },
            currencies = availableCurrencies().map { it.value },
            form = input?.let { toFormUi(it) },
        )
    }

    private fun splitLabel(expense: Expense, names: Map<String, String>): String {
        val split = expense.split as? SplitMethod.Equal ?: return "Custom split"
        val ids = split.participantIds
        return when {
            ids.size == 1 -> "For ${names[ids.first()] ?: "1 person"}"
            ids.size == names.size -> "Split equally"
            else -> "Split ${ids.size} ways"
        }
    }

    private fun TripData.Loaded.toFormUi(input: FormInput): AddExpenseFormUi {
        val resolved = input.resolve(this)
        val validation = validate(resolved, this)
        val show = input.showErrors
        return AddExpenseFormUi(
            description = input.description,
            amount = input.amount,
            currency = resolved.currency.value,
            paidById = resolved.paidById.orEmpty(),
            participantIds = resolved.participantIds,
            conversionHint = conversionHint(validation.amount),
            descriptionError = validation.descriptionError.takeIf { show },
            amountError = validation.amountError.takeIf { show },
            participantsError = validation.participantsError.takeIf { show },
            generalError = input.generalError ?: "Add travelers to this trip first".takeIf { members.isEmpty() },
            isSaving = input.isSaving,
        )
    }

    private fun TripData.Loaded.conversionHint(amount: Money?): String? {
        if (amount == null || amount.currency == trip.baseCurrency) return null
        val rate = rates?.rate(amount.currency, trip.baseCurrency) ?: return null
        val shownRate = rate.rate.round(MathContext(5)).stripTrailingZeros().toPlainString()
        return "≈ ${rate.convert(amount).format()} · 1 ${rate.from} = $shownRate ${rate.to}"
    }

    // endregion

    // region Form logic

    private data class FormInput(
        val description: String = "",
        val amount: String = "",
        val currency: String? = null,
        val paidById: String? = null,
        val participantIds: Set<String>? = null,
        /** Field errors are only shown after the first save attempt. */
        val showErrors: Boolean = false,
        val generalError: String? = null,
        val isSaving: Boolean = false,
    )

    private data class ResolvedForm(
        val description: String,
        val amountText: String,
        val currency: CurrencyCode,
        val paidById: String?,
        val participantIds: Set<String>,
    )

    private class Validation(
        val descriptionError: String?,
        val amountError: String?,
        val participantsError: String?,
        val amount: Money?,
    ) {
        val isValid get() = descriptionError == null && amountError == null && participantsError == null
    }

    /** Fills unset fields: local currency of the trip, first traveler pays, everyone splits. */
    private fun FormInput.resolve(data: TripData.Loaded): ResolvedForm {
        val memberIds = data.members.map { it.id }
        val currencies = data.availableCurrencies()
        val defaultCurrency = data.trip.plannedCurrencies.sortedBy { it.value }.firstOrNull { it in currencies }
            ?: data.trip.baseCurrency
        return ResolvedForm(
            description = description.trim(),
            amountText = amount,
            currency = currencies.firstOrNull { it.value == currency } ?: defaultCurrency,
            paidById = paidById?.takeIf { it in memberIds } ?: memberIds.firstOrNull(),
            participantIds = (participantIds ?: memberIds.toSet()).filterTo(LinkedHashSet()) { it in memberIds },
        )
    }

    private fun validate(form: ResolvedForm, data: TripData.Loaded): Validation {
        val descriptionError = if (form.description.isEmpty()) "Add a description" else null

        var amount: Money? = null
        val amountError = run {
            val number = parseAmount(form.amountText)
            val digits = form.currency.fractionDigits
            when {
                number == null || number.signum() <= 0 -> "Enter an amount"
                number.stripTrailingZeros().scale() > digits ->
                    if (digits == 0) "${form.currency} has no decimals" else "Use at most $digits decimals"
                else -> {
                    amount = Money.ofMajor(number, form.currency)
                    null
                }
            }
        }

        val participantsError = when {
            data.members.isEmpty() -> null // reported as a general error instead
            form.participantIds.isEmpty() -> "Pick at least one person"
            else -> null
        }
        return Validation(descriptionError, amountError, participantsError, amount)
    }

    /** Accepts "12.50" and "12,50"; rejects anything ambiguous. */
    private fun parseAmount(text: String): BigDecimal? {
        val normalized = if (',' in text && '.' !in text) text.replace(',', '.') else text.replace(",", "")
        return normalized.toBigDecimalOrNull()
    }

    // endregion

    private sealed interface TripData {
        data object Loading : TripData
        data object None : TripData
        data object Failed : TripData
        data class Loaded(
            val trip: Trip,
            val members: List<Member>,
            val expenses: List<Expense>,
            val rates: RateTable?,
        ) : TripData {
            /** Base currency first, then planned ones, then everything else we have a rate for. */
            fun availableCurrencies(): List<CurrencyCode> {
                val base = trip.baseCurrency
                val candidates = listOf(base) +
                    trip.plannedCurrencies.sortedBy { it.value } +
                    listOfNotNull(rates?.quoteBase) +
                    rates?.rates?.keys.orEmpty().sortedBy { it.value }
                return candidates.distinct().filter { it == base || rates?.supports(it) == true }
            }
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
        const val MAX_AMOUNT_LENGTH = 12
    }
}
