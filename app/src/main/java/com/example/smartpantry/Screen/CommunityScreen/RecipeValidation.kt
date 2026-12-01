package com.example.smartpantry.Screen.CommunityScreen

import com.example.smartpantry.community.RecipeDraft


fun RecipeDraft.ingredientProblem(): String? {
    if (ingredients.isEmpty()) return "Add at least one ingredient."
    if (unresolved.isNotEmpty()) return "Please match or create all unresolved ingredients before saving."
    ingredients.forEach { item ->
        val qty = item.quantity.trim().toDoubleOrNull()
        if (qty == null || !qty.isFinite() || qty <= 0.0 || qty > 1_000_000.0) {
            return "Enter a valid quantity for ${item.name.ifBlank { "each ingredient" }}."
        }
        if (item.unit.isBlank()) {
            return "Choose a unit for ${item.name.ifBlank { "each ingredient" }}."
        }
    }
    return null
}

fun RecipeDraft.stepProblem(): String? {
    val nonBlankSteps = steps.map { it.trim() }.filter { it.isNotEmpty() }
    if (nonBlankSteps.isEmpty()) return "Add at least one cooking step."
    if (nonBlankSteps.size > 30) return "Keep cooking steps within 30 steps."
    if (nonBlankSteps.any { it.length > 500 }) return "Each cooking step must be 500 characters or fewer."
    return null
}

fun RecipeDraft.problem(): String? {
    if (title.trim().isBlank()) return "Recipe name is required."
    ingredientProblem()?.let { return it }
    stepProblem()?.let { return it }
    return null
}