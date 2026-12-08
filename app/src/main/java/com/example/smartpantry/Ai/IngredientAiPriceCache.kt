
package com.example.smartpantry.Ai

object IngredientAiPriceCache {

    private data class PriceKey(
        val userId: String,
        val ingredientId: Long
    )

    private val suggestions =
        mutableMapOf<PriceKey, IngredientAiSuggestion>()

    @Synchronized
    fun save(
        userId: String,
        ingredientId: Long,
        suggestion: IngredientAiSuggestion
    ) {
        val cost = suggestion.estimatedPurchaseCost ?: return

        if (!cost.isFinite() || cost <= 0.0) return
        if (!suggestion.unitQuantity.isFinite() ||
            suggestion.unitQuantity <= 0.0) return

        suggestions[PriceKey(userId, ingredientId)] = suggestion
    }

    @Synchronized
    fun move(
        userId: String,
        oldId: Long,
        newId: Long
    ) {
        val suggestion =
            suggestions.remove(PriceKey(userId, oldId)) ?: return

        suggestions[PriceKey(userId, newId)] = suggestion
    }

    @Synchronized
    fun get(
        userId: String,
        ingredientId: Long
    ): IngredientAiSuggestion? {
        return suggestions[PriceKey(userId, ingredientId)]
    }

    @Synchronized
    fun remove(userId: String, ingredientId: Long) {
        suggestions.remove(PriceKey(userId, ingredientId))
    }
}
