package com.example.tripsplit.domain.balance

import com.example.tripsplit.domain.model.CurrencyCode
import com.example.tripsplit.domain.model.Money
import com.example.tripsplit.domain.model.Transfer
import java.util.PriorityQueue

/**
 * Turns net balances into "who pays whom", using as few payments as possible.
 *
 * Any group of k people whose balances sum to zero can always be settled with k - 1
 * payments. So the fewest payments overall is `n - (max number of disjoint zero-sum
 * groups)`. Finding that maximum is NP-hard in general, but for trip-sized groups
 * (≤ [EXACT_SEARCH_LIMIT] people with non-zero balances) a bitmask DP over all subsets
 * solves it exactly in well under a millisecond. Larger groups fall back to the classic
 * greedy "largest debtor pays largest creditor", which is never worse than n - 1 payments.
 */
object SettlementPlanner {

    /** 2^16 subsets ≈ 65k entries; trivially fast and small on any phone. */
    const val EXACT_SEARCH_LIMIT = 16

    fun plan(balances: Map<String, Money>): List<Transfer> {
        val nonZero = balances.entries
            .filter { !it.value.isZero }
            .sortedBy { it.key }
        if (nonZero.isEmpty()) return emptyList()

        val currency = nonZero.first().value.currency
        require(nonZero.all { it.value.currency == currency }) { "All balances must share one currency" }
        val ids = nonZero.map { it.key }
        val amounts = nonZero.map { it.value.minorUnits }
        require(amounts.sum() == 0L) { "Balances must sum to zero, got ${amounts.sum()}" }

        val groups: List<List<Int>> =
            if (ids.size <= EXACT_SEARCH_LIMIT) zeroSumGroups(amounts) else listOf(ids.indices.toList())

        return groups.flatMap { group -> settleGreedily(group.map { ids[it] to amounts[it] }, currency) }
    }

    /**
     * Partitions indices into the maximum number of disjoint zero-sum groups.
     *
     * dp[mask] = max zero-sum groups obtainable by adding the members of `mask` one at a
     * time, counting +1 each time the running set sums to zero. Walking the optimal order
     * back from the full set yields the group boundaries.
     */
    private fun zeroSumGroups(amounts: List<Long>): List<List<Int>> {
        val n = amounts.size
        val full = (1 shl n) - 1
        val sum = LongArray(1 shl n)
        val dp = IntArray(1 shl n)
        for (mask in 1..full) {
            val low = Integer.numberOfTrailingZeros(mask)
            sum[mask] = sum[mask and (mask - 1)] + amounts[low]
            var best = 0
            var bits = mask
            while (bits != 0) {
                val bit = bits and -bits
                if (dp[mask xor bit] > best) best = dp[mask xor bit]
                bits = bits xor bit
            }
            dp[mask] = best + if (sum[mask] == 0L) 1 else 0
        }

        // Recover the order in which members were added.
        val order = ArrayDeque<Int>()
        var mask = full
        while (mask != 0) {
            val target = dp[mask] - if (sum[mask] == 0L) 1 else 0
            val i = (0 until n).first { (mask shr it) and 1 == 1 && dp[mask xor (1 shl it)] == target }
            order.addFirst(i)
            mask = mask xor (1 shl i)
        }

        val groups = mutableListOf<List<Int>>()
        var current = mutableListOf<Int>()
        var prefix = 0
        for (i in order) {
            current += i
            prefix = prefix or (1 shl i)
            if (sum[prefix] == 0L) {
                groups += current
                current = mutableListOf()
            }
        }
        check(current.isEmpty()) { "Leftover members after partitioning" }
        return groups
    }

    /** Settles a zero-sum group in at most size - 1 payments. Deterministic tie-breaking by ID. */
    private fun settleGreedily(members: List<Pair<String, Long>>, currency: CurrencyCode): List<Transfer> {
        data class Entry(val id: String, var remaining: Long)

        val order = compareByDescending<Entry> { it.remaining }.thenBy { it.id }
        val creditors = PriorityQueue(order)
        val debtors = PriorityQueue(order)
        for ((id, amount) in members) {
            when {
                amount > 0 -> creditors += Entry(id, amount)
                amount < 0 -> debtors += Entry(id, -amount)
            }
        }

        val transfers = mutableListOf<Transfer>()
        while (creditors.isNotEmpty() && debtors.isNotEmpty()) {
            val creditor = creditors.poll()
            val debtor = debtors.poll()
            val paid = minOf(creditor.remaining, debtor.remaining)
            transfers += Transfer(debtor.id, creditor.id, Money(paid, currency))
            creditor.remaining -= paid
            debtor.remaining -= paid
            if (creditor.remaining > 0) creditors += creditor
            if (debtor.remaining > 0) debtors += debtor
        }
        check(creditors.isEmpty() && debtors.isEmpty()) { "Group did not sum to zero" }
        return transfers
    }
}
