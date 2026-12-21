package com.example.tripsplit.domain.split

import com.example.tripsplit.domain.model.CurrencyCode
import com.example.tripsplit.domain.model.Money
import com.example.tripsplit.domain.model.SplitMethod
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test
import kotlin.random.Random

class SplitCalculatorTest {

    private val eur = CurrencyCode("EUR")
    private val jpy = CurrencyCode("JPY")

    private fun amounts(total: Money, method: SplitMethod) =
        SplitCalculator.split(total, method).associate { it.memberId to it.amount.minorUnits }

    @Test
    fun `equal split gives leftover cents to members in id order`() {
        val result = amounts(Money(1000, eur), SplitMethod.Equal(setOf("c", "a", "b")))
        assertThat(result).containsExactly("a", 334L, "b", 333L, "c", 333L).inOrder()
    }

    @Test
    fun `equal split in zero-decimal currency stays whole yen`() {
        val result = amounts(Money(1000, jpy), SplitMethod.Equal(setOf("a", "b", "c")))
        assertThat(result).containsExactly("a", 334L, "b", 333L, "c", 333L)
    }

    @Test
    fun `equal split is identical regardless of participant insertion order`() {
        val one = SplitCalculator.split(Money(1001, eur), SplitMethod.Equal(linkedSetOf("x", "y", "z")))
        val two = SplitCalculator.split(Money(1001, eur), SplitMethod.Equal(linkedSetOf("z", "x", "y")))
        assertThat(one).isEqualTo(two)
    }

    @Test
    fun `exact split must add up to the total`() {
        assertThat(amounts(Money(1000, eur), SplitMethod.Exact(mapOf("a" to 700L, "b" to 300L))))
            .containsExactly("a", 700L, "b", 300L)

        assertThrows(IllegalArgumentException::class.java) {
            SplitCalculator.split(Money(1000, eur), SplitMethod.Exact(mapOf("a" to 700L, "b" to 299L)))
        }
    }

    @Test
    fun `percentage split uses largest remainder`() {
        // 33.33% / 33.33% / 33.34% of 100.00 EUR
        val result = amounts(
            Money(10_000, eur),
            SplitMethod.Percentage(mapOf("a" to 3333, "b" to 3333, "c" to 3334)),
        )
        assertThat(result).containsExactly("a", 3333L, "b", 3333L, "c", 3334L)
    }

    @Test
    fun `percentage split rounds and still sums to total`() {
        // 10.01 EUR at 50/50 -> one member gets the odd cent
        val result = amounts(Money(1001, eur), SplitMethod.Percentage(mapOf("a" to 5000, "b" to 5000)))
        assertThat(result).containsExactly("a", 501L, "b", 500L)
    }

    @Test
    fun `percentages not adding to 100 are rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            SplitCalculator.split(Money(1000, eur), SplitMethod.Percentage(mapOf("a" to 5000, "b" to 4000)))
        }
    }

    @Test
    fun `shares split by weight`() {
        // Couple (2 shares) + two singles on a 10.00 EUR bill
        val result = amounts(Money(1000, eur), SplitMethod.Shares(mapOf("couple" to 2, "s1" to 1, "s2" to 1)))
        assertThat(result).containsExactly("couple", 500L, "s1", 250L, "s2", 250L)
    }

    @Test
    fun `zero-weight participants are omitted from the result`() {
        val result = amounts(Money(900, eur), SplitMethod.Shares(mapOf("a" to 1, "b" to 0, "c" to 2)))
        assertThat(result).containsExactly("a", 300L, "c", 600L)
    }

    @Test
    fun `allocate always sums to total for random inputs`() {
        val random = Random(42)
        repeat(2_000) {
            val total = random.nextLong(0, 10_000_000)
            val weights = List(random.nextInt(1, 12)) { random.nextLong(0, 10_000) }
                .let { if (it.all { w -> w == 0L }) it.mapIndexed { i, w -> if (i == 0) 1L else w } else it }
            val parts = SplitCalculator.allocate(total, weights)
            assertThat(parts.sum()).isEqualTo(total)
            parts.forEachIndexed { i, p ->
                if (weights[i] == 0L) assertThat(p).isEqualTo(0L)
                assertThat(p).isAtLeast(0L)
            }
        }
    }

    @Test
    fun `allocate handles very large amounts without overflow`() {
        val parts = SplitCalculator.allocate(Long.MAX_VALUE / 2, listOf(Long.MAX_VALUE / 4, Long.MAX_VALUE / 4))
        assertThat(parts.sum()).isEqualTo(Long.MAX_VALUE / 2)
    }
}
