package com.example.tripsplit.domain.balance

import com.example.tripsplit.domain.model.CurrencyCode
import com.example.tripsplit.domain.model.Expense
import com.example.tripsplit.domain.model.Money
import com.example.tripsplit.domain.model.Settlement
import com.example.tripsplit.domain.model.Split
import com.example.tripsplit.domain.split.SplitCalculator

/**
 * Computes each traveler's net position in the trip base currency.
 *
 * Positive balance = the group owes this member money; negative = this member owes.
 * The balances of a trip always sum to exactly zero.
 */
object BalanceCalculator {

    /**
     * Each member's share of [expense] in [baseCurrency]. The total is converted once with the
     * locked rate, then allocated using the split's exact weights (Exact amounts act as weights
     * in the currency the user typed them in). Rounding happens exactly once, and the shares
     * sum to the converted total the payer is credited with — no cent appears or disappears.
     */
    fun baseShares(expense: Expense, baseCurrency: CurrencyCode): List<Split> {
        require(expense.lockedRate.to == baseCurrency) {
            "Expense ${expense.id} has a rate into ${expense.lockedRate.to}, expected $baseCurrency"
        }
        val weights = SplitCalculator.weights(expense.amount, expense.split)
        val baseParts = SplitCalculator.allocate(expense.baseAmount.minorUnits, weights.values.toList())
        return weights.keys.zip(baseParts)
            .filter { (_, part) -> part != 0L }
            .map { (id, part) -> Split(id, Money(part, baseCurrency)) }
    }

    /**
     * Net balance per member (every member in [memberIds] is present, sorted by ID).
     *
     * @throws IllegalArgumentException if an expense or settlement references an unknown member.
     */
    fun netBalances(
        baseCurrency: CurrencyCode,
        memberIds: Collection<String>,
        expenses: List<Expense>,
        settlements: List<Settlement>,
    ): Map<String, Money> {
        val net = memberIds.sorted().associateWithTo(LinkedHashMap()) { 0L }

        fun add(memberId: String, delta: Long) {
            val current = requireNotNull(net[memberId]) { "Unknown member '$memberId'" }
            net[memberId] = Math.addExact(current, delta)
        }

        for (expense in expenses) {
            add(expense.paidByMemberId, expense.baseAmount.minorUnits)
            for (share in baseShares(expense, baseCurrency)) {
                add(share.memberId, -share.amount.minorUnits)
            }
        }

        for (settlement in settlements) {
            require(settlement.amount.currency == baseCurrency) {
                "Settlement ${settlement.id} is in ${settlement.amount.currency}, expected $baseCurrency"
            }
            // Paying someone back raises the payer's balance and lowers the receiver's.
            add(settlement.fromMemberId, settlement.amount.minorUnits)
            add(settlement.toMemberId, -settlement.amount.minorUnits)
        }

        check(net.values.sum() == 0L) { "Balances must sum to zero, got ${net.values.sum()}" }
        return net.mapValuesTo(LinkedHashMap()) { Money(it.value, baseCurrency) }
    }
}
