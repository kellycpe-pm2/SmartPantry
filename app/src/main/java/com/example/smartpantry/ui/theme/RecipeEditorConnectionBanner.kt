package com.example.smartpantry.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.example.smartpantry.core.FeedbackFailure

internal fun recipeEditorEntryMessage(editing: Boolean): String =
    if (editing) "Connect to the internet to edit this recipe."
    else "Connect to the internet to create a recipe."

@Composable
internal fun RecipeEditorConnectionBanner(offline: Boolean, editing: Boolean, publishing: Boolean = false) {
    var connectionInterrupted by rememberSaveable { mutableStateOf(offline) }
    LaunchedEffect(offline) {
        if (offline) connectionInterrupted = true
    }
    if (offline) {
        FeedbackBanner(
            title = "You’re offline",
            detail = "Your changes are still here. Reconnect to save.",
            failure = FeedbackFailure.OFFLINE
        )
    } else if (connectionInterrupted) {
        FeedbackBanner(
            title = "Back online",
            detail = when {
                editing -> "Tap Save changes to save your edits."
                publishing -> "Tap Publish recipe when you’re ready."
                else -> "Tap Save recipe to save your recipe."
            },
            success = true
        )
    }
}
