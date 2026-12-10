
package com.example.smartpantry.storage.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface PendingConsumptionDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(
        pendingConsumption: PendingConsumptionEntity
    )

    @Query("""
        SELECT * FROM pending_consumption
        WHERE user_id = :userId
        ORDER BY food_log_created_at ASC
    """)
    suspend fun getAll(
        userId: String
    ): List<PendingConsumptionEntity>

    @Query("""
        SELECT * FROM pending_consumption
        WHERE user_id = :userId
        AND record_date >= :from
        AND record_date < :toExclusive
        ORDER BY food_log_created_at DESC
    """)
    suspend fun between(
        userId: String,
        from: String,
        toExclusive: String
    ): List<PendingConsumptionEntity>

    @Query("""
        DELETE FROM pending_consumption
        WHERE food_log_event_id = :eventId
        AND user_id = :userId
    """)
    suspend fun delete(
        eventId: String,
        userId: String
    )
}
