package com.example.tripsplit.data.repository

import com.example.tripsplit.data.local.dao.ExpenseDao
import com.example.tripsplit.data.local.dao.TripDao
import com.example.tripsplit.data.local.mapper.toDomain
import com.example.tripsplit.data.local.mapper.toEntities
import com.example.tripsplit.domain.model.CurrencyCode
import com.example.tripsplit.domain.model.ExchangeRate
import com.example.tripsplit.domain.model.Expense
import com.example.tripsplit.domain.model.Money
import com.example.tripsplit.domain.model.SplitMethod
import com.example.tripsplit.domain.split.SplitCalculator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** What the user entered for a new expense. The repository adds the ID, timestamps and locked rate. */
data class NewExpense(
    val tripId: String,
    val description: String,
    val amount: Money,
    val paidByMemberId: String,
    val split: SplitMethod,
    /** Defaults to "now" when null. */
    val occurredAtEpochMillis: Long? = null,
)

/** Thrown when an expense is in a currency the device has no cached rate for. */
class MissingExchangeRateException(val from: CurrencyCode, val to: CurrencyCode) :
    IllegalStateException("No cached exchange rate from $from to $to")

interface ExpenseRepository {
    fun observeExpenses(tripId: String): Flow<List<Expense>>

    /**
     * Logs an expense, locking in the latest cached rate from its currency to the trip's
     * base currency. Works fully offline.
     *
     * @throws MissingExchangeRateException if no cached rate exists for the currency.
     * @throws IllegalArgumentException if the split is invalid (e.g. exact amounts don't add up).
     */
    suspend fun logExpense(newExpense: NewExpense): Expense

    suspend fun deleteExpense(expenseId: String)
}

@Singleton
class RoomExpenseRepository @Inject constructor(
    private val expenseDao: ExpenseDao,
    private val tripDao: TripDao,
    private val exchangeRates: ExchangeRateRepository,
    private val clock: Clock,
) : ExpenseRepository {

    override fun observeExpenses(tripId: String): Flow<List<Expense>> =
        expenseDao.observeExpenses(tripId).map { rows -> rows.map { it.toDomain() } }

    override suspend fun logExpense(newExpense: NewExpense): Expense {
        val now = clock.millis()
        val trip = requireNotNull(tripDao.getTrip(newExpense.tripId)?.toDomain()) {
            "Unknown trip ${newExpense.tripId}"
        }
        val from = newExpense.amount.currency
        val to = trip.baseCurrency
        val lockedRate = if (from == to) {
            ExchangeRate.identity(to, now)
        } else {
            exchangeRates.latestRateTable()?.rate(from, to) ?: throw MissingExchangeRateException(from, to)
        }

        val expense = Expense(
            id = UUID.randomUUID().toString(),
            tripId = trip.id,
            description = newExpense.description.trim(),
            amount = newExpense.amount,
            paidByMemberId = newExpense.paidByMemberId,
            split = newExpense.split,
            lockedRate = lockedRate,
            occurredAtEpochMillis = newExpense.occurredAtEpochMillis ?: now,
        )
        // Fail fast on an invalid split instead of storing something balances can't compute.
        SplitCalculator.split(expense.amount, expense.split)

        val (entity, shares) = expense.toEntities(createdAt = now, now = now)
        expenseDao.saveExpense(entity, shares)
        return expense
    }

    override suspend fun deleteExpense(expenseId: String) {
        expenseDao.softDelete(expenseId, clock.millis())
    }
}
