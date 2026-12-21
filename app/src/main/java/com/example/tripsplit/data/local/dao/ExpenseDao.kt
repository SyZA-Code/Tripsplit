package com.example.tripsplit.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.example.tripsplit.data.local.entity.ExpenseEntity
import com.example.tripsplit.data.local.entity.ExpenseShareEntity
import com.example.tripsplit.data.local.entity.ExpenseWithShares
import com.example.tripsplit.data.local.entity.SettlementEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ExpenseDao {

    /** Re-emits whenever an expense *or* any of its share rows change. */
    @Transaction
    @Query("SELECT * FROM expenses WHERE trip_id = :tripId AND is_deleted = 0 ORDER BY occurred_at DESC")
    fun observeExpenses(tripId: String): Flow<List<ExpenseWithShares>>

    @Transaction
    @Query("SELECT * FROM expenses WHERE id = :expenseId AND is_deleted = 0")
    fun observeExpense(expenseId: String): Flow<ExpenseWithShares?>

    @Upsert
    suspend fun upsertExpense(expense: ExpenseEntity)

    @Query("DELETE FROM expense_shares WHERE expense_id = :expenseId")
    suspend fun deleteShares(expenseId: String)

    @Insert
    suspend fun insertShares(shares: List<ExpenseShareEntity>)

    /** Saves an expense and replaces its split rows atomically. */
    @Transaction
    suspend fun saveExpense(expense: ExpenseEntity, shares: List<ExpenseShareEntity>) {
        require(shares.all { it.expenseId == expense.id }) { "Shares must belong to expense ${expense.id}" }
        upsertExpense(expense)
        deleteShares(expense.id)
        insertShares(shares)
    }

    @Query("UPDATE expenses SET is_deleted = 1, updated_at = :now, sync_status = 'PENDING' WHERE id = :expenseId")
    suspend fun softDelete(expenseId: String, now: Long)

    @Transaction
    @Query("SELECT * FROM expenses WHERE sync_status = 'PENDING'")
    suspend fun getPendingSync(): List<ExpenseWithShares>
}

@Dao
interface SettlementDao {

    @Query("SELECT * FROM settlements WHERE trip_id = :tripId AND is_deleted = 0 ORDER BY settled_at DESC")
    fun observeSettlements(tripId: String): Flow<List<SettlementEntity>>

    @Upsert
    suspend fun upsert(settlement: SettlementEntity)

    @Query("UPDATE settlements SET is_deleted = 1, updated_at = :now, sync_status = 'PENDING' WHERE id = :settlementId")
    suspend fun softDelete(settlementId: String, now: Long)

    @Query("SELECT * FROM settlements WHERE sync_status = 'PENDING'")
    suspend fun getPendingSync(): List<SettlementEntity>
}
