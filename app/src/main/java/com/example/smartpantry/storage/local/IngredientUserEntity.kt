package com.example.smartpantry.storage.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.smartpantry.model.IngredientUser

@Entity(tableName = "ingredient_user")
data class IngredientUserEntity(
    @PrimaryKey @ColumnInfo(name = "IngredientUser_Id") val id: Long,
    @ColumnInfo(name = "created_at") val createdAt: String? = null,
    val quantity: Double? = null,
    @ColumnInfo(name = "quantity_unit") val quantityUnit: String? = null,
    @ColumnInfo(name = "location_storage") val locationStorage: String? = null,
    @ColumnInfo(name = "expiredDate") val expiredDate: Long,
    @ColumnInfo(name = "user_id") val userId: String? = null,
    @ColumnInfo(name = "ingredientId") val ingredientId: Long? = null,
    @ColumnInfo(name = "source_shopping_item_id") val sourceShoppingItemId: Long? = null,
    @ColumnInfo(name = "purchase_date") val purchaseDate: String? = null,
    @ColumnInfo(name = "note") val note: String? = null,
    @ColumnInfo(name = "batch_name") val batchName: String? = null,
    @ColumnInfo(name = "photo_path") val photoPath: String? = null,
    @ColumnInfo(name = "ingredient_user_unit_price")
    val ingredientUserUnitPrice: Double? = null,

    @ColumnInfo(name = "ingredient_user_price_unit")
    val ingredientUserPriceUnit: String? = null,
    @ColumnInfo(name = "syncState", defaultValue = "synced") val syncState: String = "synced" // 新增
)

internal val IngredientUserEntity.isPendingShoppingTransfer: Boolean
    get() = id < 0 && sourceShoppingItemId != null

fun IngredientUserEntity.toModel() = IngredientUser(
    id = id,
    createdAt = createdAt,
    quantity = quantity,
    quantityUnit = quantityUnit,
    locationStorage = locationStorage,
    expiredDate = expiredDate,
    userId = userId,
    ingredientId = ingredientId,
    sourceShoppingItemId = sourceShoppingItemId,
    purchaseDate = purchaseDate,
    note = note,
    batchName = batchName,
    photoPath = photoPath,
    ingredientUserUnitPrice = ingredientUserUnitPrice,
    ingredientUserPriceUnit = ingredientUserPriceUnit
)

fun IngredientUser.toEntity() = IngredientUserEntity(
    id = id ?: 0,
    createdAt = createdAt,
    quantity = quantity,
    quantityUnit = quantityUnit,
    locationStorage = locationStorage,
    expiredDate = expiredDate,
    userId = userId,
    ingredientId = ingredientId,
    sourceShoppingItemId = sourceShoppingItemId,
    purchaseDate = purchaseDate,
    note = note,
    batchName = batchName,
    photoPath = photoPath,
    ingredientUserUnitPrice = ingredientUserUnitPrice,
    ingredientUserPriceUnit = ingredientUserPriceUnit
)