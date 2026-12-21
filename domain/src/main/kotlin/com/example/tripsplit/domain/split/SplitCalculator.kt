package com.example.tripsplit.domain.split

import com.example.tripsplit.domain.model.Money
import com.example.tripsplit.domain.model.Split
import com.example.tripsplit.domain.model.SplitMethod
import java.math.BigInteger

/**
 * Divides an amount between members. Results are exact: the parts always sum to the
 * total, down to the last cent/yen. Leftover minor units from rounding are assigned with
 * the largest-remainder method, ties broken by member ID, so every device computes
 * byte-identical splits.
 */
object SplitCalculator {

    const val FULL_PERCENT_BASIS_POINTS = 10_000

    /** Returns one [Split] per member with a non-zero portion, sorted by member ID. */
    fun split(total: Money, method: SplitMethod): List<Split> {
        val weights = weights(total, method)
        val parts = allocate(total.minorUnits, weights.values.toList())
        return weights.keys.zip(parts)
            .filter { (_, part) -> part != 0L }
            .map { (id, part) -> Split(id, Money(part, total.currency)) }
    }

    /**
     * Validates [method] against [total] and returns the exact, unrounded weight of each
     * member, sorted by member ID: 1 each for Equal, minor units for Exact, basis points for
     * Percentage, share counts for Shares.
     *
     * Callers that need the split in another currency should allocate the *converted* total
     * with these weights rather than converting already-rounded local shares — rounding twice
     * skews results by a cent (e.g. 100 EUR three ways would become 50.01/50.00/49.99 CAD).
     */
    fun weights(total: Money, method: SplitMethod): Map<String, Long> {
        require(total.minorUnits >= 0) { "Cannot split a negative amount" }

        val weights: Map<String, Long> = when (method) {
            is SplitMethod.Equal -> method.participantIds.associateWith { 1L }

            is SplitMethod.Exact -> {
                require(method.amounts.isNotEmpty()) { "Exact split needs at least one participant" }
                require(method.amounts.values.all { it >= 0 }) { "Exact amounts must not be negative" }
                val sum = method.amounts.values.fold(0L, Math::addExact)
                require(sum == total.minorUnits) {
                    "Exact amounts sum to $sum but the expense total is ${total.minorUnits}"
                }
                method.amounts
            }

            is SplitMethod.Percentage -> {
                require(method.basisPoints.isNotEmpty()) { "Percentage split needs at least one participant" }
                require(method.basisPoints.values.all { it >= 0 }) { "Percentages must not be negative" }
                val sum = method.basisPoints.values.sum()
                require(sum == FULL_PERCENT_BASIS_POINTS) {
                    "Percentages must add up to 100% but add up to ${sum / 100.0}%"
                }
                method.basisPoints.mapValues { it.value.toLong() }
            }

            is SplitMethod.Shares -> {
                require(method.shares.values.all { it >= 0 }) { "Shares must not be negative" }
                require(method.shares.values.any { it > 0 }) { "At least one share must be positive" }
                method.shares.mapValues { it.value.toLong() }
            }
        }

        // Sorted by ID so rounding leftovers land on the same member on every device.
        return weights.toSortedMap()
    }

    /**
     * Splits [total] minor units proportionally to [weights] (largest-remainder / Hamilton
     * method). The result has the same size and order as [weights] and sums to [total].
     * Ties in the remainder go to the lower index, which callers make deterministic by
     * passing weights in member-ID order.
     */
    fun allocate(total: Long, weights: List<Long>): List<Long> {
        require(total >= 0) { "total must be >= 0" }
        require(weights.isNotEmpty()) { "weights must not be empty" }
        require(weights.all { it >= 0 }) { "weights must be >= 0" }
        val weightSum = weights.fold(BigInteger.ZERO) { acc, w -> acc + BigInteger.valueOf(w) }
        require(weightSum.signum() > 0) { "at least one weight must be positive" }

        // BigInteger avoids overflow of total * weight for large amounts.
        val bigTotal = BigInteger.valueOf(total)
        val floors = LongArray(weights.size)
        val remainders = arrayOfNulls<BigInteger>(weights.size)
        weights.forEachIndexed { i, w ->
            val (q, r) = (bigTotal * BigInteger.valueOf(w)).divideAndRemainder(weightSum)
            floors[i] = q.longValueExact()
            remainders[i] = r
        }

        var leftover = total - floors.sum()
        val byRemainder = weights.indices.sortedWith(
            compareByDescending<Int> { remainders[it]!! }.thenBy { it },
        )
        for (i in byRemainder) {
            if (leftover == 0L) break
            floors[i] += 1
            leftover -= 1
        }
        check(leftover == 0L) { "allocation did not distribute the full amount" }
        return floors.toList()
    }
}
