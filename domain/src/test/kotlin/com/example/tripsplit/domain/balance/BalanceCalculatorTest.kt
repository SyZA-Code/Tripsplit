package com.example.tripsplit.domain.balance

import com.example.tripsplit.domain.model.CurrencyCode
import com.example.tripsplit.domain.model.ExchangeRate
import com.example.tripsplit.domain.model.Expense
import com.example.tripsplit.domain.model.Money
import com.example.tripsplit.domain.model.Settlement
import com.example.tripsplit.domain.model.SplitMethod
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test
import java.math.BigDecimal
import kotlin.random.Random

class BalanceCalculatorTest {

    private val cad = CurrencyCode("CAD") // trip base currency
    private val eur = CurrencyCode("EUR")
    private val jpy = CurrencyCode("JPY")
    private val members = listOf("alice", "bob", "carol")

    private fun expense(
        id: String,
        amount: Money,
        paidBy: String,
        split: SplitMethod = SplitMethod.Equal(members.toSet()),
        rate: BigDecimal = BigDecimal.ONE,
    ) = Expense(
        id = id,
        tripId = "trip",
        description = id,
        amount = amount,
        paidByMemberId = paidBy,
        split = split,
        lockedRate = if (amount.currency == cad) ExchangeRate.identity(cad)
        else ExchangeRate(amount.currency, cad, rate, 0),
        occurredAtEpochMillis = 0,
    )

    private fun minor(balances: Map<String, Money>) = balances.mapValues { it.value.minorUnits }

    @Test
    fun `payer is credited and everyone is debited their share`() {
        val balances = BalanceCalculator.netBalances(
            cad, members, listOf(expense("dinner", Money(9000, cad), "alice")), emptyList(),
        )
        assertThat(minor(balances)).containsExactly("alice", 6000L, "bob", -3000L, "carol", -3000L).inOrder()
    }

    @Test
    fun `foreign expense uses the locked rate, not today's rate`() {
        // 100 EUR logged when 1 EUR = 1.50 CAD. Today the rate could be anything; the
        // stored expense keeps 1.50, so the balance is fixed at 150 CAD.
        val hotel = expense("hotel", Money(10_000, eur), "bob", rate = BigDecimal("1.50"))
        val balances = BalanceCalculator.netBalances(cad, members, listOf(hotel), emptyList())
        assertThat(minor(balances)).containsExactly("alice", -5000L, "bob", 10_000L, "carol", -5000L)
    }

    @Test
    fun `converted shares always sum to the converted total`() {
        // 1000 JPY at an awkward rate: 9.13 CAD total, split three ways -> 305/304/304
        val ramen = expense("ramen", Money(1000, jpy), "carol", rate = BigDecimal("0.00913"))
        val shares = BalanceCalculator.baseShares(ramen, cad)
        assertThat(shares.sumOf { it.amount.minorUnits }).isEqualTo(913L)
        assertThat(shares.map { it.amount.minorUnits }).containsExactly(305L, 304L, 304L).inOrder()
    }

    @Test
    fun `exact split is honoured in the expense currency then converted`() {
        val tour = expense(
            "tour",
            Money(3000, eur),
            "alice",
            split = SplitMethod.Exact(mapOf("alice" to 1000L, "bob" to 2000L)),
            rate = BigDecimal("1.5"),
        )
        val balances = BalanceCalculator.netBalances(cad, members, listOf(tour), emptyList())
        assertThat(minor(balances)).containsExactly("alice", 3000L, "bob", -3000L, "carol", 0L)
    }

    @Test
    fun `recorded settlements reduce what is owed`() {
        val dinner = expense("dinner", Money(9000, cad), "alice")
        val bobPaysBack = Settlement("s1", "trip", "bob", "alice", Money(3000, cad), 0)
        val balances = BalanceCalculator.netBalances(cad, members, listOf(dinner), listOf(bobPaysBack))
        assertThat(minor(balances)).containsExactly("alice", 3000L, "bob", 0L, "carol", -3000L)
    }

    @Test
    fun `unknown member is rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            BalanceCalculator.netBalances(cad, members, listOf(expense("x", Money(100, cad), "mallory")), emptyList())
        }
    }

    @Test
    fun `balances sum to zero for random multi-currency trips`() {
        val random = Random(7)
        val currencies = listOf(cad to BigDecimal.ONE, eur to BigDecimal("1.4731"), jpy to BigDecimal("0.00917"))
        repeat(300) { round ->
            val expenses = List(random.nextInt(1, 25)) { i ->
                val (currency, rate) = currencies.random(random)
                val participants = members.filter { random.nextBoolean() }.ifEmpty { listOf(members.first()) }
                val method = when (random.nextInt(3)) {
                    0 -> SplitMethod.Equal(participants.toSet())
                    1 -> SplitMethod.Shares(participants.associateWith { random.nextInt(1, 5) })
                    else -> {
                        val bp = SplitMethodTestUtil.randomBasisPoints(participants, random)
                        SplitMethod.Percentage(bp)
                    }
                }
                expense("e$round-$i", Money(random.nextLong(1, 500_000), currency), members.random(random), method, rate)
            }
            val balances = BalanceCalculator.netBalances(cad, members, expenses, emptyList())
            assertThat(balances.values.sumOf { it.minorUnits }).isEqualTo(0L)
        }
    }
}

internal object SplitMethodTestUtil {
    /** Random percentages (basis points) over [ids] that add up to exactly 100%. */
    fun randomBasisPoints(ids: List<String>, random: Random): Map<String, Int> {
        var remaining = 10_000
        return ids.mapIndexed { index, id ->
            val value = if (index == ids.lastIndex) remaining else random.nextInt(0, remaining + 1)
            remaining -= value
            id to value
        }.toMap()
    }
}
