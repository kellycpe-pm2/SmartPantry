package com.example.smartpantry.storage.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface RecipeDao {

    @Query("SELECT * FROM recipe WHERE userId = :userId AND syncState != 'pending_delete' ORDER BY createAt DESC")
    fun observeByUser(userId: String): Flow<List<RecipeEntity>>

    @Query("SELECT * FROM recipe WHERE syncState != 'pending_delete' ORDER BY createAt DESC")
    fun observeAll(): Flow<List<RecipeEntity>>

    @Query("SELECT * FROM recipe WHERE id = :id")
    suspend fun getById(id: Long): RecipeEntity?

    @Query("SELECT * FROM recipe WHERE userId = :userId AND syncState = 'pending_create'")
    suspend fun getPendingCreates(userId: String): List<RecipeEntity>

    @Query("SELECT * FROM recipe WHERE userId = :userId AND syncState = 'pending_update'")
    suspend fun getPendingUpdates(userId: String): List<RecipeEntity>

    @Query("UPDATE recipe SET syncState = 'synced' WHERE userId = :userId AND syncState = 'pending_delete'")
    suspend fun cancelPendingDeletes(userId: String)

    @Query("SELECT MIN(id) FROM recipe WHERE id < 0")
    suspend fun getMinLocalId(): Long?

    @Query("UPDATE recipe SET syncState = :state WHERE id = :id")
    suspend fun updateSyncState(id: Long, state: String)

    @Query("DELETE FROM recipe WHERE syncState = 'synced' AND userId = :userId AND id NOT IN (:remoteIds)")
    suspend fun deleteSyncedNotIn(userId: String, remoteIds: List<Long>)

    @Query("DELETE FROM recipe WHERE syncState = 'synced' AND userId = :userId")
    suspend fun deleteAllSyncedForUser(userId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: RecipeEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<RecipeEntity>)

    @Update
    suspend fun update(entity: RecipeEntity)

    @Query("DELETE FROM recipe WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM recipe WHERE userId IS NOT NULL AND userId != :activeUserId")
    suspend fun deleteOtherUsers(activeUserId: String)

    @Transaction
    suspend fun replaceId(oldId: Long, newEntity: RecipeEntity) {
        deleteById(oldId)
        insert(newEntity)
    }

    @Transaction
    suspend fun replaceLocalWithRemote(localId: Long, remote: RecipeEntity) {
        deleteById(localId)
        insert(remote)
    }

    @Transaction
    suspend fun deleteRecipeAndIngredients(recipeId: Long, ingredientDao: Recipe_IngredientDao) {
        ingredientDao.deleteByRecipe(recipeId)
        deleteById(recipeId)
    }
}