package com.example.smartpantry.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class IngredientUser(
    @SerialName("IngredientUser_Id") val id: Long? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("quantity") val quantity: Double? = null,
    @SerialName("quantity_unit") val quantityUnit: String? = null,
    @SerialName("location_storage") val locationStorage: String? = null,
    @SerialName("expiredDate") val expiredDate: Long,
    @SerialName("user_id") val userId: String? = null,
    @SerialName("ingredientId") val ingredientId: Long? = null,
    @SerialName("source_shopping_item_id") val sourceShoppingItemId: Long? = null,
    @SerialName("purchase_date") val purchaseDate: String? = null,
    @SerialName("note") val note: String? = null,
    @SerialName("batch_name") val batchName: String? = null,
    @SerialName("photo_path") val photoPath: String? = null,
    @SerialName("ingredient_user_unit_price")
    val ingredientUserUnitPrice: Double? = null,
    @SerialName("ingredient_user_price_unit")
    val ingredientUserPriceUnit: String? = null
)