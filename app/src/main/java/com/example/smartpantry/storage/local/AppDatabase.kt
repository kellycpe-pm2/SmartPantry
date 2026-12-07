package com.example.smartpantry.storage.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        IngredientEntity::class,
        IngredientUserEntity::class,
        RecipeEntity::class,
        RecipeIngredientEntity::class,
    ],
    version = 12,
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
                    "smartpantry.db"
                )
                    .addMigrations(

                        MIGRATION_CLEAR_INGREDIENTS
                    )
                    .build()
                    .also { INSTANCE = it }
            }
        val MIGRATION_CLEAR_INGREDIENTS = object : Migration(
            11,  12
        ) {
            override fun migrate(db: SupportSQLiteDatabase) {

                db.execSQL("DELETE FROM recipe_ingredients")
                db.execSQL("DELETE FROM recipe_entities")
                db.execSQL("DELETE FROM ingredient_users")
                db.execSQL("DELETE FROM ingredients")
            }
        }
    }
}