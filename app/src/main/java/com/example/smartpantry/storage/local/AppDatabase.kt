package com.example.smartpantry.storage.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Database(
    entities = [
        IngredientEntity::class,
        IngredientUserEntity::class,
        RecipeEntity::class,
        RecipeIngredientEntity::class
    ],
    version = 10,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun ingredientDao(): IngredientDao
    abstract fun ingredientUserDao(): IngredientUserDao
    abstract fun recipeDao(): RecipeDao
    abstract fun recipeIngredientDao(): Recipe_IngredientDao

    companion object {
        @Volatile private var INSTANCE: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "pantry.db"
                )
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { INSTANCE = it }
            }

        /** Call on sign-out or whenever a different user signs in on this device. */
        suspend fun clearUserCache(context: Context) = withContext(Dispatchers.IO) {
            get(context).clearAllTables()
        }
    }
}