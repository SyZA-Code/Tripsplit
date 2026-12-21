package com.example.tripsplit.data.local

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.example.tripsplit.data.local.dao.ExchangeRateDao
import com.example.tripsplit.data.local.dao.ExpenseDao
import com.example.tripsplit.data.local.dao.MemberDao
import com.example.tripsplit.data.local.dao.SettlementDao
import com.example.tripsplit.data.local.dao.SyncDao
import com.example.tripsplit.data.local.dao.TripDao
import com.example.tripsplit.data.local.entity.ExchangeRateEntity
import com.example.tripsplit.data.local.entity.ExpenseEntity
import com.example.tripsplit.data.local.entity.ExpenseShareEntity
import com.example.tripsplit.data.local.entity.MemberEntity
import com.example.tripsplit.data.local.entity.SettlementEntity
import com.example.tripsplit.data.local.entity.SyncStateEntity
import com.example.tripsplit.data.local.entity.TripEntity

@Database(
    entities = [
        TripEntity::class,
        MemberEntity::class,
        ExpenseEntity::class,
        ExpenseShareEntity::class,
        SettlementEntity::class,
        ExchangeRateEntity::class,
        SyncStateEntity::class,
    ],
    version = 2,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2), // v2: sync_state table
    ],
)
@TypeConverters(Converters::class)
abstract class TripSplitDatabase : RoomDatabase() {
    abstract fun tripDao(): TripDao
    abstract fun memberDao(): MemberDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun settlementDao(): SettlementDao
    abstract fun exchangeRateDao(): ExchangeRateDao
    abstract fun syncDao(): SyncDao

    companion object {
        const val NAME = "tripsplit.db"
    }
}
