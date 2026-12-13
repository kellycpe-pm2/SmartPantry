package com.example.smartpantry.Screen.Profile

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.NotificationsNone
import com.example.smartpantry.storage.NotificationBadge
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.smartpantry.core.FeedbackFailure
import com.example.smartpantry.model.User
import com.example.smartpantry.ui.theme.FeedbackBanner
import java.text.SimpleDateFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProfileScreen(
    profile: User?,
    onChangePassword: () -> Unit,
    onAccountSecurity: () -> Unit,
    onMyFavourite: () -> Unit,
    onShoppingList: () -> Unit,
    onLogout: () -> Unit,
    onNotifications: () -> Unit = {},
    onMyRecipes: () -> Unit = {},
    allowAccountChanges: Boolean = true,
    loadIssue: FeedbackFailure? = null,
    onRetry: () -> Unit = {},
    refreshing: Boolean = false,
) {
    val isAdmin = profile?.role == "admin"

    var help by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmLogout by rememberSaveable { mutableStateOf(false) }
    if (!isAdmin && help == "FAQ") {
        ProfileFaq { help = null }
        return
    }
    val menu = buildList {
        if (isAdmin) {
            add(MenuItem(Icons.Filled.Lock, "Change Password", onChangePassword, allowAccountChanges))
        } else {
            add(MenuItem(Icons.Filled.Lock, "Account & Security", onAccountSecurity, allowAccountChanges))
            add(MenuItem(Icons.Filled.MenuBook, "My recipes", onMyRecipes))
            add(MenuItem(Icons.Filled.Favorite, "Favourites", onMyFavourite))
            add(MenuItem(Icons.Filled.ShoppingCart, "Shopping List", onShoppingList))
            add(MenuItem(Icons.Filled.HelpOutline, "Frequently Asked Questions", { help = "FAQ" }))
            add(MenuItem(Icons.Filled.Info, "About SmartPantry", { help = "About SmartPantry" }))
        }
        add(MenuItem(Icons.AutoMirrored.Filled.ExitToApp, "Log Out", { if (isAdmin) onLogout() else confirmLogout = true }))
    }

    // Surface sets the background AND the default text/icon colour from the theme,
    // so Text and Icon use BodyText instead of black, wherever this screen is shown.
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp).padding(bottom = 96.dp)) {
            val unread by NotificationBadge.count.collectAsState()
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                Text("My profile",Modifier.weight(1f),style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold)
                if (!isAdmin) IconButton(onClick = onNotifications) { BadgedBox(badge = { if (unread > 0) Badge { Text(if (unread > 99) "99+" else unread.toString()) } }) { Icon(Icons.Filled.NotificationsNone, "Notifications") } }
            }

            if (refreshing && profile == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            androidx.compose.material3.pulltorefresh.PullToRefreshBox(isRefreshing = refreshing && profile != null, onRefresh = onRetry, modifier = Modifier.weight(1f)) {
                LazyColumn(Modifier.fillMaxSize()) {
                    if (loadIssue != null) {
                        item {
                            FeedbackBanner(
                                title = loadIssue.title("Couldn’t load your profile.", "Profile unavailable"),
                                detail = when {
                                    profile != null && !allowAccountChanges ->
                                        "Showing saved details. Connect to the internet to edit."
                                    profile != null -> "Showing previously loaded details."
                                    loadIssue == FeedbackFailure.OFFLINE ->
                                        "Connect to the internet to load your profile details."
                                    else -> null
                                },
                                failure = loadIssue,
                                actionLabel = if (loadIssue.canRetry) "Retry" else null,
                                onAction = onRetry,
                            )
                        }
                    }
                    if (profile != null) {
                        item { Header(profile) }
                        item { DetailsCard(profile) }
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                    items(menu, key = { it.title }) {
                        when (it.title) {
                            "Account & Security", "Change Password" -> Text("Account", Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.primary)
                            "My recipes" -> Text("My Activity", Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.primary)
                            "Frequently Asked Questions" -> Text("Help & Information", Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.primary)
                        }
                        MenuRow(it)
                        HorizontalDivider()
                        if (it.title in listOf("Account & Security", "Change Password", "Shopping List", "About SmartPantry")) Spacer(Modifier.height(16.dp))
                    }
                }
            }
        }
    }
    if (confirmLogout) AlertDialog(onDismissRequest = { confirmLogout = false }, title = { Text("Log out?") }, text = { Text("You will need to sign in again.") }, confirmButton = { TextButton(onClick = { confirmLogout = false; onLogout() }) { Text("Log out") } }, dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text("Cancel") } })
    help?.takeIf { !isAdmin && it == "About SmartPantry" }?.let { title ->
        AlertDialog(onDismissRequest = { help = null }, title = { Text(title) }, text = {
            Text("SmartPantry helps households manage ingredients, discover recipes and track food consumption and waste.\n\nVersion 1.0.0")
        }, confirmButton = { TextButton(onClick = { help = null }) { Text("Close") } })
    }
}

// ---------- Private pieces(for UI stuff) ----------
private data class MenuItem(
    val icon: ImageVector,
    val title: String,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
)

@Composable
private fun Header(profile: User) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.size(96.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            if (!profile.avatarUrl.isNullOrBlank()) {
                coil.compose.AsyncImage(
                    model = profile.avatarUrl,
                    contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(
                    profile.displayName.firstOrNull()?.uppercase() ?: "?",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(profile.displayName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(profile.email, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            "Member since ${formatMemberSince(profile.memberSince)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun DetailsCard(profile: User) {
    val isAdmin = profile.role == "admin"
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (isAdmin) "Admin details" else "Personal details", fontWeight = FontWeight.Bold)
            if (isAdmin) {
                InfoRow("Role", "Admin")
            } else {
                InfoRow("Household size", profile.householdSize.toString())
                InfoRow("Date of birth", profile.dateOfBirth ?: "Not set")
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun MenuRow(item: MenuItem) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = item.enabled, onClick = item.onClick).padding(vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val colors = MaterialTheme.colorScheme
        val disabledColor = colors.onSurface.copy(alpha = 0.38f)
        Icon(item.icon, contentDescription = null, tint = if (item.enabled) colors.primary else disabledColor)
        Spacer(Modifier.width(20.dp))
        Text(item.title, Modifier.weight(1f), color = if (item.enabled) LocalContentColor.current else disabledColor)
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = if (item.enabled) colors.onSurfaceVariant else disabledColor
        )
    }
}

private fun formatMemberSince(raw: String): String =
    runCatching {
        val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(raw.take(10))!!
        SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(parsed)
    }.getOrDefault(raw)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProfileFaq(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    var expanded by rememberSaveable { mutableStateOf(-1) }
    val questions = listOf(
        "How do I manage ingredients?" to "Open Pantry to add, edit or remove ingredients and track expiry dates.",
        "How do I record food waste?" to "Open Food Log and add a wasted food record. Enter the quantity and other requested details.",
        "How do I report a review?" to "Open the menu beside another user's community comment and select Report review. Choose a reason and submit.",
        "How do I reactivate my account?" to "Contact an administrator to request account reactivation.",
        "Why is date of birth optional?" to "It is used for aggregated age distribution statistics. You can leave it blank."
    )
    Scaffold(topBar = { TopAppBar(title = { Text("Frequently Asked Questions") }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp), contentPadding = PaddingValues(bottom = 112.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(questions.size) { index ->
                val (question, answer) = questions[index]
                OutlinedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                    Row(Modifier.fillMaxWidth().clickable { expanded = if (expanded == index) -1 else index }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(question, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        Icon(if (expanded == index) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, if (expanded == index) "Collapse" else "Expand")
                    }
                    if (expanded == index) { HorizontalDivider(); Text(answer, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium) }
                }
            }
        }
    }
}
