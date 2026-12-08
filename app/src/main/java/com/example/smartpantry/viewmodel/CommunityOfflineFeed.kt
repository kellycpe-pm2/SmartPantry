package com.example.smartpantry.viewmodel

import com.example.smartpantry.model.flag
import com.example.smartpantry.model.str
import com.example.smartpantry.model.words
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal data class OfflineFeed(val rows: List<JsonObject>, val requiresNetwork: Boolean)

internal fun filterLoadedCommunityPosts(
    cached: List<JsonObject>,
    search: String,
    category: String,
    filters: JsonObject
): OfflineFeed {
    val criteria = filters.toMutableMap()
    when (category) {
        "Malaysian", "Malay", "Chinese", "Indian", "Asian", "Western" -> criteria["cuisine"] = JsonPrimitive(category)
        "Vegan", "Halal" -> criteria["dietary"] = JsonPrimitive(category)
    }
    val supported = setOf("cuisine", "dietary", "dishType", "mealTypes")
    val requiresNetwork = criteria.keys.any { it !in supported } ||
        cached.any { row -> criteria.keys.any { it !in row } }
    val rows = if (requiresNetwork) cached else cached.filter { row ->
        val matchesSearch = search.isBlank() || listOf("title", "recipeName", "description", "author")
            .any { row.str(it).contains(search.trim(), true) } ||
            row.words("ingredientNames").any { it.contains(search.trim(), true) }
        matchesSearch && criteria.all { (key, value) ->
            if (key == "mealTypes") {
                val selected = (value as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                row.words(key).any { it in selected }
            } else {
                val expected = (value as? JsonPrimitive)?.contentOrNull
                val actual = row.str(key).ifBlank { if (key == "cuisine") row.str("category") else "" }
                actual.equals(expected, true) ||
                    (key == "cuisine" && expected == "Malaysian" && actual in setOf("Malay", "Chinese", "Indian")) ||
                    (key == "dietary" && expected == "Vegan" && row.flag("vegan"))
            }
        }
    }
    return OfflineFeed(rows, requiresNetwork)
}
