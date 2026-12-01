package com.example.smartpantry.Screen.Home

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.smartpantry.Screen.CommunityScreen.PantryImageCard
import kotlinx.serialization.json.JsonObject

internal fun LazyListScope.homeRecommendedRecipes(
    ranked: List<JsonObject>,
    hasRecommendations: Boolean,
    recError: String?,
    onRecipes: () -> Unit,
    openRecipe: (JsonObject) -> Unit
) {
    item { HomeSectionTitle("Recommended recipes", onRecipes) }
    if (recError != null && hasRecommendations) item {
        Text(
            recError + " Showing saved recommendations; stock may have changed.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    if (!hasRecommendations) item {
        Text(
            recError ?: "No recipes match your usable pantry stock yet.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    } else item {
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ranked.take(10).forEach { row ->
                PantryImageCard(row, Modifier.width(176.dp)) { openRecipe(row) }
            }
        }
    }
}
