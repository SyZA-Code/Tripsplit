package com.example.tripsplit.di

import android.content.Context
import androidx.room.Room
import com.example.tripsplit.data.local.TripSplitDatabase
import com.example.tripsplit.data.local.dao.ExchangeRateDao
import com.example.tripsplit.data.local.dao.ExpenseDao
import com.example.tripsplit.data.local.dao.MemberDao
import com.example.tripsplit.data.local.dao.SettlementDao
import com.example.tripsplit.data.local.dao.SyncDao
import com.example.tripsplit.data.local.dao.TripDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): TripSplitDatabase =
        Room.databaseBuilder(context, TripSplitDatabase::class.java, TripSplitDatabase.NAME)
            // Deliberately no fallbackToDestructiveMigration(): wiping the DB would lose
            // unsynced offline expenses. Every schema change must ship a real Migration.
            .build()

    @Provides fun provideTripDao(db: TripSplitDatabase): TripDao = db.tripDao()
    @Provides fun provideMemberDao(db: TripSplitDatabase): MemberDao = db.memberDao()
    @Provides fun provideExpenseDao(db: TripSplitDatabase): ExpenseDao = db.expenseDao()
    @Provides fun provideSettlementDao(db: TripSplitDatabase): SettlementDao = db.settlementDao()
    @Provides fun provideExchangeRateDao(db: TripSplitDatabase): ExchangeRateDao = db.exchangeRateDao()
    @Provides fun provideSyncDao(db: TripSplitDatabase): SyncDao = db.syncDao()
}
