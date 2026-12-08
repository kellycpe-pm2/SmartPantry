package com.example.smartpantry.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@SerialName("com.example.smartpantry.storage.remote.RemoteShoppingItem")
internal data class RemoteShoppingItem(
    val id: Long,
    @SerialName("ingredient_id") val ingredientId: Long? = null,
    @SerialName("legacy_custom_id") val legacyCustomIngredientId: Long? = null,
    @SerialName("planned_quantity") val plannedQuantity: Double,
    @SerialName("purchase_quantity") val purchaseQuantity: Double,
    val unit: String,
    @SerialName("is_purchased") val isPurchased: Boolean = false,
    @SerialName("unit_price") val unitPrice: Double? = null,
    @SerialName("photo_path") val photoPath: String? = null,
    @SerialName("review_handled") val reviewHandled: Boolean = false,
    @SerialName("ingredient_name") val displayName: String? = null
)

@Serializable
@SerialName("com.example.smartpantry.storage.remote.ShoppingPending")
internal data class ShoppingPending(
    val action: String,
    val item: RemoteShoppingItem,
    val name: String,
    val requestId: String,
    val ingredientCreatedAt: Long? = null
)
