package com.example.smartpantry.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.smartpantry.core.FeedbackFailure

@Composable
internal fun FeedbackBanner(
    title: String,
    detail: String? = null,
    failure: FeedbackFailure? = null,
    success: Boolean = false,
    actionFailed: Boolean = false,
    actionLabel: String? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    onAction: () -> Unit = {}
) {
    val colors = MaterialTheme.colorScheme
    val icon = when (failure) {
        FeedbackFailure.OFFLINE -> Icons.Default.CloudOff
        FeedbackFailure.CONNECTION -> Icons.Default.Sync
        FeedbackFailure.UNAVAILABLE, FeedbackFailure.PERMISSION -> Icons.Default.Warning
        else -> when {
            actionFailed -> Icons.Default.Warning
            success -> Icons.Default.CheckCircle
            else -> Icons.Default.Info
        }
    }
    val accent = when (failure) {
        FeedbackFailure.CONNECTION -> if (colors.surface.luminance() < .5f) Color(0xFFF2D693) else Color(0xFF795613)
        FeedbackFailure.UNAVAILABLE, FeedbackFailure.PERMISSION -> colors.error
        else -> if (actionFailed) colors.error else colors.primary
    }
    Surface(
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = .12f).compositeOver(colors.surface),
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, accent.copy(alpha = .38f))
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            val stackAction = maxWidth < 300.dp || LocalDensity.current.fontScale > 1.25f
            Column(horizontalAlignment = Alignment.End) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (loading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = accent,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            icon,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = accent
                        )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(title, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, fontWeight = FontWeight.Medium))
                        detail?.let {
                            Text(it, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, fontWeight = FontWeight.Normal),
                                color = colors.onSurfaceVariant)
                        }
                    }
                    if (actionLabel != null && !stackAction) {
                        TextButton(
                            onClick = onAction,
                            enabled = enabled && !loading
                        ) { Text(actionLabel) }
                    }
                }
                if (actionLabel != null && stackAction) {
                    TextButton(onClick = onAction, enabled = enabled) { Text(actionLabel) }
                }
            }
        }
    }
}
