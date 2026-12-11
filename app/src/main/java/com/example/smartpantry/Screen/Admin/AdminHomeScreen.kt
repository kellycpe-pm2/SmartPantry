package com.example.smartpantry.Screen.Admin

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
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
fun AdminEmptyPage(title: String, icon: ImageVector, heading: String, message: String) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column {
            Text("ADMIN WORKSPACE", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        }
        AdminEmptyState(icon, heading, message, Modifier.weight(1f).fillMaxWidth())
    }
}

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
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { error = true }
        finally { loading = false }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text("Dashboard", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        if (loading && stats == null) LinearProgressIndicator(Modifier.fillMaxWidth())
        androidx.compose.material3.pulltorefresh.PullToRefreshBox(isRefreshing = loading && stats != null, onRefresh = { request++ }, modifier = Modifier.weight(1f)) {
            androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (error) item { Text("Could not load statistics."); TextButton(onClick = { request++ }) { Text("Retry") } }
                stats?.let { s ->
                    item { Text("User Overview", style = MaterialTheme.typography.titleMedium) }
                    item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { StatCard("Total users", s.total, Modifier.weight(1f)) { onUsers("all") }; StatCard("Active accounts", s.active, Modifier.weight(1f)) { onUsers("active") } } }
                    item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { StatCard("Deactivated accounts", s.inactive, Modifier.weight(1f)) { onUsers("inactive") }; StatCard("Flagged reviews", s.flagged, Modifier.weight(1f), onReviews) } }
                    item { Text("Community Overview", style = MaterialTheme.typography.titleMedium) }
                    item { OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Text("Published recipes: ${s.published}"); Text("Total reviews: ${s.reviews}") } } }
                    item { Text("User Age Distribution", style = MaterialTheme.typography.titleMedium) }
                    item { OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Registered users with optional birth dates", style = MaterialTheme.typography.bodySmall)
                        val labels = listOf("Under 18", "18–24", "25–34", "35–44", "45–54", "55 and above", "Not provided")
                        val max = (s.ages.take(6).maxOrNull() ?: 0L).coerceAtLeast(1L)
                        labels.forEachIndexed { i, label ->
                            val n = s.ages.getOrElse(i) { 0L }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text(label); Text(n.toString()) }
                            if (i < 6) LinearProgressIndicator(progress = { n.toFloat() / max }, modifier = Modifier.fillMaxWidth())
                        }
                    } } }
                }
            }
        }
    }
}

@Composable
private fun StatCard(label: String, value: Long, modifier: Modifier, onClick: () -> Unit) {
    OutlinedCard(onClick = onClick, modifier = modifier) { Column(Modifier.padding(16.dp)) { Text(value.toString(), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold); Text(label, style = MaterialTheme.typography.bodySmall) } }
}
