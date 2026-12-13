package com.example.smartpantry.Screen.FoodLog

import androidx.compose.runtime.Composable
import com.example.smartpantry.core.FeedbackFailure
import com.example.smartpantry.ui.theme.FeedbackBanner
import com.example.smartpantry.ui.theme.rememberDeviceConnectivity

@Composable
fun FoodLogOfflineBanner(
    vm: FoodLogViewModel,
    isAnalysis: Boolean = false
) {
    val offline = rememberDeviceConnectivity().offline

    val foodLogLoading =
        vm.foodLogIsSyncing || vm.refreshing

    val savedDetail = if (isAnalysis)
        "Showing saved statistics."
    else
        "Showing saved records."

    when {
        offline -> {
            FeedbackBanner(
                title = "You’re offline",
                detail = savedDetail,
                failure = FeedbackFailure.OFFLINE
            )
        }

        !foodLogLoading && vm.foodLogIsOffline -> {
            FeedbackBanner(
                title = "Can’t reach SmartPantry",
                detail = savedDetail,
                failure = FeedbackFailure.CONNECTION,
                actionLabel = "Retry",
                onAction = {
                    if (isAnalysis) {
                        vm.loadAnalysis(vm.days)
                    } else {
                        vm.refresh()
                    }
                }
            )
        }
    }
}