package com.example.tripsplit.domain.balance

import com.example.tripsplit.domain.model.CurrencyCode
import com.example.tripsplit.domain.model.Money
import com.example.tripsplit.domain.model.Transfer
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test
import kotlin.random.Random

class SettlementPlannerTest {

    private val cad = CurrencyCode("CAD")

    private fun balances(vararg pairs: Pair<String, Long>) = pairs.associate { it.first to Money(it.second, cad) }

    /** Applies the transfers and asserts everyone ends at exactly zero. */
    private fun assertSettlesEveryone(input: Map<String, Money>, transfers: List<Transfer>) {
        val remaining = input.mapValues { it.value.minorUnits }.toMutableMap()
        for (t in transfers) {
            assertThat(t.amount.minorUnits).isGreaterThan(0L)
            assertThat(t.fromMemberId).isNotEqualTo(t.toMemberId)
            remaining[t.fromMemberId] = remaining.getValue(t.fromMemberId) + t.amount.minorUnits
            remaining[t.toMemberId] = remaining.getValue(t.toMemberId) - t.amount.minorUnits
        }
        assertThat(remaining.values.toSet()).containsExactly(0L)
    }

    @Test
    fun `no transfers when everyone is even`() {
        assertThat(SettlementPlanner.plan(balances("a" to 0, "b" to 0))).isEmpty()
        assertThat(SettlementPlanner.plan(emptyMap())).isEmpty()
    }

    @Test
    fun `simple case - two debtors pay the one creditor`() {
        val input = balances("alice" to 6000, "bob" to -3000, "carol" to -3000)
        val transfers = SettlementPlanner.plan(input)
        assertThat(transfers).containsExactly(
            Transfer("bob", "alice", Money(3000, cad)),
            Transfer("carol", "alice", Money(3000, cad)),
        )
    }

    @Test
    fun `finds fewer payments than naive greedy`() {
        // Zero-sum groups: {a:+5, c:-3, d:-2} and {b:+4, e:-4} -> optimal is 3 payments.
        // Largest-creditor-pays-largest-debtor greedy on the whole set would need 4.
        val input = balances("a" to 500, "b" to 400, "c" to -300, "d" to -200, "e" to -400)
        val transfers = SettlementPlanner.plan(input)
        assertThat(transfers).hasSize(3)
        assertThat(transfers).contains(Transfer("e", "b", Money(400, cad)))
        assertSettlesEveryone(input, transfers)
    }

    @Test
    fun `never needs more than n - 1 payments and always settles - random`() {
        val random = Random(1234)
        repeat(500) {
            val n = random.nextInt(2, 11)
            val values = MutableList(n - 1) { random.nextLong(-50_000, 50_000) }
            values += -values.sum()
            val input = values.mapIndexed { i, v -> "m$i" to Money(v, cad) }.toMap()

            val transfers = SettlementPlanner.plan(input)
            val nonZero = values.count { it != 0L }
            assertThat(transfers.size).isAtMost(maxOf(0, nonZero - 1))
            assertSettlesEveryone(input, transfers)
        }
    }

    @Test
    fun `large groups fall back to greedy and still settle`() {
        val random = Random(99)
        val values = MutableList(SettlementPlanner.EXACT_SEARCH_LIMIT + 9) { random.nextLong(-10_000, 10_000) }
        values += -values.sum()
        val input = values.mapIndexed { i, v -> "m$i" to Money(v, cad) }.toMap()
        val transfers = SettlementPlanner.plan(input)
        assertThat(transfers.size).isLessThan(input.size)
        assertSettlesEveryone(input, transfers)
    }

    @Test
    fun `output is deterministic regardless of map order`() {
        val one = SettlementPlanner.plan(balances("a" to 500, "b" to 400, "c" to -300, "d" to -200, "e" to -400))
        val two = SettlementPlanner.plan(balances("e" to -400, "d" to -200, "c" to -300, "b" to 400, "a" to 500))
        assertThat(one).isEqualTo(two)
    }

    @Test
    fun `balances that do not sum to zero are rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            SettlementPlanner.plan(balances("a" to 100, "b" to -99))
        }
    }
}
