package com.example.smartpantry.core

import com.example.smartpantry.model.Ingredient

val ALL_UNITS = listOf("g", "kg", "mL", "L", "pcs", "bag", "carton", "bunch")

fun allowedUnits(defaultUnit: String?): List<String> = when (defaultUnit?.trim()?.lowercase()) {
    "g", "kg" -> listOf("g", "kg")
    "ml", "l" -> listOf("mL", "L")
    "pcs", "pc", "piece", "bag", "carton", "bunch" -> listOf("pcs", "bag", "carton", "bunch")
    else -> ALL_UNITS
}

fun unitProblem(foodName: String, unit: String, ingredients: List<Ingredient>): String? {
    val match = ingredients.firstOrNull {
        it.ingredientName.trim().equals(foodName.trim(), ignoreCase = true)
    } ?: return null
    val allowed = allowedUnits(match.unit)
    if (allowed.any { it.equals(unit.trim(), ignoreCase = true) }) return null
    return "${match.ingredientName} is measured in ${allowed.joinToString(" or ")}, not $unit."
}