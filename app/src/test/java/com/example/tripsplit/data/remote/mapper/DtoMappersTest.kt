package com.example.tripsplit.data.remote.mapper

import com.example.tripsplit.data.local.entity.SyncStatus
import com.example.tripsplit.sync.ExpenseDto
import com.example.tripsplit.sync.ShareDto
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DtoMappersTest {

    private val dto = ExpenseDto(
        id = "e1", tripId = "t1", description = "Dinner",
        amountMinor = 10_000, currency = "EUR", paidByMemberId = "a",
        splitType = "SHARES", shares = listOf(ShareDto("a", 2), ShareDto("b", 1)),
        lockedRate = "1.0869565217391304", lockedRateTo = "USD", lockedRateAsOf = 5,
        occurredAt = 10, createdAt = 11, updatedAt = 12, isDeleted = false,
    )

    @Test
    fun `expense survives a dto-entity round trip without losing rate precision`() {
        val entity = dto.toEntities()

        assertThat(entity.expense.syncStatus).isEqualTo(SyncStatus.SYNCED)
        assertThat(entity.toDto()).isEqualTo(dto)
    }

    @Test
    fun `dto maps to domain expense`() {
        val expense = dto.toDomain()

        assertThat(expense.amount.minorUnits).isEqualTo(10_000)
        assertThat(expense.lockedRate.rate.toPlainString()).isEqualTo("1.0869565217391304")
    }
}
