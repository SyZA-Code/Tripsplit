package com.example.tripsplit.data.repository

import com.example.tripsplit.data.local.dao.SettlementDao
import com.example.tripsplit.data.local.mapper.toDomain
import com.example.tripsplit.data.local.mapper.toEntity
import com.example.tripsplit.domain.model.Money
import com.example.tripsplit.domain.model.Settlement
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Payments travelers actually made to each other when settling up. */
interface SettlementRepository {
    fun observeSettlements(tripId: String): Flow<List<Settlement>>

    /** Records that [fromMemberId] paid [toMemberId] [amount] (trip base currency). */
    suspend fun recordSettlement(tripId: String, fromMemberId: String, toMemberId: String, amount: Money): Settlement

    suspend fun deleteSettlement(settlementId: String)
}

@Singleton
class RoomSettlementRepository @Inject constructor(
    private val dao: SettlementDao,
    private val clock: Clock,
) : SettlementRepository {

    override fun observeSettlements(tripId: String): Flow<List<Settlement>> =
        dao.observeSettlements(tripId).map { rows -> rows.map { it.toDomain() } }

    override suspend fun recordSettlement(
        tripId: String,
        fromMemberId: String,
        toMemberId: String,
        amount: Money,
    ): Settlement {
        val now = clock.millis()
        val settlement = Settlement(
            id = UUID.randomUUID().toString(),
            tripId = tripId,
            fromMemberId = fromMemberId,
            toMemberId = toMemberId,
            amount = amount,
            settledAtEpochMillis = now,
        )
        dao.upsert(settlement.toEntity(now))
        return settlement
    }

    override suspend fun deleteSettlement(settlementId: String) {
        dao.softDelete(settlementId, clock.millis())
    }
}
