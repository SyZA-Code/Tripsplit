package com.example.tripsplit.ui.expenses

import com.example.tripsplit.data.repository.ExchangeRateRepository
import com.example.tripsplit.data.repository.ExpenseRepository
import com.example.tripsplit.data.repository.MissingExchangeRateException
import com.example.tripsplit.data.repository.NewExpense
import com.example.tripsplit.data.repository.TripRepository
import com.example.tripsplit.data.repository.TripSummary
import com.example.tripsplit.domain.currency.RateTable
import com.example.tripsplit.domain.model.CurrencyCode
import com.example.tripsplit.domain.model.ExchangeRate
import com.example.tripsplit.domain.model.Expense
import com.example.tripsplit.domain.model.Member
import com.example.tripsplit.domain.model.SplitMethod
import com.example.tripsplit.domain.model.Trip
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
class TripExpensesViewModelTest {

    private val usd = CurrencyCode("USD")
    private val eur = CurrencyCode("EUR")
    private val clock = Clock.fixed(Instant.parse("2026-12-20T12:00:00Z"), ZoneOffset.UTC)
    private val trip = Trip("t1", "Lisbon", usd, setOf(eur), createdAtEpochMillis = 0)
    private val members = listOf(Member("a", "t1", "Alex", usd), Member("s", "t1", "Sam", usd))
    private val rates = RateTable(usd, mapOf(eur to BigDecimal("0.80")), fetchedAtEpochMillis = 0)

    private lateinit var trips: FakeTripRepository
    private lateinit var rateRepo: FakeRateRepository
    private lateinit var expenses: FakeExpenseRepository
    private lateinit var defaultLocale: Locale

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        defaultLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
        trips = FakeTripRepository(listOf(trip), members)
        rateRepo = FakeRateRepository(rates)
        expenses = FakeExpenseRepository(trips, rateRepo)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        Locale.setDefault(defaultLocale)
    }

    private fun TestScope.createViewModel(): TripExpensesViewModel {
        val vm = TripExpensesViewModel(trip.id, trips, expenses, rateRepo, clock)
        // Keep the WhileSubscribed state flows active, like a visible screen would.
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        return vm
    }

    private fun TripExpensesViewModel.ready() = uiState.value as TripExpensesUiState.Ready

    @Test
    fun `shows the trip with an empty expense list`() = runTest {
        val state = createViewModel().ready()
        assertThat(state.tripName).isEqualTo("Lisbon")
        assertThat(state.tripSubtitle).isEqualTo("2 travelers · USD")
        assertThat(state.totalSpent).isEqualTo("$0.00")
        assertThat(state.expenses).isEmpty()
        assertThat(state.currencies).containsExactly("USD", "EUR").inOrder()
        assertThat(state.form).isNull()
    }

    @Test
    fun `opening the form applies defaults - local currency, first payer, everyone splits`() = runTest {
        val vm = createViewModel()
        vm.onAddExpenseClick()
        val form = vm.ready().form!!
        assertThat(form.currency).isEqualTo("EUR")
        assertThat(form.paidById).isEqualTo("a")
        assertThat(form.participantIds).containsExactly("a", "s")
        assertThat(form.descriptionError).isNull() // errors hidden until first save
    }

    @Test
    fun `saving an empty form shows errors and saves nothing`() = runTest {
        val vm = createViewModel()
        vm.onAddExpenseClick()
        vm.onParticipantToggle("a")
        vm.onParticipantToggle("s")
        vm.onSaveExpense()

        val form = vm.ready().form!!
        assertThat(form.descriptionError).isEqualTo("Add a description")
        assertThat(form.amountError).isEqualTo("Enter an amount")
        assertThat(form.participantsError).isEqualTo("Pick at least one person")
        assertThat(expenses.saved).isEmpty()
    }

    @Test
    fun `too many decimals for the currency is rejected`() = runTest {
        val vm = createViewModel()
        vm.onAddExpenseClick()
        vm.onDescriptionChange("Coffee")
        vm.onAmountChange("1.234")
        vm.onSaveExpense()
        assertThat(vm.ready().form!!.amountError).isEqualTo("Use at most 2 decimals")
    }

    @Test
    fun `valid expense is saved, sheet closes, list shows locked conversion`() = runTest {
        val vm = createViewModel()
        vm.onAddExpenseClick()
        vm.onDescriptionChange("  Dinner ")
        vm.onAmountChange("40,00") // comma decimal separator is accepted
        assertThat(vm.ready().form!!.conversionHint).isEqualTo("≈ $50.00 · 1 EUR = 1.25 USD")
        vm.onPaidBySelect("s")
        vm.onSaveExpense()

        val saved = expenses.saved.single()
        assertThat(saved.description).isEqualTo("Dinner")
        assertThat(saved.amount.minorUnits).isEqualTo(4000)
        assertThat(saved.paidByMemberId).isEqualTo("s")
        assertThat(saved.split).isEqualTo(SplitMethod.Equal(setOf("a", "s")))

        val state = vm.ready()
        assertThat(state.form).isNull()
        assertThat(state.totalSpent).isEqualTo("$50.00")
        val row = state.expenses.single()
        assertThat(row.amount).isEqualTo("€40.00")
        assertThat(row.convertedAmount).isEqualTo("$50.00")
        assertThat(row.details).isEqualTo("Sam paid · Dec 20 · Split equally")
    }

    @Test
    fun `missing exchange rate is shown as a form error`() = runTest {
        expenses.failWith = MissingExchangeRateException(eur, usd)
        val vm = createViewModel()
        vm.onAddExpenseClick()
        vm.onDescriptionChange("Museum")
        vm.onAmountChange("12")
        vm.onSaveExpense()

        val form = vm.ready().form!!
        assertThat(form.generalError).contains("No saved rate for EUR")
        assertThat(form.isSaving).isFalse()
    }

    // region Fakes

    private class FakeTripRepository(trips: List<Trip>, members: List<Member>) : TripRepository {
        val trips = MutableStateFlow(trips)
        val members = MutableStateFlow(members)
        override fun observeTrips(): Flow<List<Trip>> = trips
        override fun observeTripSummaries() = trips.map { list -> list.map { TripSummary(it, 0, 0) } }
        override fun observeTrip(tripId: String) = trips.map { list -> list.find { it.id == tripId } }
        override fun observeMembers(tripId: String) = members.map { list -> list.filter { it.tripId == tripId } }
        override suspend fun createTrip(trip: Trip, members: List<Member>) {
            trips.update { it + trip }
            this.members.update { it + members }
        }
        override suspend fun addMember(member: Member) = members.update { it + member }
    }

    private class FakeRateRepository(table: RateTable?) : ExchangeRateRepository {
        private val table = MutableStateFlow(table)
        override fun observeRateTable(): Flow<RateTable?> = table
        override suspend fun latestRateTable(): RateTable? = table.value
        override suspend fun saveRateTable(table: RateTable) {
            this.table.value = table
        }
    }

    private class FakeExpenseRepository(
        private val trips: FakeTripRepository,
        private val rates: FakeRateRepository,
    ) : ExpenseRepository {
        private val expenses = MutableStateFlow<List<Expense>>(emptyList())
        val saved get() = expenses.value
        var failWith: Exception? = null

        override fun observeExpenses(tripId: String) = expenses.map { list -> list.filter { it.tripId == tripId } }

        override suspend fun logExpense(newExpense: NewExpense): Expense {
            failWith?.let { throw it }
            val base = trips.trips.value.first { it.id == newExpense.tripId }.baseCurrency
            val rate = if (newExpense.amount.currency == base) ExchangeRate.identity(base)
            else rates.latestRateTable()!!.rate(newExpense.amount.currency, base)!!
            val expense = Expense(
                id = "e${expenses.value.size + 1}",
                tripId = newExpense.tripId,
                description = newExpense.description,
                amount = newExpense.amount,
                paidByMemberId = newExpense.paidByMemberId,
                split = newExpense.split,
                lockedRate = rate,
                occurredAtEpochMillis = Instant.parse("2026-12-20T10:00:00Z").toEpochMilli(),
            )
            expenses.update { listOf(expense) + it }
            return expense
        }

        override suspend fun deleteExpense(expenseId: String) =
            expenses.update { list -> list.filterNot { it.id == expenseId } }
    }

    // endregion
}
