package com.example.tripsplit.di

import com.example.tripsplit.data.repository.BalanceRepository
import com.example.tripsplit.data.repository.DefaultBalanceRepository
import com.example.tripsplit.data.repository.ExchangeRateRepository
import com.example.tripsplit.data.repository.RoomSettlementRepository
import com.example.tripsplit.data.repository.SettlementRepository
import com.example.tripsplit.data.repository.ExpenseRepository
import com.example.tripsplit.data.repository.RoomExchangeRateRepository
import com.example.tripsplit.data.repository.RoomExpenseRepository
import com.example.tripsplit.data.repository.RoomTripRepository
import com.example.tripsplit.data.repository.DefaultSyncRepository
import com.example.tripsplit.data.repository.SyncRepository
import com.example.tripsplit.data.repository.TripRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.time.Clock

/**
 * Binds repository interfaces to their implementations. When sync arrives, only these
 * bindings (or the implementations) change; ViewModels keep depending on the interfaces.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds abstract fun bindTripRepository(impl: RoomTripRepository): TripRepository
    @Binds abstract fun bindExpenseRepository(impl: RoomExpenseRepository): ExpenseRepository
    @Binds abstract fun bindExchangeRateRepository(impl: RoomExchangeRateRepository): ExchangeRateRepository
    @Binds abstract fun bindSettlementRepository(impl: RoomSettlementRepository): SettlementRepository
    @Binds abstract fun bindBalanceRepository(impl: DefaultBalanceRepository): BalanceRepository
    @Binds abstract fun bindSyncRepository(impl: DefaultSyncRepository): SyncRepository
}

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    /** Injected instead of calling System.currentTimeMillis() so time is controllable in tests. */
    @Provides fun provideClock(): Clock = Clock.systemDefaultZone()
}
