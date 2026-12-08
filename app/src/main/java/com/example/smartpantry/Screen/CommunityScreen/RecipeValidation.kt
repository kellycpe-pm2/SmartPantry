package com.example.smartpantry.Screen.CommunityScreen

import com.example.smartpantry.model.RecipeDraft
import com.example.smartpantry.core.quantityInputProblem


fun RecipeDraft.ingredientProblem(): String? {
    if (ingredients.isEmpty()) return "Add at least one ingredient."
    if (unresolved.isNotEmpty()) return "Please match or create all unresolved ingredients before saving."
    ingredients.forEach { item ->
        quantityInputProblem(item.quantity, item.unit, 1_000_000.0)?.let {
            return "${item.name}: $it"
        }
    }
    return null
}

internal fun List<String>.firstBlankStep(): Int = indexOfFirst { it.isBlank() }

fun RecipeDraft.stepProblem(): String? {
    if (steps.isEmpty()) return "Add at least one cooking step."
    val blank = steps.firstBlankStep()
    if (blank >= 0) return "Enter Step ${blank + 1}."
    if (steps.size > 30) return "Keep cooking steps within 30 steps."
    if (steps.any { it.trim().length > 500 }) return "Each cooking step must be 500 characters or fewer."
    return null
}

fun RecipeDraft.problem(): String? {
    if (title.trim().isBlank()) return "Recipe name is required."
    ingredientProblem()?.let { return it }
    stepProblem()?.let { return it }
    return null
}