package com.example.tripsplit.data.local.mapper

import com.example.tripsplit.data.local.Converters
import com.example.tripsplit.data.local.entity.ExpenseWithShares
import com.example.tripsplit.domain.model.CurrencyCode
import com.example.tripsplit.domain.model.ExchangeRate
import com.example.tripsplit.domain.model.Expense
import com.example.tripsplit.domain.model.Money
import com.example.tripsplit.domain.model.SplitMethod
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.math.BigDecimal

class EntityMappersTest {

    private val jpy = CurrencyCode("JPY")
    private val cad = CurrencyCode("CAD")

    private fun expense(split: SplitMethod) = Expense(
        id = "e1",
        tripId = "t1",
        description = "Ramen",
        amount = Money(4500, jpy),
        paidByMemberId = "a",
        split = split,
        lockedRate = ExchangeRate(jpy, cad, BigDecimal("0.009134172"), 123L),
        occurredAtEpochMillis = 456L,
    )

    @Test
    fun `every split type round-trips through entities`() {
        listOf(
            SplitMethod.Equal(setOf("a", "b")),
            SplitMethod.Exact(mapOf("a" to 4000L, "b" to 500L)),
            SplitMethod.Percentage(mapOf("a" to 2500, "b" to 7500)),
            SplitMethod.Shares(mapOf("a" to 2, "b" to 1)),
        ).forEach { split ->
            val original = expense(split)
            val (entity, shares) = original.toEntities(createdAt = 1L, now = 2L)
            assertThat(ExpenseWithShares(entity, shares).toDomain()).isEqualTo(original)
        }
    }

    @Test
    fun `big decimal converter keeps full rate precision`() {
        val converters = Converters()
        val rate = BigDecimal("0.000061234567891234")
        assertThat(converters.stringToBigDecimal(converters.bigDecimalToString(rate))).isEqualTo(rate)
        assertThat(converters.stringToStringSet(converters.stringSetToString(setOf("JPY", "EUR"))))
            .containsExactly("EUR", "JPY")
        assertThat(converters.stringToStringSet("")).isEmpty()
    }
}
