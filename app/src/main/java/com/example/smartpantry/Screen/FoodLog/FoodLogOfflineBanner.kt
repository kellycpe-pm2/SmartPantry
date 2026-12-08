
package com.example.smartpantry.Screen.FoodLog

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun FoodLogOfflineBanner(vm: FoodLogViewModel) {

    if (!vm.foodLogIsOffline) return

    val lastSynced = vm.foodLogLastSynced?.let {
        SimpleDateFormat(
            "dd MMM yyyy, h:mm a",
            Locale.getDefault()
        ).format(Date(it))
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "Unable to synchronise",
                style = MaterialTheme.typography.titleSmall
            )

            Text(
                text = "Showing locally saved records. Refresh to try again.",
                style = MaterialTheme.typography.bodySmall
            )

            Text(
                text = if (lastSynced != null)
                    "Last synced: $lastSynced"
                else
                    "Last sync time unavailable",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
