
package com.example.smartpantry.Screen.FoodLog

import androidx.compose.runtime.Composable
import com.example.smartpantry.core.FeedbackFailure
import com.example.smartpantry.ui.theme.FeedbackBanner

@Composable
fun FoodLogOfflineBanner(
    vm: FoodLogViewModel,
    isAnalysis: Boolean = false
) {
    if (!vm.foodLogIsOffline) return

    FeedbackBanner(
        title = "Can’t reach SmartPantry",
        detail = if (isAnalysis)
            "Showing saved statistics."
        else
            "Showing saved records.",
        failure = FeedbackFailure.OFFLINE,
        actionLabel = "Retry",
        enabled = !vm.refreshing,
        onAction = {
            if (isAnalysis) {
                vm.loadAnalysis(vm.days)
            } else {
                vm.refresh()
            }
        }
    )
}
