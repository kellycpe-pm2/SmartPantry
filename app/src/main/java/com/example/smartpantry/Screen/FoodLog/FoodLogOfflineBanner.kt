package com.example.smartpantry.Screen.FoodLog

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.example.smartpantry.core.FeedbackFailure
import com.example.smartpantry.ui.theme.FeedbackBanner
import com.example.smartpantry.ui.theme.rememberDeviceConnectivity

@Composable
fun FoodLogOfflineBanner(
    vm: FoodLogViewModel,
    isAnalysis: Boolean = false
) {
    val offline = rememberDeviceConnectivity().offline
    val cs = MaterialTheme.colorScheme

    val foodLogLoading =
        vm.foodLogIsSyncing || vm.refreshing

    val savedDetail = if (isAnalysis)
        "Showing saved statistics."
    else
        "Showing saved records."

    val foodLogHasData = if (isAnalysis) {
        vm.analysis.isNotEmpty()
    } else {
        vm.records.isNotEmpty()
    }

    if (foodLogLoading && !foodLogHasData) {
        LinearProgressIndicator(
            modifier = Modifier.fillMaxWidth(),
            color = cs.primary,
            trackColor = cs.surfaceVariant
        )
    }
    when {
        offline -> {
            FeedbackBanner(
                title = "You’re offline",
                detail = savedDetail,
                failure = FeedbackFailure.OFFLINE
            )
        }

        foodLogLoading -> {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = cs.primary,
                trackColor = cs.surfaceVariant
            )
        }

        vm.foodLogIsOffline -> {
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
