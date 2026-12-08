
package com.example.smartpantry.storage.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction

@Dao
interface FoodLogDao {

    @Query("""
        SELECT * FROM food_log
        WHERE user_id = :userId
        ORDER BY record_date DESC
    """)
    suspend fun getAll(userId: String): List<FoodLogEntity>

    @Query("""
        SELECT * FROM food_log
        WHERE user_id = :userId
        AND record_date >= :from
        AND record_date < :toExclusive
        ORDER BY record_date DESC
    """)
    suspend fun between(
        userId: String,
        from: String,
        toExclusive: String
    ): List<FoodLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(foodLogs: List<FoodLogEntity>)

    @Query("""
        DELETE FROM food_log
        WHERE user_id = :userId
    """)
    suspend fun deleteAll(userId: String)

    @Transaction
    suspend fun replaceAll(
        userId: String,
        foodLogs: List<FoodLogEntity>
    ) {
        require(foodLogs.all { it.userId == userId })
        deleteAll(userId)
        insertAll(foodLogs)
    }
}
