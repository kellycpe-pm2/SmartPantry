package com.example.smartpantry.Screen.Admin

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PersonOff
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Reviews
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import io.github.jan.supabase.postgrest.postgrest
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
fun AdminEmptyState(icon: ImageVector, heading: String, message: String, modifier: Modifier = Modifier) {
    Column(modifier.padding(32.dp), verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        Text(heading, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(message, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
@kotlinx.serialization.Serializable
private data class DashboardStats(val total: Long, val active: Long, val inactive: Long, val flagged: Long, val published: Long, val reviews: Long, val ages: List<Long>)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminDashboard(onUsers: (String) -> Unit, onReviews: () -> Unit) {
    var stats by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<DashboardStats?>(null) }
    var loading by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var error by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var request by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(request) {
        loading = true; error = false
        try {
            stats = kotlinx.coroutines.withTimeout(15000) { com.example.smartpantry.storage.remote.supabase.postgrest.rpc("admin_dashboard").decodeList<DashboardStats>().first() }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) { error = true } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) {
            android.util.Log.e(
                "AdminDashboard",
                "Failed to load dashboard statistics",
                e
            )
            error = true
        }
        finally { loading = false }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text("Dashboard", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        if (loading && stats == null) LinearProgressIndicator(Modifier.fillMaxWidth())
        PullToRefreshBox(isRefreshing = loading && stats != null, onRefresh = { request++ }, modifier = Modifier.weight(1f)) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 112.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (error) item { Text(if (stats == null) "Could not load statistics." else "Could not refresh statistics. Showing previously loaded data."); TextButton(onClick = { request++ }) { Text("Retry") } }
                stats?.let { s ->
                    item { Text("User Overview", style = MaterialTheme.typography.titleMedium) }
                    item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { StatCard("Total users", s.total, Modifier.weight(1f)) { onUsers("all") }; StatCard("Active accounts", s.active, Modifier.weight(1f)) { onUsers("active") } } }
                    item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { StatCard("Deactivated accounts", s.inactive, Modifier.weight(1f)) { onUsers("inactive") }; StatCard("Flagged reviews", s.flagged, Modifier.weight(1f), onReviews) } }
                    item { Text("Community Overview", style = MaterialTheme.typography.titleMedium) }
                    item {
                        OutlinedCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CommunityStatRow(
                                    icon = Icons.Default.MenuBook,
                                    label = "Published recipes",
                                    value = s.published
                                )

                                HorizontalDivider()

                                CommunityStatRow(
                                    icon = Icons.Default.Reviews,
                                    label = "Total reviews",
                                    value = s.reviews
                                )
                            }
                        }
                    }
                    item { Text("User Age Distribution", style = MaterialTheme.typography.titleMedium) }
                    item { OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Registered users with optional birth dates", style = MaterialTheme.typography.bodySmall)
                        val labels = listOf("Under 18", "18–24", "25–34", "35–44", "45–54", "55 and above", "Not provided")
                        val max = (s.ages.take(6).maxOrNull() ?: 0L).coerceAtLeast(1L)
                        labels.forEachIndexed { i, label ->
                            val n = s.ages.getOrElse(i) { 0L }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text(label); Text(n.toString()) }
                            if (i < 6) {
                                AgeGradientBar(
                                    progress = n.toFloat() / max
                                )
                            }
                        }
                    } } }
                }
            }
        }
    }
}

@Composable
private fun StatCard(
    label: String,
    value: Long,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val dark = isSystemInDarkTheme()

    val (start, end, foreground) = when (label) {
        "Total users" -> Triple(
            Color(0xFF194F51),
            Color(0xFF398A88),
            Color.White
        )

        "Active accounts" -> if (dark) Triple(
            Color(0xFF183D30),
            Color(0xFF295744),
            Color(0xFFB5E5CB)
        ) else Triple(
            Color(0xFFD2EDE2),
            Color(0xFFEFF8F3),
            Color(0xFF245E46)
        )

        "Deactivated accounts" -> if (dark) Triple(
            Color(0xFF49301D),
            Color(0xFF65452B),
            Color(0xFFFFD4A8)
        ) else Triple(
            Color(0xFFFCE8D3),
            Color(0xFFFFF6EC),
            Color(0xFF925721)
        )

        else -> if (dark) Triple(
            Color(0xFF48272D),
            Color(0xFF63383F),
            Color(0xFFFFBFC6)
        ) else Triple(
            Color(0xFFF4DDE0),
            Color(0xFFFFF4F4),
            Color(0xFF9B4149)
        )
    }

    val icon = when (label) {
        "Total users" -> Icons.Default.People
        "Active accounts" -> Icons.Default.CheckCircle
        "Deactivated accounts" -> Icons.Default.PersonOff
        else -> Icons.Default.Flag
    }

    Card(
        onClick = onClick,
        modifier = modifier.heightIn(min = 116.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = start
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(start, end)
                    )
                )
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = value.toString(),
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold,
                    color = foreground
                )

                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .background(
                            foreground.copy(alpha = 0.12f),
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = foreground,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = foreground
            )
        }
    }
}

@Composable
private fun CommunityStatRow(
    icon: ImageVector,
    label: String,
    value: Long
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .background(
                    MaterialTheme.colorScheme.primaryContainer,
                    RoundedCornerShape(12.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }

        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium
        )

        Text(
            text = value.toString(),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun AgeGradientBar(progress: Float) {
    val scheme = MaterialTheme.colorScheme

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(CircleShape)
            .background(scheme.surfaceVariant)
    ) {
        if (progress > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(
                        progress.coerceIn(0f, 1f)
                    )
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                scheme.primary,
                                scheme.tertiary
                            )
                        )
                    )
            )
        }
    }
}
