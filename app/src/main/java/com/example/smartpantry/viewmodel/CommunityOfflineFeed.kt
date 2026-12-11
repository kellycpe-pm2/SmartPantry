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
    val hasActiveCriterion = criteria.any { (key, value) ->
        if (key !in supported) return@any true
        if (key == "mealTypes") {
            (value as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.isNotEmpty()
        } else {
            !(value as? JsonPrimitive)?.contentOrNull.isNullOrBlank()
        }
    }
    val requiresNetwork = criteria.keys.any { it !in supported } ||
            (hasActiveCriterion && cached.any { row ->
                criteria.any { (key, value) ->
                    if (key !in supported) return@any false
                    if (key == "mealTypes") {
                        val hasSelection = (value as? JsonArray).orEmpty()
                            .mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                            .isNotEmpty()
                        hasSelection && key !in row
                    } else {
                        val hasExpected = !(value as? JsonPrimitive)?.contentOrNull.isNullOrBlank()
                        val hasField = key in row || (key == "cuisine" && "category" in row)
                        hasExpected && !hasField
                    }
                }
            })
    val query = search.trim()
    val rows = if (requiresNetwork) cached else cached.filter { row ->
        val matchesSearch = query.isBlank() ||
                listOf("title", "recipeName", "description", "author").any { row.str(it).contains(query, true) } ||
                row.words("ingredientNames").any { it.contains(query, true) }
        matchesSearch && criteria.all { (key, value) ->
            if (key == "mealTypes") {
                val selected = (value as? JsonArray).orEmpty()
                    .mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                    .filter { it.isNotBlank() }
                selected.isEmpty() || row.words(key).any { actualMeal ->
                    selected.any { chosen -> actualMeal.equals(chosen, ignoreCase = true) }
                }
            } else {
                val expected = (value as? JsonPrimitive)?.contentOrNull.orEmpty()
                if (expected.isBlank()) return@all true
                val actual = row.str(key).ifBlank { if (key == "cuisine") row.str("category") else "" }
                actual.equals(expected, true) ||
                        (key == "cuisine" && expected == "Malaysian" && actual in setOf("Malay", "Chinese", "Indian")) ||
                        (key == "dietary" && expected == "Vegan" && row.flag("vegan"))
            }
        }
    }
    return OfflineFeed(rows, requiresNetwork)
}
