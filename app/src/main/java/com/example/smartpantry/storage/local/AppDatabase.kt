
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
        FoodLogEntity::class,
    ],
    version = 14,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun ingredientDao(): IngredientDao
    abstract fun ingredientUserDao(): IngredientUserDao
    abstract fun recipeDao(): RecipeDao
    abstract fun recipeIngredientDao(): Recipe_IngredientDao
    abstract fun foodLogDao(): FoodLogDao

    companion object {

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "smartpantry.db"
                )
                    .addMigrations(
                        MIGRATION_11_13,
                        MIGRATION_12_13,
                        MIGRATION_13_14
                    )
                    .build()
                    .also { INSTANCE = it }
            }

        val MIGRATION_11_13 = object : Migration(11, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                migratePricingAndFoodLog(db)
            }
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                migratePricingAndFoodLog(db)
            }
        }


        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {

                db.execSQL(
                    """
            ALTER TABLE food_log
            ADD COLUMN food_log_cost_source TEXT
            NOT NULL DEFAULT 'auto'
            """.trimIndent()
                )
            }
        }

        private fun migratePricingAndFoodLog(
            db: SupportSQLiteDatabase
        ) {
            // Pantry pricing attributes
            db.execSQL(
                """
                ALTER TABLE ingredient_user
                ADD COLUMN ingredient_user_unit_price REAL
                """.trimIndent()
            )

            db.execSQL(
                """
                ALTER TABLE ingredient_user
                ADD COLUMN ingredient_user_price_unit TEXT
                """.trimIndent()
            )

            // Offline FoodLog table
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS food_log (
                    food_log_id INTEGER NOT NULL,
                    user_id TEXT NOT NULL,
                    record_type TEXT NOT NULL,
                    food_name TEXT NOT NULL,
                    food_category TEXT NOT NULL,
                    food_quantity REAL NOT NULL,
                    unit TEXT NOT NULL,
                    record_date TEXT NOT NULL,
                    food_log_notes TEXT,
                    wasted_cost REAL,
                    ingredient_user_id INTEGER,
                    is_auto INTEGER NOT NULL,
                    food_log_created_at TEXT,
                    PRIMARY KEY(food_log_id)
                )
                """.trimIndent()
            )
        }
    }
}
