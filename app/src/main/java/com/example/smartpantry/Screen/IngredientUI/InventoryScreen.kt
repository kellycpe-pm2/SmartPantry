package com.example.smartpantry.Screen.IngredientUI

import android.app.DatePickerDialog
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.smartpantry.Screen.CommunityScreen.RecipePhoto
import com.example.smartpantry.Screen.CommunityScreen.SmartPantrySectionHeader
import com.example.smartpantry.Screen.CommunityScreen.UnitConversionHelper
import com.example.smartpantry.Screen.FoodLog.FoodLogRepository
import com.example.smartpantry.Screen.Home.ContextAddButton
import com.example.smartpantry.model.Ingredient
import com.example.smartpantry.model.IngredientUser
import com.example.smartpantry.viewmodel.IngredientUserViewModel
import com.example.smartpantry.viewmodel.IngredientViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs

private const val INVENTORY_DONE_EPSILON = 1e-4

private fun formatQty2(value: Double): String {
    val clean = if (!value.isFinite() || abs(value) < INVENTORY_DONE_EPSILON) 0.0 else value
    return String.format(Locale.getDefault(), "%.2f", clean)
}

private fun startOfTodayMillis(): Long {
    return Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

private fun endOfDayMillis(year: Int, monthZeroBased: Int, dayOfMonth: Int): Long {
    return Calendar.getInstance().apply {
        set(Calendar.YEAR, year)
        set(Calendar.MONTH, monthZeroBased)
        set(Calendar.DAY_OF_MONTH, dayOfMonth)
        set(Calendar.HOUR_OF_DAY, 23)
        set(Calendar.MINUTE, 59)
        set(Calendar.SECOND, 59)
        set(Calendar.MILLISECOND, 999)
    }.timeInMillis
}

private fun hasValidatedInternet(context: Context): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return false
    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}

@Immutable
data class SpSemanticPalette(
    val isDark: Boolean,
    val accentChipBg: Color,
    val accentChipFg: Color,
    val gradientStart: Color,
    val gradientEnd: Color,
    val gradientOnContent: Color,
    val successBg: Color,
    val successFg: Color,
    val successBar: Color,
    val warnBg: Color,
    val warnFg: Color,
    val warnBar: Color,
    val dangerBg: Color,
    val dangerFg: Color,
    val dangerBar: Color,
    val freezerBg: Color,
    val freezerFg: Color,
    val pantryBg: Color,
    val pantryFg: Color,
    val toastCardBg: Color,
    val toastCardFg: Color,
    val toastActionFg: Color,
    val toastCardBorder: Color
)

@Composable
fun spSemanticPalette(): SpSemanticPalette {
    val cs = MaterialTheme.colorScheme
    val isDark = cs.background.luminance() < 0.5f
    return remember(isDark, cs.primary, cs.onPrimary, cs.primaryContainer, cs.onPrimaryContainer) {
        if (isDark) {
            SpSemanticPalette(
                isDark = true,
                accentChipBg = cs.primaryContainer,
                accentChipFg = cs.onPrimaryContainer,
                gradientStart = cs.primary,
                gradientEnd = Color(0xFF83D1D1),
                gradientOnContent = cs.onPrimary,
                successBg = Color(0xFF123524),
                successFg = Color(0xFF6EE7B7),
                successBar = Color(0xFF34D399),
                warnBg = Color(0xFF3B2E0E),
                warnFg = Color(0xFFFDE047),
                warnBar = Color(0xFFFBBF24),
                dangerBg = Color(0xFF3F1518),
                dangerFg = Color(0xFFFCA5A5),
                dangerBar = Color(0xFFF87171),
                freezerBg = Color(0xFF0C2D42),
                freezerFg = Color(0xFF7DD3FC),
                pantryBg = Color(0xFF3B290F),
                pantryFg = Color(0xFFFCD34D),
                toastCardBg = Color(0xFF1A3A38),
                toastCardFg = Color(0xFFE6F4F1),
                toastActionFg = Color(0xFF7AD7D0),
                toastCardBorder = Color(0xFF2D5955)
            )
        } else {
            SpSemanticPalette(
                isDark = false,
                accentChipBg = Color(0xFF83D1D1),
                accentChipFg = cs.onSurface,
                gradientStart = cs.primary,
                gradientEnd = Color(0xFF2B7377),
                gradientOnContent = cs.onPrimary,
                successBg = Color(0xFFDCFCE7),
                successFg = Color(0xFF166534),
                successBar = Color(0xFF10B981),
                warnBg = Color(0xFFFEF9C3),
                warnFg = Color(0xFF854D0E),
                warnBar = Color(0xFFFBBF24),
                dangerBg = Color(0xFFFEE2E2),
                dangerFg = Color(0xFFB91C1C),
                dangerBar = Color(0xFFDC2626),
                freezerBg = Color(0xFFE0F2FE),
                freezerFg = Color(0xFF075985),
                pantryBg = Color(0xFFFEF3C7),
                pantryFg = Color(0xFF92400E),
                toastCardBg = Color(0xFFC7DFDC),
                toastCardFg = Color(0xFF1C2B2A),
                toastActionFg = Color(0xFF237A75),
                toastCardBorder = Color(0xFFA9C9C5)
            )
        }
    }
}

data class FreshnessMeta(
    val label: String,
    val shortLabel: String,
    val ratio: Float,
    val badgeBg: Color,
    val badgeFg: Color,
    val barColor: Color
)

fun computeFreshness(
    expiredDate: Long,
    palette: SpSemanticPalette,
    neutralBg: Color,
    neutralFg: Color,
    neutralBar: Color,
    now: Long = System.currentTimeMillis(),
    typicalMaxDays: Int = 14,
    locale: Locale = Locale.getDefault()
): FreshnessMeta {
    if (expiredDate <= 0L) {
        return FreshnessMeta(
            label = "No expiry date",
            shortLabel = "No exp",
            ratio = 0.85f,
            badgeBg = neutralBg,
            badgeFg = neutralFg,
            barColor = neutralBar
        )
    }
    val daysLeft = TimeUnit.MILLISECONDS.toDays(expiredDate - now)
    val span = typicalMaxDays.coerceAtLeast(7).toFloat()
    val ratio = when {
        daysLeft < 0 -> 0.05f
        daysLeft == 0L -> 0.08f
        daysLeft <= 3 -> (daysLeft / span).coerceIn(0.16f, 0.35f)
        else -> (daysLeft / span).coerceIn(0.55f, 0.96f)
    }
    val dateStr = SimpleDateFormat("dd MMM", locale).format(Date(expiredDate))
    return when {
        daysLeft < 0 -> FreshnessMeta(
            label = "Expired ${-daysLeft}d ago",
            shortLabel = "Expired",
            ratio = ratio,
            badgeBg = palette.dangerBg,
            badgeFg = palette.dangerFg,
            barColor = palette.dangerBar
        )
        daysLeft == 0L -> FreshnessMeta(
            label = "Expires today",
            shortLabel = "Today",
            ratio = ratio,
            badgeBg = palette.dangerBg,
            badgeFg = palette.dangerFg,
            barColor = palette.dangerBar
        )
        daysLeft == 1L -> FreshnessMeta(
            label = "Expires tomorrow",
            shortLabel = "1d left",
            ratio = ratio,
            badgeBg = palette.warnBg,
            badgeFg = palette.warnFg,
            barColor = palette.warnBar
        )
        daysLeft <= 5L -> FreshnessMeta(
            label = "Expires in ${daysLeft}d",
            shortLabel = "${daysLeft}d left",
            ratio = ratio,
            badgeBg = palette.warnBg,
            badgeFg = palette.warnFg,
            barColor = palette.warnBar
        )
        else -> FreshnessMeta(
            label = "Exp $dateStr (${daysLeft}d)",
            shortLabel = "${daysLeft}d left",
            ratio = ratio,
            badgeBg = palette.successBg,
            badgeFg = palette.successFg,
            barColor = palette.successBar
        )
    }
}

fun spFormatShelfLife(minDays: Number?, maxDays: Number?): String? {
    val min = minDays?.toInt()?.takeIf { it >= 0 }
    val max = maxDays?.toInt()?.takeIf { it >= 0 }
    return when {
        min != null && max != null && min != max -> "${min}–${max} days"
        max != null -> "$max days"
        min != null -> "$min days"
        else -> null
    }
}

@Composable
fun FreshnessProgressBar(
    ratio: Float,
    barColor: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(ratio.coerceIn(0.04f, 1f))
                .fillMaxHeight()
                .clip(CircleShape)
                .background(barColor)
        )
    }
}

@Composable
fun SpPillBadge(
    text: String,
    bg: Color,
    fg: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = bg,
        modifier = modifier
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun SpSegmentedPillTabs(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cs.surfaceVariant,
        border = BorderStroke(1.dp, cs.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            tabs.forEachIndexed { idx, label ->
                val active = idx == selectedIndex
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (active) cs.primary else Color.Transparent)
                        .clickable { onSelect(idx) }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (active) cs.onPrimary else cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun SpPrimaryGradientButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    isLoading: Boolean = false
) {
    val cs = MaterialTheme.colorScheme
    val palette = spSemanticPalette()
    val brush = if (enabled) {
        Brush.horizontalGradient(listOf(palette.gradientStart, palette.gradientEnd))
    } else {
        Brush.horizontalGradient(listOf(cs.outlineVariant, cs.outlineVariant))
    }
    val contentColor = if (enabled) palette.gradientOnContent else cs.onSurfaceVariant

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(brush)
            .clickable(enabled = enabled && !isLoading, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = contentColor
            )
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (icon != null) {
                    Icon(icon, null, tint = contentColor, modifier = Modifier.size(18.dp))
                }
                Text(
                    text = text,
                    color = contentColor,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}

@Composable
fun SpBottomToastBanner(
    message: String,
    palette: SpSemanticPalette,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = palette.toastCardBg,
        border = BorderStroke(1.dp, palette.toastCardBorder),
        shadowElevation = 8.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = 18.dp, end = 10.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = message,
                color = palette.toastCardFg,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(30.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Dismiss",
                    tint = palette.toastCardFg,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun SpRecipeStyleSnackbar(
    data: SnackbarData,
    palette: SpSemanticPalette
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = palette.toastCardBg,
        border = BorderStroke(1.dp, palette.toastCardBorder),
        shadowElevation = 8.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = data.visuals.message,
                color = palette.toastCardFg,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            data.visuals.actionLabel?.let { actionLabel ->
                TextButton(
                    onClick = { data.performAction() },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = actionLabel,
                        color = palette.toastActionFg,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            IconButton(
                onClick = { data.dismiss() },
                modifier = Modifier.size(30.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Dismiss",
                    tint = palette.toastCardFg,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

private data class SpGroupedPantryItem(
    val ingredientId: Long,
    val ingredient: Ingredient?,
    val batches: List<IngredientUser>,
    val totalQuantity: Double,
    val primaryUnit: String,
    val locations: List<String>,
    val earliestExpiry: Long
)

private data class StorageZoneSpec(
    val key: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val badgeBg: Color,
    val badgeFg: Color
)

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun InventoryScreen(
    onAddInventoryClick: () -> Unit,
    onCreateIngredientClick: () -> Unit,
    onEditIngredientClick: (Long) -> Unit = {},
    onIngredientClick: (Long) -> Unit,
    onEditClick: (Long) -> Unit,
    onUpdateBatch: ((IngredientUser) -> Unit)? = null,
    vm: IngredientUserViewModel = viewModel(),
    ingredientVm: IngredientViewModel = viewModel(),
    onBack: (() -> Unit)? = null
) {
    val cs = MaterialTheme.colorScheme
    val palette = spSemanticPalette()

    val inventory by vm.inventory.collectAsState()
    val allIngredients by ingredientVm.ingredients.collectAsState()
    val isLoading by vm.isLoading.collectAsState()
    val haptics = LocalHapticFeedback.current
    val currentLocale = LocalLocale.current.platformLocale
    val context = LocalContext.current

    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    var pendingCreateIngredient by remember { mutableStateOf(false) }
    var knownIngredientIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var createdSuccessMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(allIngredients) {
        val currentIds = allIngredients.mapNotNull { it.ingredientId }.filter { it != 0L }.toSet()
        if (pendingCreateIngredient && knownIngredientIds.isNotEmpty()) {
            val added = allIngredients.firstOrNull { ing ->
                val id = ing.ingredientId
                id != null && id != 0L && id !in knownIngredientIds
            }
            if (added != null) {
                createdSuccessMessage = "Created \"${added.ingredientName}\" successfully."
                pendingCreateIngredient = false
            }
        }
        knownIngredientIds = currentIds
    }

    LaunchedEffect(createdSuccessMessage) {
        if (createdSuccessMessage != null) {
            delay(3000L)
            createdSuccessMessage = null
        }
    }

    LaunchedEffect(inventory, allIngredients) {
        val todayStart = startOfTodayMillis()
        val expiredBatches = inventory.filter { batch ->
            val ingId = batch.ingredientId ?: 0L
            ingId != 0L &&
                    (batch.quantity ?: 0.0) > INVENTORY_DONE_EPSILON &&
                    batch.expiredDate > 0L &&
                    batch.expiredDate < todayStart
        }
        if (expiredBatches.isNotEmpty()) {
            runCatching { FoodLogRepository.syncExpired() }
            expiredBatches.mapNotNull { it.id }.forEach { batchId ->
                vm.deleteInventoryItem(batchId)
            }
        }
    }

    val ingredientMap = remember(allIngredients) {
        allIngredients
            .filter { (it.ingredientId ?: 0L) != 0L }
            .associateBy { it.ingredientId!! }
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("All") }

    var longPressedPantryGroup by remember { mutableStateOf<SpGroupedPantryItem?>(null) }
    var longPressedPantryBatch by remember { mutableStateOf<IngredientUser?>(null) }
    var editingBatch by remember { mutableStateOf<IngredientUser?>(null) }
    var sheetQty by remember { mutableStateOf("") }
    var sheetUnit by remember { mutableStateOf("pcs") }
    var sheetLocation by remember { mutableStateOf("Fridge") }
    var sheetExpiryDaysText by remember { mutableStateOf("") }
    var sheetExpiryMillis by remember { mutableStateOf(0L) }
    var sheetErrorText by remember { mutableStateOf<String?>(null) }
    var unitMenuExpanded by remember { mutableStateOf(false) }

    var exportTarget by remember { mutableStateOf<Pair<Ingredient, List<IngredientUser>>?>(null) }
    var deleteConfirmBatch by remember { mutableStateOf<Pair<Ingredient, List<IngredientUser>>?>(null) }

    val now = System.currentTimeMillis()
    val threeDaysMs = TimeUnit.DAYS.toMillis(3)

    val pantryFilters = listOf("All", "Fridge", "Freezer", "Pantry", "Expiring Soon")

    var isRefreshing by remember { mutableStateOf(false) }

    val onRefresh: () -> Unit = {
        coroutineScope.launch {
            if (!hasValidatedInternet(context)) {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(
                    message = "You are offline. Showing local pantry items.",
                    duration = SnackbarDuration.Short
                )
                return@launch
            }

            isRefreshing = true
            try {
                vm.refreshData()
                vm.refreshInventory(force = true)
                ingredientVm.refreshIngredients(force = true)
                delay(500)
            } finally {
                isRefreshing = false
            }
        }
    }

    val activeBatches = remember(inventory, ingredientMap, searchQuery) {
        inventory
            .filter { batch ->
                val ingId = batch.ingredientId
                (batch.quantity ?: 0.0) > INVENTORY_DONE_EPSILON && ingId != null && ingId != 0L
            }
            .filter { batch ->
                val ingId = batch.ingredientId ?: 0L
                val name = ingredientMap[ingId]?.ingredientName.orEmpty()
                searchQuery.isBlank() ||
                        name.contains(searchQuery, ignoreCase = true) ||
                        (batch.locationStorage ?: "").contains(searchQuery, ignoreCase = true)
            }
            .sortedBy { if (it.expiredDate > 0L) it.expiredDate else Long.MAX_VALUE }
    }

    val groupedPantry = remember(activeBatches, ingredientMap, selectedFilter) {
        activeBatches
            .groupBy { it.ingredientId!! }
            .map { (ingId, batches) ->
                val sortedBatches = batches.sortedBy {
                    if (it.expiredDate > 0L) it.expiredDate else Long.MAX_VALUE
                }
                val rawSum = sortedBatches.sumOf { it.quantity ?: 0.0 }
                SpGroupedPantryItem(
                    ingredientId = ingId,
                    ingredient = ingredientMap[ingId],
                    batches = sortedBatches,
                    totalQuantity = if (rawSum <= INVENTORY_DONE_EPSILON) 0.0 else rawSum,
                    primaryUnit = sortedBatches.firstOrNull()?.quantityUnit.orEmpty(),
                    locations = sortedBatches.mapNotNull { it.locationStorage?.takeIf(String::isNotBlank) }.distinct(),
                    earliestExpiry = sortedBatches.map { it.expiredDate }.filter { it > 0L }.minOrNull() ?: 0L
                )
            }
            .filter { it.totalQuantity > INVENTORY_DONE_EPSILON }
            .filter { group ->
                when (selectedFilter) {
                    "All" -> true
                    "Expiring Soon" -> group.batches.any { it.expiredDate in 1L..(now + threeDaysMs) }
                    else -> group.locations.any { it.equals(selectedFilter, ignoreCase = true) }
                }
            }
            .sortedBy { if (it.earliestExpiry > 0L) it.earliestExpiry else Long.MAX_VALUE }
    }

    val filteredPantryBatches = remember(activeBatches, selectedFilter) {
        activeBatches.filter { batch ->
            when (selectedFilter) {
                "All" -> true
                "Expiring Soon" -> batch.expiredDate in 1L..(now + threeDaysMs)
                else -> (batch.locationStorage ?: "Pantry").equals(selectedFilter, ignoreCase = true)
            }
        }
    }

    val zones = remember(cs.primaryContainer, cs.onPrimaryContainer, palette) {
        listOf(
            StorageZoneSpec("Fridge", "Fridge", "1–4°C Fresh Chiller", Icons.Default.Kitchen, cs.primaryContainer, cs.onPrimaryContainer),
            StorageZoneSpec("Freezer", "Freezer", "-18°C Deep Freeze", Icons.Default.AcUnit, palette.freezerBg, palette.freezerFg),
            StorageZoneSpec("Pantry", "Pantry & Counter", "Dry Room Temperature", Icons.Default.WbSunny, palette.pantryBg, palette.pantryFg)
        )
    }

    Scaffold(
        containerColor = cs.background,
        topBar = {
            SmartPantrySectionHeader(
                title = "My pantry",
                showBack = onBack != null,
                onBack = onBack,
                action = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SpPillBadge(
                            text = "${activeBatches.size} batches",
                            bg = cs.surfaceVariant,
                            fg = cs.primary
                        )
                        IconButton(onClick = onRefresh) {
                            Icon(Icons.Default.Refresh, "Sync pantry", tint = cs.primary)
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            Modifier
                .fillMaxSize()
                .background(cs.background)
                .padding(innerPadding)
        ) {
            Column(Modifier.fillMaxSize()) {
                if (isLoading) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = cs.primary,
                        trackColor = cs.surfaceVariant
                    )
                }

                PullToRefreshBox(
                    isRefreshing = isRefreshing || isLoading,
                    onRefresh = onRefresh,
                    modifier = Modifier.fillMaxSize()
                ) {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp, 10.dp, 16.dp, 200.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it.take(80) },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                placeholder = {
                                    Text(
                                        "Search ingredients (e.g. rice, egg)",
                                        color = cs.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                },
                                leadingIcon = { Icon(Icons.Default.Search, null, tint = cs.onSurfaceVariant) },
                                trailingIcon = if (searchQuery.isNotBlank()) ({
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Default.Close, "Clear", tint = cs.onSurfaceVariant)
                                    }
                                }) else null,
                                shape = RoundedCornerShape(16.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = cs.surfaceVariant,
                                    unfocusedContainerColor = cs.surfaceVariant,
                                    focusedBorderColor = cs.primary,
                                    unfocusedBorderColor = cs.outlineVariant
                                )
                            )
                        }

                        item {
                            SpSegmentedPillTabs(
                                tabs = listOf(
                                    "Zones",
                                    "Stock (${groupedPantry.size})",
                                    "Ungrouped (${filteredPantryBatches.size})"
                                ),
                                selectedIndex = selectedTab,
                                onSelect = {
                                    selectedTab = it
                                    if (it == 0) selectedFilter = "All"
                                }
                            )
                        }

                        if (selectedTab == 1 || selectedTab == 2) {
                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    pantryFilters.forEach { filter ->
                                        val selected = selectedFilter == filter
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (selected) palette.accentChipBg else cs.surface,
                                            border = BorderStroke(
                                                1.dp,
                                                if (selected) cs.primary else cs.outlineVariant
                                            ),
                                            modifier = Modifier.clickable { selectedFilter = filter }
                                        ) {
                                            Text(
                                                text = filter,
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = if (selected) palette.accentChipFg else cs.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (selectedTab == 0) {
                            items(zones, key = { it.key }) { zone ->
                                val zoneBatches = activeBatches.filter { batch ->
                                    val loc = batch.locationStorage.orEmpty().trim()
                                    when (zone.key) {
                                        "Fridge" -> loc.equals("Fridge", ignoreCase = true)
                                        "Freezer" -> loc.equals("Freezer", ignoreCase = true)
                                        else -> !loc.equals("Fridge", ignoreCase = true) && !loc.equals("Freezer", ignoreCase = true)
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(22.dp),
                                    color = cs.surfaceVariant,
                                    border = BorderStroke(1.dp, cs.outlineVariant),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(38.dp)
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .background(zone.badgeBg),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(zone.icon, null, tint = zone.badgeFg, modifier = Modifier.size(20.dp))
                                                }
                                                Column {
                                                    Text(
                                                        text = zone.title,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        color = cs.onSurface
                                                    )
                                                    Text(
                                                        text = zone.subtitle,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = cs.onSurfaceVariant
                                                    )
                                                }
                                            }
                                            Surface(
                                                shape = CircleShape,
                                                color = cs.surface,
                                                border = BorderStroke(1.dp, cs.outlineVariant)
                                            ) {
                                                Text(
                                                    text = "${zoneBatches.size} ${if (zoneBatches.size == 1) "batch" else "batches"}",
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = cs.primary
                                                )
                                            }
                                        }

                                        if (zoneBatches.isEmpty()) {
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = cs.surface.copy(alpha = 0.75f),
                                                border = BorderStroke(1.dp, cs.outlineVariant),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    text = "No items in ${zone.title}",
                                                    modifier = Modifier.padding(14.dp),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = cs.onSurfaceVariant
                                                )
                                            }
                                        } else {
                                            val rows = zoneBatches.chunked(2)
                                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                rows.forEach { rowItems ->
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        rowItems.forEach { batch ->
                                                            val ingId = batch.ingredientId ?: 0L
                                                            val ing = ingredientMap[ingId]
                                                            val imgUrl = ing?.localImagePath?.takeIf { File(it).exists() } ?: ing?.image.orEmpty()
                                                            val fresh = computeFreshness(
                                                                expiredDate = batch.expiredDate,
                                                                palette = palette,
                                                                neutralBg = cs.surfaceVariant,
                                                                neutralFg = cs.onSurfaceVariant,
                                                                neutralBar = cs.primaryContainer,
                                                                now = now,
                                                                typicalMaxDays = ing?.maxExpiredDuration?.toInt() ?: 14,
                                                                locale = currentLocale
                                                            )
                                                            Surface(
                                                                shape = RoundedCornerShape(16.dp),
                                                                color = cs.surface,
                                                                border = BorderStroke(1.dp, cs.outlineVariant),
                                                                modifier = Modifier
                                                                    .weight(1f)
                                                                    .clip(RoundedCornerShape(16.dp))
                                                                    .clickable { if (ingId != 0L) onIngredientClick(ingId) }
                                                            ) {
                                                                Column(
                                                                    modifier = Modifier.padding(10.dp),
                                                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                                                ) {
                                                                    Row(
                                                                        verticalAlignment = Alignment.CenterVertically,
                                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                                    ) {
                                                                        RecipePhoto(
                                                                            url = imgUrl,
                                                                            modifier = Modifier
                                                                                .size(38.dp)
                                                                                .clip(RoundedCornerShape(10.dp)),
                                                                            recipeFallback = false
                                                                        )
                                                                        Column(Modifier.weight(1f)) {
                                                                            Text(
                                                                                text = ing?.ingredientName ?: "Offline Ingredient ($ingId)",
                                                                                style = MaterialTheme.typography.labelLarge,
                                                                                fontWeight = FontWeight.ExtraBold,
                                                                                color = cs.onSurface,
                                                                                maxLines = 1,
                                                                                overflow = TextOverflow.Ellipsis
                                                                            )
                                                                            Text(
                                                                                text = "${formatQty2(batch.quantity ?: 0.0)} ${batch.quantityUnit.orEmpty()}",
                                                                                style = MaterialTheme.typography.labelSmall,
                                                                                color = cs.onSurfaceVariant
                                                                            )
                                                                            if ((batch.id ?: 0) < 0 && batch.sourceShoppingItemId != null) {
                                                                                SpPillBadge("Pending sync", palette.warnBg, palette.warnFg)
                                                                            }
                                                                        }
                                                                    }
                                                                    Row(
                                                                        modifier = Modifier.fillMaxWidth(),
                                                                        horizontalArrangement = Arrangement.SpaceBetween
                                                                    ) {
                                                                        Text(
                                                                            text = fresh.shortLabel,
                                                                            style = MaterialTheme.typography.labelSmall,
                                                                            fontWeight = FontWeight.Bold,
                                                                            color = fresh.badgeFg
                                                                        )
                                                                        Text(
                                                                            text = "${(fresh.ratio * 100).toInt()}%",
                                                                            style = MaterialTheme.typography.labelSmall,
                                                                            color = cs.onSurfaceVariant
                                                                        )
                                                                    }
                                                                    FreshnessProgressBar(ratio = fresh.ratio, barColor = fresh.barColor)
                                                                }
                                                            }
                                                        }
                                                        if (rowItems.size == 1) {
                                                            Spacer(Modifier.weight(1f))
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else if (selectedTab == 1) {
                            if (groupedPantry.isEmpty()) {
                                item {
                                    SpEmptyPantryCard(
                                        title = "No pantry items found",
                                        subtitle = "Tap + to add ingredients to your Fridge, Freezer, or Pantry.",
                                        buttonLabel = "Add Stock",
                                        onAction = onAddInventoryClick
                                    )
                                }
                            } else {
                                items(groupedPantry, key = { it.ingredientId }) { group ->
                                    val dismissState = rememberSwipeToDismissBoxState(
                                        confirmValueChange = { value ->
                                            if (value == SwipeToDismissBoxValue.EndToStart) {
                                                val targetIng = group.ingredient ?: Ingredient(
                                                    ingredientId = group.ingredientId,
                                                    ingredientName = "Ingredient #${group.ingredientId}"
                                                )
                                                deleteConfirmBatch = targetIng to group.batches
                                            }
                                            false
                                        }
                                    )
                                    SwipeToDismissBox(
                                        state = dismissState,
                                        enableDismissFromStartToEnd = false,
                                        backgroundContent = {
                                            val bgColor by animateColorAsState(
                                                if (dismissState.targetValue == SwipeToDismissBoxValue.EndToStart) palette.dangerBar
                                                else palette.dangerBg,
                                                label = "swipe_bg_pantry"
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .clip(RoundedCornerShape(18.dp))
                                                    .background(bgColor)
                                                    .padding(horizontal = 20.dp),
                                                contentAlignment = Alignment.CenterEnd
                                            ) {
                                                Icon(Icons.Default.DeleteOutline, "Delete", tint = Color.White)
                                            }
                                        }
                                    ) {
                                        val ing = group.ingredient
                                        val imgUrl = ing?.localImagePath?.takeIf { File(it).exists() } ?: ing?.image.orEmpty()
                                        val fresh = computeFreshness(
                                            expiredDate = group.earliestExpiry,
                                            palette = palette,
                                            neutralBg = cs.surfaceVariant,
                                            neutralFg = cs.onSurfaceVariant,
                                            neutralBar = cs.primaryContainer,
                                            now = now,
                                            typicalMaxDays = ing?.maxExpiredDuration?.toInt() ?: 14,
                                            locale = currentLocale
                                        )

                                        Surface(
                                            shape = RoundedCornerShape(18.dp),
                                            color = cs.surface,
                                            border = BorderStroke(1.dp, cs.outlineVariant),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(18.dp))
                                                .combinedClickable(
                                                    onClick = { onIngredientClick(group.ingredientId) },
                                                    onLongClick = {
                                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        longPressedPantryGroup = group
                                                    }
                                                )
                                        ) {
                                            Row(
                                                Modifier.padding(12.dp),
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                RecipePhoto(
                                                    url = imgUrl,
                                                    modifier = Modifier
                                                        .size(54.dp)
                                                        .clip(RoundedCornerShape(14.dp)),
                                                    recipeFallback = false
                                                )
                                                Column(
                                                    Modifier.weight(1f),
                                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                                ) {
                                                    Row(
                                                        Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            text = ing?.ingredientName ?: "Ingredient #${group.ingredientId}",
                                                            fontWeight = FontWeight.ExtraBold,
                                                            style = MaterialTheme.typography.titleSmall,
                                                            color = cs.onSurface,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        Spacer(Modifier.width(6.dp))
                                                        SpPillBadge(text = fresh.label, bg = fresh.badgeBg, fg = fresh.badgeFg)
                                                    }

                                                    Text(
                                                        text = "${formatQty2(group.totalQuantity)} ${group.primaryUnit} · ${group.batches.size} ${if (group.batches.size == 1) "batch" else "batches"} · ${group.locations.firstOrNull() ?: "Pantry"}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = cs.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )

                                                    FreshnessProgressBar(ratio = fresh.ratio, barColor = fresh.barColor)
                                                }
                                                Icon(Icons.Default.ChevronRight, null, tint = cs.onSurfaceVariant)
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            if (filteredPantryBatches.isEmpty()) {
                                item {
                                    SpEmptyPantryCard(
                                        title = "No inventory batches found",
                                        subtitle = "Tap + to add ingredients to your Fridge, Freezer, or Pantry.",
                                        buttonLabel = "Add Inventory",
                                        onAction = onAddInventoryClick
                                    )
                                }
                            } else {
                                items(filteredPantryBatches, key = { it.id ?: it.hashCode().toLong() }) { batch ->
                                    val dismissState = rememberSwipeToDismissBoxState(
                                        confirmValueChange = { value ->
                                            if (value == SwipeToDismissBoxValue.EndToStart) {
                                                val ingId = batch.ingredientId ?: 0L
                                                val targetIng = ingredientMap[ingId] ?: Ingredient(
                                                    ingredientId = ingId,
                                                    ingredientName = "Ingredient #$ingId"
                                                )
                                                deleteConfirmBatch = targetIng to listOf(batch)
                                            }
                                            false
                                        }
                                    )
                                    SwipeToDismissBox(
                                        state = dismissState,
                                        enableDismissFromStartToEnd = false,
                                        backgroundContent = {
                                            val bgColor by animateColorAsState(
                                                if (dismissState.targetValue == SwipeToDismissBoxValue.EndToStart) palette.dangerBar
                                                else palette.dangerBg,
                                                label = "swipe_bg_batch"
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .clip(RoundedCornerShape(18.dp))
                                                    .background(bgColor)
                                                    .padding(horizontal = 20.dp),
                                                contentAlignment = Alignment.CenterEnd
                                            ) {
                                                Icon(Icons.Default.DeleteOutline, "Delete", tint = Color.White)
                                            }
                                        }
                                    ) {
                                        val ingId = batch.ingredientId ?: 0L
                                        val ing = ingredientMap[ingId]
                                        val imgUrl = ing?.localImagePath?.takeIf { File(it).exists() } ?: ing?.image.orEmpty()
                                        val fresh = computeFreshness(
                                            expiredDate = batch.expiredDate,
                                            palette = palette,
                                            neutralBg = cs.surfaceVariant,
                                            neutralFg = cs.onSurfaceVariant,
                                            neutralBar = cs.primaryContainer,
                                            now = now,
                                            typicalMaxDays = ing?.maxExpiredDuration?.toInt() ?: 14,
                                            locale = currentLocale
                                        )

                                        Surface(
                                            shape = RoundedCornerShape(18.dp),
                                            color = cs.surface,
                                            border = BorderStroke(1.dp, cs.outlineVariant),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(18.dp))
                                                .combinedClickable(
                                                    onClick = { if (ingId != 0L) onIngredientClick(ingId) },
                                                    onLongClick = {
                                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        longPressedPantryBatch = batch
                                                    }
                                                )
                                        ) {
                                            Row(
                                                Modifier.padding(12.dp),
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                RecipePhoto(
                                                    url = imgUrl,
                                                    modifier = Modifier
                                                        .size(54.dp)
                                                        .clip(RoundedCornerShape(14.dp)),
                                                    recipeFallback = false
                                                )
                                                Column(
                                                    Modifier.weight(1f),
                                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                                ) {
                                                    Row(
                                                        Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            text = ing?.ingredientName ?: "Ingredient #$ingId",
                                                            fontWeight = FontWeight.ExtraBold,
                                                            style = MaterialTheme.typography.titleSmall,
                                                            color = cs.onSurface,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        Spacer(Modifier.width(6.dp))
                                                        if ((batch.id ?: 0) < 0 && batch.sourceShoppingItemId != null) {
                                                            SpPillBadge("Pending sync", palette.warnBg, palette.warnFg)
                                                        } else {
                                                            SpPillBadge(text = fresh.label, bg = fresh.badgeBg, fg = fresh.badgeFg)
                                                        }
                                                    }

                                                    Text(
                                                        text = "${formatQty2(batch.quantity ?: 0.0)} ${batch.quantityUnit.orEmpty()} · ${batch.locationStorage?.takeIf(String::isNotBlank) ?: "Pantry"}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = cs.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )

                                                    FreshnessProgressBar(ratio = fresh.ratio, barColor = fresh.barColor)
                                                }
                                                Icon(Icons.Default.ChevronRight, null, tint = cs.onSurfaceVariant)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val hasActiveSnackbar = snackbarHostState.currentSnackbarData != null

            AnimatedVisibility(
                visible = !hasActiveSnackbar && !createdSuccessMessage.isNullOrBlank(),
                enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .zIndex(24f)
                    .padding(start = 16.dp, end = 16.dp, bottom = 148.dp)
                    .navigationBarsPadding()
            ) {
                SpBottomToastBanner(
                    message = createdSuccessMessage.orEmpty(),
                    palette = palette,
                    onDismiss = { createdSuccessMessage = null }
                )
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .zIndex(25f)
                    .padding(start = 16.dp, end = 16.dp, bottom = 148.dp)
                    .navigationBarsPadding()
            ) { data ->
                SpRecipeStyleSnackbar(data = data, palette = palette)
            }

            ContextAddButton(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .zIndex(20f)
                    .padding(end = 20.dp, bottom = if (hasActiveSnackbar) 220.dp else 148.dp)
                    .navigationBarsPadding(),
                onIngredient = {
                    knownIngredientIds = allIngredients.mapNotNull { it.ingredientId }.filter { it != 0L }.toSet()
                    pendingCreateIngredient = true
                    onCreateIngredientClick()
                },
                onPantry = onAddInventoryClick
            )
        }
    }

    if (editingBatch != null) {
        val target = editingBatch!!
        val ingId = target.ingredientId ?: 0L
        val ing = ingredientMap[ingId]
        val shelfLife = spFormatShelfLife(ing?.minExpiredDuration, ing?.maxExpiredDuration)
        val dateFormat = remember(currentLocale) { SimpleDateFormat("dd MMM yyyy", currentLocale) }
        val unitOptions = listOf("pcs", "g", "kg", "mL", "L")
        val locationOptions = listOf("Fridge", "Freezer", "Pantry")

        fun validateBatchExpiryDays(days: Int?): String? {
            if (days == null) return null
            if (days < 0) return "Duration cannot be less than 0 (< 0)."
            if (days > 3650) return "Duration cannot be greater than 3650 (> 3650)."
            return null
        }

        ModalBottomSheet(
            onDismissRequest = {
                editingBatch = null
                sheetErrorText = null
            },
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = cs.surface
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "Edit batch · ${ing?.ingredientName ?: "Ingredient #$ingId"}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = cs.onSurface
                )

                ing?.weight?.takeIf { it > 0.0 }?.let { w ->
                    val refUnit = ing.unit.orEmpty().ifBlank { "pcs" }
                    Text(
                        text = "Unit reference: 1 count/unit = ${formatQty2(w)} $refUnit",
                        style = MaterialTheme.typography.labelMedium,
                        color = cs.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (shelfLife != null) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = cs.surfaceVariant,
                        border = BorderStroke(1.dp, cs.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "Recommended shelf life: $shelfLife",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = cs.primary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ing?.minExpiredDuration?.toInt()?.takeIf { it > 0 }?.let { minD ->
                                    AssistChip(
                                        onClick = {
                                            sheetExpiryDaysText = minD.toString()
                                            val c = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, minD) }
                                            sheetExpiryMillis = endOfDayMillis(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH))
                                            sheetErrorText = validateBatchExpiryDays(minD)
                                        },
                                        label = { Text("Min (${minD}d)", fontWeight = FontWeight.Bold) }
                                    )
                                }
                                ing?.maxExpiredDuration?.toInt()?.takeIf { it > 0 }?.let { maxD ->
                                    AssistChip(
                                        onClick = {
                                            sheetExpiryDaysText = maxD.toString()
                                            val c = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, maxD) }
                                            sheetExpiryMillis = endOfDayMillis(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH))
                                            sheetErrorText = validateBatchExpiryDays(maxD)
                                        },
                                        label = { Text("Max (${maxD}d)", fontWeight = FontWeight.Bold) }
                                    )
                                }
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = sheetQty,
                        onValueChange = {
                            sheetQty = it.take(12)
                            sheetErrorText = null
                        },
                        label = { Text("Quantity *") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    )
                    ExposedDropdownMenuBox(
                        expanded = unitMenuExpanded,
                        onExpandedChange = { unitMenuExpanded = !unitMenuExpanded },
                        modifier = Modifier.weight(1f)
                    ) {
                        OutlinedTextField(
                            value = sheetUnit,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Unit") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(unitMenuExpanded) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = unitMenuExpanded,
                            onDismissRequest = { unitMenuExpanded = false }
                        ) {
                            unitOptions.forEach { opt ->
                                DropdownMenuItem(
                                    text = { Text(opt) },
                                    onClick = {
                                        val converted = UnitConversionHelper.convert(
                                            amount = sheetQty.trim().toDoubleOrNull() ?: 0.0,
                                            fromUnit = sheetUnit,
                                            toUnit = opt,
                                            unitWeight = ing?.weight,
                                            unitWeightUnit = ing?.unit
                                        )
                                        if (converted != null && converted.isFinite() && converted > 0.0) {
                                            sheetQty = formatQty2(converted)
                                        }
                                        sheetUnit = opt
                                        unitMenuExpanded = false
                                        sheetErrorText = null
                                    }
                                )
                            }
                        }
                    }
                }

                Text(
                    "Storage location",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = cs.onSurface
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    locationOptions.forEach { spot ->
                        val selected = sheetLocation.equals(spot, ignoreCase = true)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) palette.accentChipBg else cs.surfaceVariant,
                            border = BorderStroke(1.dp, if (selected) cs.primary else cs.outlineVariant),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    sheetLocation = spot
                                    val d = sheetExpiryDaysText.toIntOrNull()
                                    sheetErrorText = if (d != null) validateBatchExpiryDays(d) else null
                                }
                        ) {
                            Box(Modifier.padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    spot,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected) palette.accentChipFg else cs.onSurface
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = sheetExpiryDaysText,
                    onValueChange = { input ->
                        val hasMinus = input.trimStart().startsWith("-")
                        val digits = input.filter { it.isDigit() }.take(5)
                        sheetExpiryDaysText = if (hasMinus) "-$digits" else digits
                        if (hasMinus) {
                            sheetExpiryMillis = 0L
                            sheetErrorText = "Duration cannot be less than 0 (< 0)."
                        } else if (digits.isBlank()) {
                            sheetExpiryMillis = 0L
                            sheetErrorText = null
                        } else {
                            val d = digits.toIntOrNull()
                            val err = validateBatchExpiryDays(d)
                            sheetErrorText = err
                            if (d != null && err == null) {
                                val c = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, d) }
                                sheetExpiryMillis = endOfDayMillis(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH))
                            }
                        }
                    },
                    label = { Text("Expires in (days)") },
                    supportingText = {
                        Text(
                            if (sheetExpiryMillis > 0L) "Expiry date: ${dateFormat.format(Date(sheetExpiryMillis))}"
                            else "Enter 0–3650 days or tap calendar icon"
                        )
                    },
                    trailingIcon = {
                        IconButton(onClick = {
                            val todayStart = startOfTodayMillis()
                            val cal = Calendar.getInstance().apply {
                                if (sheetExpiryMillis >= todayStart) timeInMillis = sheetExpiryMillis
                            }
                            val dialog = DatePickerDialog(
                                context,
                                { _, y, m, d ->
                                    val pickedEnd = endOfDayMillis(y, m, d)
                                    if (pickedEnd < startOfTodayMillis()) {
                                        sheetErrorText = "Duration cannot be less than 0 (< 0)."
                                    } else {
                                        val diffMs = (pickedEnd - System.currentTimeMillis()).coerceAtLeast(0L)
                                        val diffDays = TimeUnit.MILLISECONDS.toDays(diffMs).coerceAtLeast(0L).toInt()
                                        val err = validateBatchExpiryDays(diffDays)
                                        sheetErrorText = err
                                        if (err == null) {
                                            sheetExpiryMillis = pickedEnd
                                            sheetExpiryDaysText = diffDays.toString()
                                        }
                                    }
                                },
                                cal.get(Calendar.YEAR),
                                cal.get(Calendar.MONTH),
                                cal.get(Calendar.DAY_OF_MONTH)
                            )
                            dialog.datePicker.minDate = todayStart
                            dialog.show()
                        }) {
                            Icon(Icons.Default.Event, "Pick expiry date", tint = cs.primary)
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                sheetErrorText?.let { errMsg ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = palette.dangerBg,
                        border = BorderStroke(1.dp, palette.dangerFg.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.ErrorOutline, null, tint = palette.dangerFg, modifier = Modifier.size(18.dp))
                            Text(
                                text = errMsg,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.dangerFg
                            )
                        }
                    }
                }

                SpPrimaryGradientButton(
                    text = "Save Changes",
                    icon = Icons.Default.Check,
                    onClick = {
                        val daysVal = sheetExpiryDaysText.trim().toIntOrNull()
                        if (sheetExpiryDaysText.trim().startsWith("-") || (daysVal != null && daysVal < 0)) {
                            val msg = "Duration cannot be less than 0 (< 0). Cannot add."
                            sheetErrorText = msg
                            coroutineScope.launch { snackbarHostState.showSnackbar(msg) }
                            return@SpPrimaryGradientButton
                        }
                        if (daysVal != null && daysVal > 3650) {
                            val msg = "Duration cannot be greater than 3650 (> 3650). Cannot add."
                            sheetErrorText = msg
                            coroutineScope.launch { snackbarHostState.showSnackbar(msg) }
                            return@SpPrimaryGradientButton
                        }

                        val resolvedUnit = sheetUnit.ifBlank { "pcs" }
                        val targetName = ing?.ingredientName?.takeIf(String::isNotBlank)
                            ?: "Ingredient #${target.ingredientId ?: 0L}"
                        val check = CommunityAlignedIngredientValidator.validate(
                            rawName = targetName,
                            rawQuantity = sheetQty,
                            resolvedUnit,
                            rawDescription = "",
                            allowZero = false
                        )
                        val qty: Double? = (check.quantityText.ifBlank { sheetQty })
                            .trim()
                            .toDoubleOrNull()
                        if (!check.isValid || check.quantityError != null || qty == null || !qty.isFinite() || qty <= INVENTORY_DONE_EPSILON) {
                            sheetErrorText = check.quantityError ?: "Enter a valid quantity greater than 0."
                            return@SpPrimaryGradientButton
                        }
                        if (sheetExpiryMillis > 0L && sheetExpiryMillis < startOfTodayMillis()) {
                            sheetErrorText = "Duration cannot be less than 0 (< 0)."
                            return@SpPrimaryGradientButton
                        }

                        val resolvedLocation = sheetLocation.ifBlank { "Pantry" }
                        val updatedBatch = target.copy(
                            quantity = qty,
                            quantityUnit = resolvedUnit,
                            locationStorage = resolvedLocation,
                            expiredDate = sheetExpiryMillis
                        )
                        editingBatch = null
                        sheetErrorText = null

                        if (onUpdateBatch != null) {
                            onUpdateBatch(updatedBatch)
                        } else {
                            vm.updateAndMergeInventoryBatch(
                                batch = target,
                                newQuantity = qty,
                                newUnit = resolvedUnit,
                                newLocation = resolvedLocation,
                                newExpiredDate = sheetExpiryMillis
                            ) { msg, ok ->
                                createdSuccessMessage = msg
                                if (!ok) sheetErrorText = msg
                            }
                        }
                    }
                )
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    longPressedPantryGroup?.let { group ->
        ModalBottomSheet(
            onDismissRequest = { longPressedPantryGroup = null },
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = cs.surface
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    group.ingredient?.ingredientName ?: "Ingredient #${group.ingredientId}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = cs.onSurface
                )
                Text(
                    "${formatQty2(group.totalQuantity)} ${group.primaryUnit} · ${group.batches.size} batch(es)",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = {
                        longPressedPantryGroup = null
                        onIngredientClick(group.ingredientId)
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, cs.outlineVariant)
                ) {
                    Icon(Icons.Default.Info, null, tint = cs.primary)
                    Spacer(Modifier.width(8.dp))
                    Text("View Details & Manage Batches", color = cs.onSurface, fontWeight = FontWeight.Bold)
                }
                SpPrimaryGradientButton(
                    text = "Share & Export",
                    icon = Icons.Default.Share,
                    onClick = {
                        val ing = group.ingredient ?: Ingredient(
                            ingredientId = group.ingredientId,
                            ingredientName = "Ingredient #${group.ingredientId}"
                        )
                        longPressedPantryGroup = null
                        exportTarget = ing to group.batches
                    }
                )
                OutlinedButton(
                    onClick = {
                        val targetIng = group.ingredient ?: Ingredient(
                            ingredientId = group.ingredientId,
                            ingredientName = "Ingredient #${group.ingredientId}"
                        )
                        longPressedPantryGroup = null
                        deleteConfirmBatch = targetIng to group.batches
                    },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.dangerFg),
                    border = BorderStroke(1.dp, palette.dangerBg),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.DeleteOutline, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Remove All Stock", fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    longPressedPantryBatch?.let { batch ->
        val ingId = batch.ingredientId ?: 0L
        val ing = ingredientMap[ingId]
        val pendingTransfer = (batch.id ?: 0) < 0 && batch.sourceShoppingItemId != null
        val batchLocation = batch.locationStorage?.takeIf(String::isNotBlank) ?: "Pantry"
        ModalBottomSheet(
            onDismissRequest = { longPressedPantryBatch = null },
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = cs.surface
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    ing?.ingredientName ?: "Ingredient #$ingId",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = cs.onSurface
                )
                Text(
                    "${formatQty2(batch.quantity ?: 0.0)} ${batch.quantityUnit.orEmpty()} · $batchLocation",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = {
                        longPressedPantryBatch = null
                        if (ingId != 0L) onIngredientClick(ingId)
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, cs.outlineVariant)
                ) {
                    Icon(Icons.Default.Info, null, tint = cs.primary)
                    Spacer(Modifier.width(8.dp))
                    Text("View Ingredient Details", color = cs.onSurface, fontWeight = FontWeight.Bold)
                }
                if (pendingTransfer) Text(
                    "Sync this batch before editing or removing it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant
                )
                OutlinedButton(
                    enabled = !pendingTransfer,
                    onClick = {
                        longPressedPantryBatch = null
                        editingBatch = batch
                        sheetErrorText = null
                        sheetQty = formatQty2(batch.quantity ?: 0.0)
                        sheetUnit = batch.quantityUnit.orEmpty().ifBlank { ing?.unit.orEmpty().ifBlank { "pcs" } }
                        sheetLocation = batch.locationStorage.orEmpty().ifBlank { "Fridge" }
                        val todayStart = startOfTodayMillis()
                        val validExpiry = if (batch.expiredDate >= todayStart) batch.expiredDate else 0L
                        sheetExpiryMillis = validExpiry
                        val remDays = if (validExpiry > 0L) {
                            TimeUnit.MILLISECONDS.toDays((validExpiry - System.currentTimeMillis()).coerceAtLeast(0L))
                        } else {
                            null
                        }
                        sheetExpiryDaysText = remDays?.toString().orEmpty()
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, cs.outlineVariant)
                ) {
                    Icon(Icons.Default.Edit, null, tint = cs.primary)
                    Spacer(Modifier.width(8.dp))
                    Text("Edit Ingredient", color = cs.onSurface, fontWeight = FontWeight.Bold)
                }
                SpPrimaryGradientButton(
                    text = "Share & Export",
                    icon = Icons.Default.Share,
                    onClick = {
                        val targetIng = ing ?: Ingredient(
                            ingredientId = ingId,
                            ingredientName = "Ingredient #$ingId"
                        )
                        longPressedPantryBatch = null
                        exportTarget = targetIng to listOf(batch)
                    }
                )
                OutlinedButton(
                    enabled = !pendingTransfer,
                    onClick = {
                        val targetIng = ing ?: Ingredient(
                            ingredientId = ingId,
                            ingredientName = "Ingredient #$ingId"
                        )
                        longPressedPantryBatch = null
                        deleteConfirmBatch = targetIng to listOf(batch)
                    },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.dangerFg),
                    border = BorderStroke(1.dp, palette.dangerBg),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.DeleteOutline, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Remove Batch", fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    exportTarget?.let { (ing, itemBatches) ->
        IngredientExportMenu(ingredient = ing, batches = itemBatches, onDismiss = { exportTarget = null })
    }

    deleteConfirmBatch?.let { (ing, itemBatches) ->
        val ingName = ing.ingredientName.takeIf(String::isNotBlank) ?: "this item"
        val isSingle = itemBatches.size == 1
        val hasPendingTransfer = itemBatches.any { (it.id ?: 0) < 0 && it.sourceShoppingItemId != null }
        val qtySummary = itemBatches
            .groupBy { it.quantityUnit.orEmpty().trim() }
            .entries
            .joinToString(" + ") { (unit, list) ->
                val sum = list.sumOf { it.quantity ?: 0.0 }
                "${formatQty2(sum)}${if (unit.isNotBlank()) " $unit" else ""}"
            }

        AlertDialog(
            onDismissRequest = { deleteConfirmBatch = null },
            title = {
                Text(
                    text = if (isSingle) "Remove batch from inventory?" else "Remove all batches of $ingName?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (hasPendingTransfer) {
                        "Sync the pending Pantry batch before removing it."
                    } else if (isSingle) {
                        "Remove $qtySummary of \"$ingName\"? You can undo right after removing."
                    } else {
                        "This will remove all ${itemBatches.size} batches ($qtySummary) of \"$ingName\" from your inventory. You can undo right after removing."
                    }
                )
            },
            confirmButton = {
                TextButton(enabled = !hasPendingTransfer, onClick = {
                    val removedBatches = itemBatches.toList()
                    deleteConfirmBatch = null
                    removedBatches.mapNotNull { it.id }.forEach { vm.deleteInventoryItem(it) }

                    val msg = if (isSingle) {
                        "Removed \"$ingName\""
                    } else {
                        "Removed ${removedBatches.size} batches of \"$ingName\""
                    }
                    coroutineScope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        val action = snackbarHostState.showSnackbar(
                            message = msg,
                            actionLabel = "Undo",
                            duration = SnackbarDuration.Long
                        )
                        if (action == SnackbarResult.ActionPerformed) {
                            removedBatches.forEach { batch ->
                                val targetIngId = batch.ingredientId ?: return@forEach
                                vm.addOrMergeInventoryBatch(
                                    ingredientId = targetIngId,
                                    quantity = batch.quantity ?: 1.0,
                                    unit = batch.quantityUnit.orEmpty().ifBlank { "pcs" },
                                    location = batch.locationStorage.orEmpty().ifBlank { "Pantry" },
                                    expiredDate = batch.expiredDate,
                                    onResult = { _, _ -> }
                                )
                            }
                        }
                    }
                }) {
                    Text(
                        text = if (isSingle) "Remove" else "Remove All",
                        color = palette.dangerFg,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmBatch = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SpEmptyPantryCard(
    title: String,
    subtitle: String,
    buttonLabel: String,
    onAction: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = cs.surfaceVariant,
        border = BorderStroke(1.dp, cs.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(cs.surface),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Kitchen, null, tint = cs.primary, modifier = Modifier.size(26.dp))
            }
            Text(title, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            SpPrimaryGradientButton(text = buttonLabel, onClick = onAction, modifier = Modifier.widthIn(max = 200.dp))
        }
    }
}