package com.example.smartpantry.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class Recipe(
    @SerialName("recipeId") val recipeId: Long? = null,
    @SerialName("recipeName") val recipeName: String,
    @SerialName("recipeCategory") val recipeCategory: String? = null,
    @SerialName("image") val image: Long? = null,
    @SerialName("is_vegan") val isVegan: Boolean? = false,
    @SerialName("description") val description: String? = null,
    @SerialName("cooking_steps") val cookingSteps: List<String> = emptyList(),
    @SerialName("create_at") val createAt: Long? = null,
    @SerialName("local_recipe_image") val localRecipeImage: String? = null,
    @SerialName("recipe_image") val recipeImage: String? = null,
    @SerialName("userId") val userId: String? = null,
    @SerialName("community_request_id") val communityRequestId: String? = null,
    @SerialName("cuisine") val cuisine: String? = null,
    @SerialName("dish_type") val dishType: String? = null,
    @SerialName("dietary_preference") val dietaryPreference: String? = null,
    @SerialName("cooking_video_url") val cookingVideoUrl: String? = null,
    @SerialName("step_timers") val stepTimers: JsonElement? = null,
    @SerialName("meal_types") val mealTypes: List<String> = emptyList()
)