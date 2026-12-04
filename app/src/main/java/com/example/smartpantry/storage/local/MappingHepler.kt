package com.example.smartpantry.storage.local

import com.example.smartpantry.model.Ingredient

fun IngredientEntity.toModel() = Ingredient(
    ingredientId = ingredientId,
    ingredientName = ingredientName,
    weight = weight,
    unit = unit,
    image = image,
    localImagePath = localImagePath,
    description = description,
    category = category,
    minExpiredDuration = minExpiredDuration,
    maxExpiredDuration = maxExpiredDuration,
    createAt = createAt,
    updateAt = updateAt,
    isPublish = isPublish,
    userId = userId,
    legacyCustomIngredientId = legacyCustomIngredientId
)

fun Ingredient.toEntity() = IngredientEntity(
    ingredientId = ingredientId ?: 0L,
    ingredientName = ingredientName,
    weight = weight,
    unit = unit,
    image = image,
    localImagePath = localImagePath,
    description = description,
    category = category,
    minExpiredDuration = minExpiredDuration,
    maxExpiredDuration = maxExpiredDuration,
    createAt = createAt,
    updateAt = updateAt,
    isPublish = isPublish,
    userId = userId,
    legacyCustomIngredientId = legacyCustomIngredientId
)