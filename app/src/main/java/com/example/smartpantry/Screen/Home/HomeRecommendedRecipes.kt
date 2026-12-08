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
import com.example.smartpantry.core.FeedbackFailure
import com.example.smartpantry.ui.theme.FeedbackBanner
import kotlinx.serialization.json.JsonObject

internal fun LazyListScope.homeRecommendedRecipes(
    ranked: List<JsonObject>,
    hasRecommendations: Boolean,
    recError: FeedbackFailure?,
    loading: Boolean,
    onRetry: () -> Unit,
    onRecipes: () -> Unit,
    openRecipe: (JsonObject) -> Unit
) {
    item { HomeSectionTitle("Recommended recipes", onRecipes) }
    if (recError != null && recError != FeedbackFailure.OFFLINE) item {
        FeedbackBanner(
            title = recError.title(
                if (hasRecommendations) "Couldn’t refresh recipes" else "Couldn’t load recipes",
                "Recommendations are unavailable"
            ),
            detail = if (hasRecommendations) "Showing saved recipes." else null,
            failure = recError,
            actionLabel = if (recError.canRetry) "Retry" else null,
            enabled = !loading,
            onAction = onRetry
        )
    }
    if (hasRecommendations) item {
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ranked.take(10).forEach { row ->
                PantryImageCard(row, Modifier.width(176.dp)) { openRecipe(row) }
            }
        }
    } else if (recError == FeedbackFailure.OFFLINE) item {
        Text("Connect to the internet to load recommendations.", style = MaterialTheme.typography.bodySmall)
    } else if (recError == null && !loading) item {
        Text(
            "No recipes match your usable pantry stock yet.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
