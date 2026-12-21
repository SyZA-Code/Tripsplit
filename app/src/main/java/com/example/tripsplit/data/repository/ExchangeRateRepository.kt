package com.example.tripsplit.data.repository

import com.example.tripsplit.data.local.dao.ExchangeRateDao
import com.example.tripsplit.data.local.mapper.toEntities
import com.example.tripsplit.data.local.mapper.toRateTable
import com.example.tripsplit.domain.currency.RateTable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The device's cached exchange rates. Offline, everything reads the latest cached table.
 * Later, a refresh() that downloads from the network will live here too; callers won't change.
 */
interface ExchangeRateRepository {
    /** Latest cached table, or null if rates have never been downloaded. */
    fun observeRateTable(): Flow<RateTable?>
    suspend fun latestRateTable(): RateTable?
    suspend fun saveRateTable(table: RateTable)
}

@Singleton
class RoomExchangeRateRepository @Inject constructor(
    private val dao: ExchangeRateDao,
) : ExchangeRateRepository {

    override fun observeRateTable(): Flow<RateTable?> =
        dao.observeLatestTable().map { it.toRateTable() }

    override suspend fun latestRateTable(): RateTable? = dao.getLatestTable().toRateTable()

    override suspend fun saveRateTable(table: RateTable) = dao.replaceAll(table.toEntities())
}
