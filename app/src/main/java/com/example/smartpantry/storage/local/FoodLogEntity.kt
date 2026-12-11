package com.example.smartpantry.storage.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.smartpantry.model.FoodLog

@Entity(tableName = "food_log")
data class FoodLogEntity(

    @PrimaryKey
    @ColumnInfo(name = "food_log_id")
    val foodLogId: Long,

    @ColumnInfo(name = "user_id")
    val userId: String,

    @ColumnInfo(name = "record_type")
    val recordType: String,

    @ColumnInfo(name = "food_name")
    val foodName: String,

    @ColumnInfo(name = "food_category")
    val foodCategory: String,

    @ColumnInfo(name = "food_quantity")
    val foodQuantity: Double,

    val unit: String,

    @ColumnInfo(name = "record_date")
    val recordDate: String,

    @ColumnInfo(name = "food_log_notes")
    val foodLogNotes: String? = null,

    @ColumnInfo(name = "wasted_cost")
    val wastedCost: Double? = null,

    @ColumnInfo(
        name = "food_log_cost_source",
        defaultValue = "'auto'"
    )
    val foodLogCostSource: String = "auto",

    @ColumnInfo(name = "ingredient_user_id")
    val ingredientUserId: Long? = null,

    @ColumnInfo(name = "is_auto")
    val isAuto: Boolean = false,

    @ColumnInfo(name = "food_log_created_at")
    val foodLogCreatedAt: String? = null,

    @ColumnInfo(name = "food_log_event_id")
    val foodLogEventId: String? = null
)


fun FoodLogEntity.toModel() = FoodLog(
    id = foodLogId,
    type = recordType,
    foodName = foodName,
    category = foodCategory,
    quantity = foodQuantity,
    unit = unit,
    date = recordDate,
    notes = foodLogNotes,
    wastedCost = wastedCost,
    foodLogCostSource = foodLogCostSource,
    ingredientUserId = ingredientUserId,
    isAuto = isAuto,
    createdAt = foodLogCreatedAt,
    foodLogEventId = foodLogEventId
)



fun FoodLog.toEntity(userId: String) = FoodLogEntity(
    foodLogId = requireNotNull(id),
    userId = userId,
    recordType = type,
    foodName = foodName,
    foodCategory = category,
    foodQuantity = quantity,
    unit = unit,
    recordDate = date,
    foodLogNotes = notes,
    wastedCost = wastedCost,
    foodLogCostSource = foodLogCostSource,
    ingredientUserId = ingredientUserId,
    isAuto = isAuto,
    foodLogCreatedAt = createdAt,
    foodLogEventId = foodLogEventId
)

