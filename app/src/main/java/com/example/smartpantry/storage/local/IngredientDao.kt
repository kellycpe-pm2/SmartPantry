package com.example.smartpantry.storage.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface IngredientDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<IngredientEntity>)

    @Delete
    suspend fun delete(entity: IngredientEntity)

    @Query("DELETE FROM ingredient WHERE (isPublish IS NULL OR isPublish = 0) AND userId != :activeUserId")
    suspend fun deleteOtherUsersPrivate(activeUserId: String)

    @Query("DELETE FROM ingredient")
    suspend fun clear()

    @Query("SELECT * FROM ingredient WHERE ingredientId = :id")
    suspend fun getById(id: Long?): IngredientEntity?

    @Query("SELECT * FROM ingredient WHERE ingredientName LIKE '%' || :query || '%' AND syncState != 'pending_delete'")
    suspend fun searchByName(query: String): List<IngredientEntity>

    @Query("SELECT * FROM ingredient WHERE category = :category AND syncState != 'pending_delete'")
    suspend fun getByCategory(category: String): List<IngredientEntity>

    @Query("SELECT * FROM ingredient WHERE syncState != 'pending_delete' ORDER BY ingredientId DESC")
    suspend fun getAll(): List<IngredientEntity>

    @Query("""
        SELECT * FROM ingredient
        WHERE (isPublish = 1 OR userId = :userId)
          AND syncState != 'pending_delete'
        ORDER BY ingredientId DESC
    """)
    suspend fun getAllForUser(userId: String): List<IngredientEntity>

    @Query("""
        SELECT * FROM ingredient
        WHERE (isPublish = 1 OR userId = :userId)
          AND syncState != 'pending_delete'
        ORDER BY ingredientId DESC
    """)
    fun observeForUser(userId: String): Flow<List<IngredientEntity>>

    @Query("""
        SELECT * FROM ingredient
        WHERE syncState != 'pending_delete'
        ORDER BY ingredientId DESC
    """)
    fun observeAll(): Flow<List<IngredientEntity>>

    @Query("SELECT MIN(ingredientId) FROM ingredient WHERE ingredientId < 0")
    suspend fun getMinLocalId(): Long?

    @Query("SELECT * FROM ingredient WHERE userId = :uid AND syncState = 'pending_create'")
    suspend fun getPendingCreates(uid: String): List<IngredientEntity>

    @Query("SELECT * FROM ingredient WHERE userId = :uid AND syncState = 'pending_delete'")
    suspend fun getPendingDeletes(uid: String): List<IngredientEntity>

    @Query("SELECT * FROM ingredient WHERE userId = :uid AND syncState = 'pending_update'")
    suspend fun getPendingUpdates(uid: String): List<IngredientEntity>

    @Query("UPDATE ingredient SET syncState = :state WHERE ingredientId = :id")
    suspend fun updateSyncState(id: Long, state: String)

    @Query("DELETE FROM ingredient WHERE ingredientId = :id")
    suspend fun deleteById(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: IngredientEntity): Long

    @Transaction
    suspend fun replaceLocalWithRemote(oldLocalId: Long, remote: IngredientEntity) {
        deleteById(oldLocalId)
        insert(remote)
    }

    @Query("""
        DELETE FROM ingredient
        WHERE userId = :uid
          AND syncState = 'synced'
          AND ingredientId > 0
          AND ingredientId NOT IN (:keepIds)
    """)
    suspend fun deleteSyncedNotIn(uid: String, keepIds: Set<Long>)

    @Query("""
        DELETE FROM ingredient
        WHERE userId = :uid
          AND syncState = 'synced'
          AND ingredientId > 0
    """)
    suspend fun deleteAllSyncedForUser(uid: String)

    @Transaction
    suspend fun replaceAll(entities: List<IngredientEntity>) {
        clear()
        insertAll(entities)
    }

    @Query("DELETE FROM ingredient_user WHERE ingredientId = :ingredientId")
    suspend fun deleteByIngredientId(ingredientId: Long)
}