package com.example.tripsplit.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.tripsplit.data.local.entity.ExchangeRateEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ExchangeRateDao {

    @Query("SELECT * FROM exchange_rates WHERE quote_base = :quoteBase")
    fun observeRates(quoteBase: String): Flow<List<ExchangeRateEntity>>

    @Query("SELECT * FROM exchange_rates WHERE quote_base = :quoteBase")
    suspend fun getRates(quoteBase: String): List<ExchangeRateEntity>

    /** All rows of the most recently fetched table, whatever currency it is quoted in. */
    @Query(LATEST_TABLE_QUERY)
    fun observeLatestTable(): Flow<List<ExchangeRateEntity>>

    @Query(LATEST_TABLE_QUERY)
    suspend fun getLatestTable(): List<ExchangeRateEntity>

    /** When the cache was last refreshed (null = never downloaded). Drives "rates are 3 days old". */
    @Query("SELECT MAX(fetched_at) FROM exchange_rates WHERE quote_base = :quoteBase")
    fun observeLastFetchedAt(quoteBase: String): Flow<Long?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(rates: List<ExchangeRateEntity>)

    @Query("DELETE FROM exchange_rates WHERE quote_base = :quoteBase")
    suspend fun clear(quoteBase: String)

    @Query("DELETE FROM exchange_rates")
    suspend fun clearAll()

    /** Swaps in a freshly downloaded table in one transaction, so readers never see half of it. */
    @Transaction
    suspend fun replaceTable(quoteBase: String, rates: List<ExchangeRateEntity>) {
        require(rates.all { it.quoteBase == quoteBase }) { "All rates must be quoted against $quoteBase" }
        clear(quoteBase)
        upsertAll(rates)
    }

    /** Replaces the whole cache (any quote base) with [rates] atomically. */
    @Transaction
    suspend fun replaceAll(rates: List<ExchangeRateEntity>) {
        clearAll()
        upsertAll(rates)
    }
}

private const val LATEST_TABLE_QUERY = """
    SELECT * FROM exchange_rates WHERE quote_base =
        (SELECT quote_base FROM exchange_rates ORDER BY fetched_at DESC LIMIT 1)
"""
