
package com.example.smartpantry.storage.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.smartpantry.model.FoodLog

@Entity(tableName = "pending_consumption")
data class PendingConsumptionEntity(

    @PrimaryKey
    @ColumnInfo(name = "food_log_event_id")
    val foodLogEventId: String,

    @ColumnInfo(name = "user_id")
    val userId: String,

    @ColumnInfo(name = "food_name")
    val foodName: String,

    @ColumnInfo(name = "food_category")
    val foodCategory: String,

    @ColumnInfo(name = "food_quantity")
    val foodQuantity: Double,

    val unit: String,

    @ColumnInfo(name = "record_date")
    val recordDate: String,

    @ColumnInfo(name = "food_log_created_at")
    val foodLogCreatedAt: String
)

fun PendingConsumptionEntity.toModel() = FoodLog(
    id = null,
    type = "Consumed",
    foodName = foodName,
    category = foodCategory,
    quantity = foodQuantity,
    unit = unit,
    date = recordDate,
    notes = "Auto · used from pantry",
    wastedCost = 0.0,
    foodLogCostSource = "auto",
    ingredientUserId = null,
    isAuto = true,
    createdAt = foodLogCreatedAt,
    foodLogEventId = foodLogEventId
)

