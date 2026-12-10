package com.example.smartpantry.storage.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface IngredientUserDao {

    @Query("SELECT * FROM ingredient_user WHERE user_id = :userId AND syncState != 'pending_delete' ORDER BY expiredDate ASC")
    fun observeByUser(userId: String): Flow<List<IngredientUserEntity>>

    @Query("SELECT * FROM ingredient_user WHERE syncState != 'pending_delete' AND NOT (IngredientUser_Id < 0 AND source_shopping_item_id IS NOT NULL) ORDER BY expiredDate ASC")
    fun observeAll(): Flow<List<IngredientUserEntity>>

    @Query("SELECT * FROM ingredient_user WHERE user_id = :userId AND syncState != 'pending_delete' ORDER BY expiredDate ASC")
    suspend fun getAllByUser(userId: String): List<IngredientUserEntity>

    @Query("SELECT * FROM ingredient_user WHERE syncState != 'pending_delete' AND NOT (IngredientUser_Id < 0 AND source_shopping_item_id IS NOT NULL) ORDER BY expiredDate ASC")
    suspend fun getAll(): List<IngredientUserEntity>

    @Query("SELECT * FROM ingredient_user WHERE IngredientUser_Id = :id")
    suspend fun getById(id: Long): IngredientUserEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: IngredientUserEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<IngredientUserEntity>)

    @Query("DELETE FROM ingredient_user WHERE IngredientUser_Id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM ingredient_user WHERE user_id IS NOT NULL AND user_id != :activeUserId AND NOT (IngredientUser_Id < 0 AND source_shopping_item_id IS NOT NULL)")
    suspend fun deleteOtherUsers(activeUserId: String)

    @Query("SELECT MIN(IngredientUser_Id) FROM ingredient_user WHERE IngredientUser_Id < 0")
    suspend fun getMinLocalId(): Long?

    @Query("SELECT * FROM ingredient_user WHERE user_id = :uid AND syncState = 'pending_create' AND source_shopping_item_id IS NULL")
    suspend fun getPendingCreates(uid: String): List<IngredientUserEntity>

    @Query("""
        SELECT * FROM ingredient_user
        WHERE user_id = :uid AND IngredientUser_Id < 0 AND source_shopping_item_id IS NOT NULL
    """)
    suspend fun getPendingShoppingTransfers(uid: String): List<IngredientUserEntity>

    @Transaction
    suspend fun insertLocalBatch(batch: IngredientUserEntity): Long {
        val id = (getMinLocalId() ?: 0L) - 1L
        insert(batch.copy(id = id, syncState = "pending_create"))
        return id
    }

    @Query("SELECT EXISTS(SELECT 1 FROM ingredient_user WHERE user_id = :uid AND source_shopping_item_id = :sourceId AND syncState != 'pending_delete')")
    suspend fun hasShoppingBatch(uid: String, sourceId: Long): Boolean

    @Query("UPDATE ingredient_user SET source_shopping_item_id = :sourceId WHERE IngredientUser_Id = :batchId AND user_id = :uid")
    suspend fun updateShoppingSource(batchId: Long, uid: String, sourceId: Long)

    @Transaction
    suspend fun queueShoppingTransfer(batch: IngredientUserEntity) {
        if (!hasShoppingBatch(requireNotNull(batch.userId), requireNotNull(batch.sourceShoppingItemId))) {
            insertLocalBatch(batch)
        }
    }

    @Query("SELECT * FROM ingredient_user WHERE user_id = :uid AND syncState = 'pending_update'")
    suspend fun getPendingUpdates(uid: String): List<IngredientUserEntity>

    @Query("SELECT * FROM ingredient_user WHERE user_id = :uid AND syncState = 'pending_delete'")
    suspend fun getPendingDeletes(uid: String): List<IngredientUserEntity>

    @Query("UPDATE ingredient_user SET syncState = :state WHERE IngredientUser_Id = :id")
    suspend fun updateSyncState(id: Long, state: String)

    @Transaction
    suspend fun replaceLocalWithRemote(oldLocalId: Long, remote: IngredientUserEntity) {
        deleteById(oldLocalId)
        insert(remote)
    }

    @Query("""
        DELETE FROM ingredient_user
        WHERE user_id = :uid
          AND syncState = 'synced'
          AND IngredientUser_Id > 0
          AND IngredientUser_Id NOT IN (:keepIds)
    """)
    suspend fun deleteSyncedNotIn(uid: String, keepIds: Set<Long>)

    @Query("""
        DELETE FROM ingredient_user
        WHERE user_id = :uid
          AND syncState = 'synced'
          AND IngredientUser_Id > 0
    """)
    suspend fun deleteAllSyncedForUser(uid: String)
}