package com.example.smartpantry.storage.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface Recipe_IngredientDao {

    @Query("SELECT * FROM recipe_ingredient WHERE recipeId = :recipeId AND syncState != 'pending_delete'")
    fun getIngredientsForRecipe(recipeId: Long): Flow<List<RecipeIngredientEntity>>

    @Query("SELECT * FROM recipe_ingredient WHERE recipeId = :recipeId AND syncState != 'pending_delete'")
    suspend fun getIngredientsForRecipeOnce(recipeId: Long): List<RecipeIngredientEntity>

    @Query("SELECT * FROM recipe_ingredient WHERE syncState != 'pending_delete'")
    suspend fun getAll(): List<RecipeIngredientEntity>

    @Query("SELECT * FROM recipe_ingredient WHERE id = :id")
    suspend fun getById(id: Long): RecipeIngredientEntity?

    @Query("SELECT * FROM recipe_ingredient WHERE recipeId = :recipeId AND syncState = 'pending_create'")
    suspend fun getPendingCreates(recipeId: Long): List<RecipeIngredientEntity>

    @Query("SELECT * FROM recipe_ingredient WHERE recipeId = :recipeId AND syncState = 'pending_delete'")
    suspend fun getPendingDeletes(recipeId: Long): List<RecipeIngredientEntity>

    @Query("SELECT MIN(id) FROM recipe_ingredient WHERE id < 0")
    suspend fun getMinLocalId(): Long?

    @Query("UPDATE recipe_ingredient SET syncState = :state WHERE id = :id")
    suspend fun updateSyncState(id: Long, state: String)

    @Query("DELETE FROM recipe_ingredient WHERE recipeId = :recipeId AND syncState = 'synced' AND id NOT IN (:remoteIds)")
    suspend fun deleteSyncedNotIn(recipeId: Long, remoteIds: List<Long>)

    @Query("DELETE FROM recipe_ingredient WHERE recipeId = :recipeId AND syncState = 'synced'")
    suspend fun deleteAllSyncedForRecipe(recipeId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: RecipeIngredientEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<RecipeIngredientEntity>)

    @Update
    suspend fun update(entity: RecipeIngredientEntity)

    @Query("DELETE FROM recipe_ingredient WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM recipe_ingredient WHERE recipeId = :recipeId")
    suspend fun deleteByRecipe(recipeId: Long)

    @Transaction
    suspend fun rekeyIngredients(oldRecipeId: Long, newRecipeId: Long) {
        getIngredientsForRecipeOnce(oldRecipeId).forEach {
            update(it.copy(recipeId = newRecipeId))
        }
    }

    @Transaction
    suspend fun replaceId(oldId: Long, newEntity: RecipeIngredientEntity) {
        deleteById(oldId)
        insert(newEntity)
    }

    @Query("SELECT * FROM recipe_ingredient WHERE syncState = 'pending_delete'")
    suspend fun getPendingDeletes(): List<RecipeIngredientEntity>
}