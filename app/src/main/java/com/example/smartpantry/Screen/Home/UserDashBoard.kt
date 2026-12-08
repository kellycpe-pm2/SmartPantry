package com.example.smartpantry.Screen.Home

import com.example.smartpantry.viewmodel.DashboardViewModel
import com.example.smartpantry.core.FeedbackFailure
import com.example.smartpantry.core.feedbackFailure
import com.example.smartpantry.core.isDeviceOffline
import com.example.smartpantry.ui.theme.FeedbackBanner
import com.example.smartpantry.ui.theme.rememberDeviceConnectivity
import androidx.compose.ui.platform.LocalContext

import com.example.smartpantry.Screen.CommunityScreen.PantryImageCard
import com.example.smartpantry.Screen.CommunityScreen.pantryMatchLabel

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.smartpantry.R
import com.example.smartpantry.Screen.FoodLog.FoodLogViewModel
import com.example.smartpantry.Screen.CommunityScreen.*
import com.example.smartpantry.model.*
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

internal fun displayAmount(q: Double, u: String): String {
    val unit = normalizedUnit(u)
    return if (unit == "g" && q >= 1000) "${quantityText(q / 1000)} kg"
    else if (unit == "mL" && q >= 1000) "${quantityText(q / 1000)} L"
    else "${quantityText(q)} $unit"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UserDashboardScreen(
    foodLogVm: FoodLogViewModel,
    onOpenCommunityPost: (Long) -> Unit = {},
    onShoppingList: () -> Unit = {},
    onPantry: () -> Unit = {},
    onRecipes: () -> Unit = {},
    onRecords: () -> Unit = {},
    onIngredient: (Long) -> Unit = {},
    onPantryBatch: (Long, Long) -> Unit = { id, _ -> onIngredient(id) },
    onCreateIngredient: () -> Unit = {},
    onAddPantry: () -> Unit = {},
    onCreateRecipe: () -> Unit = {},
    userName: String = "",
    avatarUrl: String? = null,
    onProfile: () -> Unit = {}
) {
    LaunchedEffect(Unit) { foodLogVm.syncExpired() }

    val vm: DashboardViewModel = viewModel()
    val data by vm.data.collectAsState()
    val loading by vm.loading.collectAsState()
    val message by vm.message.collectAsState()
    val recommendations by vm.recommendations.collectAsState()
    val recError by vm.recommendationError.collectAsState()

    val zone = ZoneId.of("Asia/Kuala_Lumpur")
    var now by remember { mutableStateOf(java.time.LocalDateTime.now(zone)) }

    LaunchedEffect(Unit) {
        while (true) {
            now = java.time.LocalDateTime.now(zone)
            kotlinx.coroutines.delay(60000)
        }
    }

    val today = now.toLocalDate()
    val mealSlot = currentMealType(now.hour)
    val c = MaterialTheme.colorScheme

    val pantry = data.rows("pantry")
    val soon = pantry.filter {
        it.str("expiry") >= today.toString() && it.str("expiry") <= today.plusDays(3).toString()
    }.sortedBy { it.str("expiry") }.take(3)

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var rescueIndex by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(mealSlot, today) {
        rescueIndex = 0
        vm.refresh()
    }

    val ranked = homeRescueCandidates(recommendations, mealSlot)
    val rescue = ranked.getOrNull(if (ranked.isEmpty()) 0 else rescueIndex.mod(ranked.size))

    fun openRecipe(row: kotlinx.serialization.json.JsonObject) {
        val target = if (row.flag("published")) row.long("id") else -row.long("recipeId")
        if (target != 0L) onOpenCommunityPost(target)
    }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) {
                now = java.time.LocalDateTime.now(zone)
                vm.refresh()
                foodLogVm.syncExpired()
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val context = LocalContext.current
    val offline = rememberDeviceConnectivity().offline
    val weekError = foodLogVm.weekFailure?.let { feedbackFailure(it, isDeviceOffline(context)) }
    val hasWeekSnapshot = foodLogVm.weekSnapshotDate?.let { date ->
        date >= today.minusDays((today.dayOfWeek.value - 1).toLong()) && date <= today
    } == true
    val weekLogs = if (hasWeekSnapshot) foodLogVm.week else emptyList()
    val weekTotal = weekLogs.size
    val wastedWeek = weekLogs.filter { it.type == "Wasted" }

    // by amount (g/kg and mL/L); falls back to entry count if the week only has pcs/bag/etc.
    val measurable = weekLogs.filter { it.unit in setOf("g", "kg", "mL", "L") }
    val totalAmount = measurable.sumOf { it.base() }
    val wastedAmount = measurable.filter { it.type == "Wasted" }.sumOf { it.base() }
    val wasteRate = when {
        totalAmount > 0 -> wastedAmount * 100.0 / totalAmount
        weekTotal > 0 -> wastedWeek.size * 100.0 / weekTotal
        else -> 0.0
    }
    val saved = if (weekTotal > 0) 100.0 - wasteRate else 0.0

    Box(Modifier.fillMaxSize()) {
        PullToRefreshBox(isRefreshing = loading, onRefresh = { vm.refresh(); foodLogVm.syncExpired() }) {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(18.dp, 8.dp, 18.dp, 158.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painterResource(R.drawable.smartpantry_logo_horizontal),
                            "SmartPantry",
                            Modifier.weight(1f).height(36.dp),
                            alignment = Alignment.CenterStart,
                            contentScale = ContentScale.Fit
                        )
                        Surface(
                            Modifier.size(40.dp).clickable(onClick = onProfile),
                            shape = CircleShape,
                            color = c.primaryContainer
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (!avatarUrl.isNullOrBlank()) {
                                    coil.compose.AsyncImage(
                                        model = avatarUrl,
                                        contentDescription = "Profile",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Text(
                                        userName.trim().split(Regex("\\s+")).filter { it.isNotBlank() }.take(2)
                                            .joinToString("") { it.take(1) }.uppercase().ifBlank { "You" },
                                        fontWeight = FontWeight.Bold,
                                        color = c.primary
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        today.format(DateTimeFormatter.ofPattern("EEEE · d MMM", Locale.ENGLISH)).uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = c.primary,
                        fontWeight = FontWeight.Bold
                    )
                    val greeting = when (now.hour) {
                        in 5..11 -> "Good morning"
                        in 12..17 -> "Good afternoon"
                        else -> "Good evening"
                    }
                    Text(
                        "$greeting, ${userName.trim().ifBlank { "there" }}.",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                if (offline) item {
                    FeedbackBanner("You’re offline", failure = FeedbackFailure.OFFLINE)
                }

                item {
                    Surface(
                        Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(24.dp),
                        shadowElevation = 3.dp
                    ) {
                        Column(
                            Modifier.background(Brush.linearGradient(listOf(Color(0xFF235F62), Color(0xFF3D8C90)))),
                        ) {
                            Row(
                                Modifier.fillMaxWidth().clickable { foodLogVm.showWeek(); onRecords() }.padding(18.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Surface(shape = RoundedCornerShape(20.dp), color = Color.White.copy(alpha = .12f)) {
                                        Text(
                                            "Weekly Waste Rate",
                                            Modifier.padding(8.dp, 4.dp),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFFB8E7E7),
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Text(
                                        if (weekTotal > 0) String.format(Locale.US, "%.1f%%", wasteRate) else "—",
                                        style = MaterialTheme.typography.headlineLarge,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White
                                    )
                                    Text(
                                        if (weekTotal > 0) "${wastedWeek.size} wasted / $weekTotal entries this week"
                                        else if (hasWeekSnapshot) "No food log entries this week"
                                        else if (weekError == null) "Loading weekly data…" else "Weekly data unavailable",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = .85f)
                                    )
                                    Text(
                                        if (weekTotal > 0) "${wastedWeek.costText()} wasted · Tap for Food Log"
                                        else "Tap to open Food Log",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = .85f)
                                    )
                                }
                                Box(Modifier.size(78.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(
                                        progress = { if (weekTotal > 0) (saved / 100).toFloat() else 0f },
                                        modifier = Modifier.fillMaxSize(),
                                        color = Color(0xFFB8E7E7),
                                        trackColor = Color.White.copy(alpha = .18f),
                                        strokeWidth = 6.dp
                                    )
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            if (weekTotal > 0) String.format(Locale.US, "%.0f%%", saved) else "—",
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                        Text(
                                            "SAVED",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFFB8E7E7)
                                        )
                                    }
                                }
                            }
                            if (weekError != null && !offline) Box(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
                                FeedbackBanner(
                                    title = weekError.title("Couldn’t load this week’s waste data", "Weekly waste data is unavailable"),
                                    detail = if (hasWeekSnapshot) "Showing saved data." else null,
                                    failure = weekError,
                                    actionLabel = if (weekError.canRetry) "Retry" else null,
                                    onAction = foodLogVm::syncExpired
                                )
                            }
                        }
                    }
                }

                message?.takeUnless { offline }?.let { failure ->
                    item {
                        FeedbackBanner(
                            title = failure.title("Couldn’t refresh your overview", "Home overview is unavailable"),
                            detail = if (data.isNotEmpty()) "Showing saved totals." else null,
                            failure = failure,
                            actionLabel = if (failure.canRetry) "Retry" else null,
                            enabled = !loading,
                            onAction = { vm.refresh() }
                        )
                    }
                }

                item {
                    Row(
                        Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HomeMetricTile(
                            title = "My Pantry",
                            value = if (data.isEmpty()) "Open pantry"
                            else "${pantry.map { it.long("ingredientId") }.filter { it > 0 }.distinct().size} items · ${pantry.size} batches",
                            icon = Icons.Default.Inventory2,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            onClick = onPantry
                        )
                        HomeMetricTile(
                            title = "Shopping List",
                            value = if (data.isEmpty()) "Open your list"
                            else "${data.long("toBuy")} to buy · ${data.long("purchased")} done",
                            icon = Icons.Default.ShoppingCart,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            onClick = onShoppingList
                        )
                    }
                }

                if (rescue != null) item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, Color(0xFF83D1D1)),
                        color = c.surfaceContainerLow
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.LocalFireDepartment, null, Modifier.size(20.dp), tint = Color(0xFFE89B25))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    rescueMealHeading(mealSlot, rescue.words("mealTypes")),
                                    Modifier.weight(1f),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                TextButton(
                                    onClick = { rescueIndex = (rescueIndex + 1).mod(ranked.size) },
                                    enabled = ranked.size > 1,
                                    contentPadding = PaddingValues(4.dp)
                                ) {
                                    Icon(Icons.Default.Shuffle, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Shuffle", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            Surface(
                                Modifier.fillMaxWidth().clickable { openRecipe(rescue) },
                                shape = RoundedCornerShape(12.dp),
                                color = c.surface,
                                border = BorderStroke(1.dp, c.outlineVariant)
                            ) {
                                Row(
                                    Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    RecipePhoto(rescue.str("image"), Modifier.size(62.dp).clip(RoundedCornerShape(12.dp)))
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(rescue.str("title"), fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            if (rescue.flag("useSoon")) "Uses ${rescue.long("soonCount").coerceAtLeast(1)} expiring ingredient(s)"
                                            else pantryMatchLabel(rescue),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = c.onSurfaceVariant
                                        )
                                    }
                                    Icon(Icons.Default.ChevronRight, "Open recipe", Modifier.size(20.dp), tint = c.primary)
                                }
                            }
                        }
                    }
                }

                item { HomeSectionTitle("Use ingredients first", onPantry) }

                if (soon.isEmpty()) item {
                    Text(
                        when {
                            offline && "pantry" !in data -> "Connect to the internet to check expiring stock."
                            offline -> "No expiring stock in your saved pantry data."
                            "pantry" !in data -> "Pull down to load your pantry stock."
                            else -> "No available stock expires within 3 days."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onSurfaceVariant
                    )
                }

                items(soon, key = { it.long("id") }) { row ->
                    val days = ChronoUnit.DAYS.between(today, LocalDate.parse(row.str("expiry")))
                    val (expiryLabel, expiryBg, expiryFg) = when (days) {
                        0L -> Triple("Expires today", Color(0xFFFFE2DC), Color(0xFF931E14))
                        1L -> Triple("Tomorrow", Color(0xFFFFF1BA), Color(0xFF76520C))
                        else -> Triple("In $days days", Color(0xFFFFF5CC), Color(0xFF7A5A12))
                    }
                    Surface(
                        Modifier.fillMaxWidth().clickable { onPantryBatch(row.long("ingredientId"), row.long("id")) },
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, c.outlineVariant),
                        color = c.surface
                    ) {
                        Row(
                            Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            RecipePhoto(
                                row.str("image").ifBlank { row.str("name").lowercase() },
                                Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)),
                                false
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        row.str("name", "Ingredient"),
                                        Modifier.weight(1f),
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Surface(shape = RoundedCornerShape(8.dp), color = expiryBg) {
                                        Text(
                                            text = expiryLabel,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = expiryFg,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                                Text(
                                    displayAmount(row.number("quantity"), row.str("unit")),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = c.onSurfaceVariant
                                )
                                val remaining = runCatching {
                                    val purchase = LocalDate.parse(row.str("purchaseDate"))
                                    val expiry = LocalDate.parse(row.str("expiry"))
                                    val span = ChronoUnit.DAYS.between(purchase, expiry)
                                    if (span <= 0) null
                                    else (ChronoUnit.DAYS.between(today, expiry).toFloat() / span).coerceIn(0f, 1f)
                                }.getOrNull()
                                if (remaining != null) {
                                    LinearProgressIndicator(
                                        progress = { remaining },
                                        modifier = Modifier.fillMaxWidth().height(4.dp),
                                        color = Color(0xFFE0B744),
                                        trackColor = c.surfaceContainerLow
                                    )
                                }
                            }
                            Icon(Icons.Default.ChevronRight, "View batch", Modifier.size(20.dp), tint = c.primary)
                        }
                    }
                }

                homeRecommendedRecipes(
                    ranked, recommendations.isNotEmpty(), if (offline) FeedbackFailure.OFFLINE else recError.takeUnless { it == message },
                    loading, { vm.refresh() }, onRecipes, ::openRecipe
                )
                item { CommunityDiscover(onOpenCommunityPost, onRecipes, offline) }
            }
        }
        ContextAddButton(
            Modifier.align(Alignment.BottomEnd).padding(end = 20.dp, bottom = 104.dp),
            onCreateRecipe,
            onCreateIngredient,
            onAddPantry
        )
    }
}

@Composable
private fun HomeMetricTile(
    title: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val c = MaterialTheme.colorScheme
    Surface(
        modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, c.outlineVariant),
        color = c.surfaceContainerLow
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = RoundedCornerShape(10.dp), color = c.surface) {
                    Icon(icon, null, Modifier.padding(8.dp).size(20.dp), tint = c.primary)
                }
                Spacer(Modifier.weight(1f))
                Icon(Icons.Default.ChevronRight, null, Modifier.size(18.dp), tint = c.onSurfaceVariant)
            }
            Text(title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
            Text(value, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        }
    }
}

@Composable
internal fun HomeSectionTitle(title: String, onSeeAll: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        TextButton(onClick = onSeeAll, contentPadding = PaddingValues(start = 8.dp, end = 0.dp)) {
            Text("See all", style = MaterialTheme.typography.labelLarge)
        }
    }
}
