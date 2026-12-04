package com.example.smartpantry.storage.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.smartpantry.model.Recipe
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Entity(tableName = "recipe")
data class RecipeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val recipeName: String,
    val recipeCategory: String? = null,
    val image: Long? = null,
    val isVegan: Boolean? = false,
    val description: String? = null,
    val cookingStepsJson: String = "[]",
    val createAt: Long,
    val localRecipeImage: String? = null,
    val recipeImage: String? = null,
    val userId: String? = null,
    val communityRequestId: String? = null,
    val cuisine: String? = null,
    val dishType: String? = null,
    val dietaryPreference: String? = null,
    val cookingVideoUrl: String? = null,
    val stepTimersJson: String? = null,
    val mealTypesJson: String = "[]",
    val syncState: String = "synced",
    val pendingImagePath: String? = null
)

fun RecipeEntity.toModel() = Recipe(
    recipeId = id,
    recipeName = recipeName,
    recipeCategory = recipeCategory,
    image = image,
    isVegan = isVegan,
    description = description,
    cookingSteps = runCatching { Json.decodeFromString<List<String>>(cookingStepsJson) }
        .getOrDefault(emptyList()),
    createAt = createAt,
    localRecipeImage = localRecipeImage,
    recipeImage = recipeImage,
    userId = userId,
    communityRequestId = communityRequestId,
    cuisine = cuisine,
    dishType = dishType,
    dietaryPreference = dietaryPreference,
    cookingVideoUrl = cookingVideoUrl,
    stepTimers = stepTimersJson?.let { runCatching { Json.parseToJsonElement(it) }.getOrNull() },
    mealTypes = runCatching { Json.decodeFromString<List<String>>(mealTypesJson) }
        .getOrDefault(emptyList())
)

fun Recipe.toEntity() = RecipeEntity(
    id = recipeId ?: 0,
    recipeName = recipeName,
    recipeCategory = recipeCategory,
    image = image,
    isVegan = isVegan,
    description = description,
    cookingStepsJson = Json.encodeToString(cookingSteps),
    createAt = createAt ?: System.currentTimeMillis(),
    localRecipeImage = localRecipeImage,
    recipeImage = recipeImage,
    userId = userId,
    communityRequestId = communityRequestId,
    cuisine = cuisine,
    dishType = dishType,
    dietaryPreference = dietaryPreference,
    cookingVideoUrl = cookingVideoUrl,
    stepTimersJson = stepTimers?.toString(),
    mealTypesJson = Json.encodeToString(mealTypes)
)