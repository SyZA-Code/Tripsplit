package com.example.tripsplit.data.repository

import com.example.tripsplit.domain.balance.BalanceCalculator
import com.example.tripsplit.domain.balance.SettlementPlanner
import com.example.tripsplit.domain.currency.RateTable
import com.example.tripsplit.domain.model.Member
import com.example.tripsplit.domain.model.Money
import com.example.tripsplit.domain.model.Settlement
import com.example.tripsplit.domain.model.Transfer
import com.example.tripsplit.domain.model.Trip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import javax.inject.Inject
import javax.inject.Singleton

/** One traveler's position, all in the trip base currency. */
data class MemberBalance(
    val member: Member,
    /** Total this member paid for group expenses. */
    val paid: Money,
    /** This member's share of all expenses. */
    val share: Money,
    /** Positive = is owed money, negative = owes. Includes recorded settle-up payments. */
    val net: Money,
)

data class TripBalances(
    val trip: Trip,
    val members: List<MemberBalance>,
    /** Fewest payments that settle everyone. Empty when all square. */
    val suggestedTransfers: List<Transfer>,
    /** Payments already recorded, newest first. */
    val settlements: List<Settlement>,
    /** Latest cached rates, for showing amounts in each member's home currency. */
    val rates: RateTable?,
)

/**
 * Derived data: combines trips, expenses, settlements and rates (each a Room Flow) and runs
 * the pure domain math. Any change to the underlying tables recomputes balances automatically.
 */
interface BalanceRepository {
    /** Emits null if the trip doesn't exist (or was deleted). */
    fun observeBalances(tripId: String): Flow<TripBalances?>
}

@Singleton
class DefaultBalanceRepository @Inject constructor(
    private val trips: TripRepository,
    private val expenses: ExpenseRepository,
    private val settlements: SettlementRepository,
    private val rates: ExchangeRateRepository,
) : BalanceRepository {

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeBalances(tripId: String): Flow<TripBalances?> =
        trips.observeTrip(tripId).flatMapLatest { trip ->
            if (trip == null) {
                flowOf(null)
            } else {
                combine(
                    trips.observeMembers(tripId),
                    expenses.observeExpenses(tripId),
                    settlements.observeSettlements(tripId),
                    rates.observeRateTable(),
                ) { members, expenseList, settlementList, rateTable ->
                    val base = trip.baseCurrency
                    val net = BalanceCalculator.netBalances(base, members.map { it.id }, expenseList, settlementList)

                    val paid = mutableMapOf<String, Long>()
                    val share = mutableMapOf<String, Long>()
                    for (expense in expenseList) {
                        paid.merge(expense.paidByMemberId, expense.baseAmount.minorUnits, Long::plus)
                        for (split in BalanceCalculator.baseShares(expense, base)) {
                            share.merge(split.memberId, split.amount.minorUnits, Long::plus)
                        }
                    }

                    TripBalances(
                        trip = trip,
                        members = members.map { member ->
                            MemberBalance(
                                member = member,
                                paid = Money(paid[member.id] ?: 0, base),
                                share = Money(share[member.id] ?: 0, base),
                                net = net.getValue(member.id),
                            )
                        },
                        suggestedTransfers = SettlementPlanner.plan(net),
                        settlements = settlementList,
                        rates = rateTable,
                    )
                }
            }
        }.flowOn(Dispatchers.Default)
}
