package com.example.smartpantry.Screen.Shopping

import java.time.LocalDate
import java.util.UUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@SerialName("com.example.smartpantry.Screen.ListItem")
internal data class ListItem(
    val id: Long,
    val name: String,
    val quantity: Double,
    val unit: String,
    val imageRes: Int? = null,
    val purchased: Boolean = false,
    val photoUri: String? = null,
    val ingredientId: Long? = null,
    val legacyCustomIngredientId: Long? = null,
    val plannedQuantity: Double = quantity,
    val unitPrice: Double? = null,
    val handled: Boolean = false,
    val requestId: String = UUID.randomUUID().toString()
)

internal data class PantryBatch(
    val name: String,
    val quantity: Double,
    val unit: String,
    val expiry: LocalDate,
    val batchId: Long = 0L,
    val location: String = "Pantry",
    val purchasedOn: LocalDate? = null,
    val note: String = "",
    val sourceItemId: Long? = null,
    val ingredientId: Long? = null,
    val legacyCustomIngredientId: Long? = null,
    val imageRes: Int? = null,
    val photoUri: String? = null
)
