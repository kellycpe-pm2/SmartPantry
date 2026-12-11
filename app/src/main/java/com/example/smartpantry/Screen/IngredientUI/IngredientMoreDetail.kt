package com.example.smartpantry.Screen.IngredientUI

import android.app.DatePickerDialog
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Kitchen
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.smartpantry.Screen.CommunityScreen.RecipePhoto
import com.example.smartpantry.Screen.CommunityScreen.SmartPantrySectionHeader
import com.example.smartpantry.core.UnitConversionHelper
import com.example.smartpantry.core.convertQuantityWithUnitWeight
import com.example.smartpantry.Screen.FoodLog.FoodLogRepository
import com.example.smartpantry.model.IngredientUser
import com.example.smartpantry.model.Recipe
import com.example.smartpantry.storage.remote.supabase
import com.example.smartpantry.viewmodel.IngredientUserViewModel
import com.example.smartpantry.viewmodel.IngredientViewModel
import com.example.smartpantry.viewmodel.recipe_vm
import io.github.jan.supabase.auth.auth
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs

private const val DONE_QTY_EPSILON = 1e-4

private fun formatQty2(value: Double): String {
    val clean = if (!value.isFinite() || abs(value) < DONE_QTY_EPSILON) 0.0 else value
    return String.format(Locale.getDefault(), "%.2f", clean)
}

private fun spCalendarDayKey(ts: Long): String {
    if (ts <= 0L) return "NO_EXPIRY"
    val cal = Calendar.getInstance().apply { timeInMillis = ts }
    return "${cal.get(Calendar.YEAR)}-${cal.get(Calendar.DAY_OF_YEAR)}"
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

private fun convertQuantityValue(value: Double, fromUnit: String, toUnit: String): Double? {
    val f = fromUnit.trim()
    val t = toUnit.trim()
    if (f.equals(t, ignoreCase = true)) return value
    return when {
        f.equals("g", ignoreCase = true) && t.equals("kg", ignoreCase = true) -> value / 1000.0
        f.equals("kg", ignoreCase = true) && t.equals("g", ignoreCase = true) -> value * 1000.0
        f.equals("mL", ignoreCase = true) && t.equals("L", ignoreCase = true) -> value / 1000.0
        f.equals("L", ignoreCase = true) && t.equals("mL", ignoreCase = true) -> value * 1000.0
        else -> null
    }
}

private fun convertDetailBatchQuantity(
    currentText: String,
    fromUnit: String,
    toUnit: String
): String {
    val cleanFrom = fromUnit.trim()
    val cleanTo = toUnit.trim()
    if (cleanFrom.isBlank() || cleanTo.isBlank() || cleanFrom.equals(cleanTo, ignoreCase = true)) {
        return currentText
    }
    val value = currentText.trim().toDoubleOrNull() ?: return currentText
    if (!value.isFinite() || value <= 0.0) return currentText
    val converted = convertQuantityValue(value, cleanFrom, cleanTo) ?: value
    return formatQty2(converted)
}

private data class SpBatchGroup(
    val representative: IngredientUser,
    val memberIds: List<Long>,
    val totalQuantity: Double
)

@RequiresApi(Build.VERSION_CODES.HONEYCOMB)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IngredientDetailScreen(
    ingredientId: Long,
    onBackClick: () -> Unit,
    onEditClick: () -> Unit,
    onAddInventoryClick: (Long) -> Unit = {},
    onRecipeClick: (Long) -> Unit = {},
    ingredientVm: IngredientViewModel = viewModel(),
    inventoryVm: IngredientUserViewModel = viewModel(),
    recipeVm: recipe_vm = viewModel()
) {
    val cs = MaterialTheme.colorScheme
    val palette = spSemanticPalette()

    val ingredients by ingredientVm.ingredients.collectAsState()
    val inventory by inventoryVm.inventory.collectAsState()
    val recipes by recipeVm.recipes.collectAsState()
    val context = LocalContext.current
    val currentLocale = LocalLocale.current.platformLocale
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    var useSheetBatch by remember { mutableStateOf<IngredientUser?>(null) }
    var useAmountInput by remember { mutableStateOf("") }
    var useSelectedUnit by remember { mutableStateOf("") }
    var useUnitMenuExpanded by remember { mutableStateOf(false) }
    var useErrorText by remember { mutableStateOf<String?>(null) }

    var showAllBatches by rememberSaveable(ingredientId) { mutableStateOf(false) }
    var showAllRecipes by rememberSaveable(ingredientId) { mutableStateOf(false) }

    var feedbackBanner by remember { mutableStateOf<String?>(null) }
    var feedbackIsError by remember { mutableStateOf(false) }

    val ingredient = remember(ingredients, ingredientId) {
        ingredients.firstOrNull { it.ingredientId == ingredientId }
    }

    val currentUserId = remember { supabase.auth.currentUserOrNull()?.id }
    val isOwner = ingredient != null && !currentUserId.isNullOrBlank() && ingredient.userId == currentUserId

    LaunchedEffect(inventory, ingredientId, ingredient?.ingredientName) {
        val todayStart = startOfTodayMillis()
        val expiredItems = inventory.filter { item ->
            item.ingredientId == ingredientId &&
                    (item.quantity ?: 0.0) > DONE_QTY_EPSILON &&
                    item.expiredDate > 0L &&
                    item.expiredDate < todayStart
        }
        if (expiredItems.isNotEmpty() && ingredient != null) {
            val ok = runCatching { FoodLogRepository.syncExpired() }.isSuccess
            if (ok) {
                expiredItems.mapNotNull { it.id }.forEach { inventoryVm.deleteInventoryItem(it) }
                feedbackBanner = "Auto-removed ${expiredItems.size} expired batch(es) and logged to food waste."
                feedbackIsError = false
            }
        }
    }

    val groupedBatches = remember(inventory, ingredientId) {
        val todayStart = startOfTodayMillis()
        inventory
            .filter { item ->
                item.ingredientId == ingredientId &&
                        (item.quantity ?: 0.0) > DONE_QTY_EPSILON &&
                        !(item.expiredDate > 0L && item.expiredDate < todayStart)
            }
            .groupBy { batch ->
                "${batch.locationStorage.orEmpty().trim().lowercase()}|${spCalendarDayKey(batch.expiredDate)}|${batch.quantityUnit.orEmpty().trim().lowercase()}"
            }
            .values
            .map { group ->
                val primary = group.first()
                val rawSum = group.sumOf { it.quantity ?: 0.0 }
                val combinedQty = if (rawSum <= DONE_QTY_EPSILON) 0.0 else rawSum
                SpBatchGroup(
                    representative = primary.copy(quantity = combinedQty),
                    memberIds = group.mapNotNull { it.id },
                    totalQuantity = combinedQty
                )
            }
            .filter { it.totalQuantity > DONE_QTY_EPSILON }
            .sortedBy { if (it.representative.expiredDate > 0L) it.representative.expiredDate else Long.MAX_VALUE }
    }

    val deduplicatedBatches = remember(groupedBatches) { groupedBatches.map { it.representative } }

    val relatedRecipes by produceState<List<Recipe>>(initialValue = emptyList(), recipes, ingredientId) {
        value = recipes.filter { recipe ->
            val rId = recipe.recipeId ?: return@filter false
            recipeVm.getIngredientsForRecipeOnce(rId).any { it.ingredientId == ingredientId }
        }
    }

    var showExportMenu by remember { mutableStateOf(false) }
    var showAddSheet by remember { mutableStateOf(false) }
    var editingBatch by remember { mutableStateOf<IngredientUser?>(null) }
    var deleteDialogGroup by remember { mutableStateOf<SpBatchGroup?>(null) }

    var sheetQty: String? by remember { mutableStateOf("") }
    var sheetUnit by remember { mutableStateOf("pcs") }
    var sheetLocation by remember { mutableStateOf("Fridge") }
    var sheetExpiryDaysText by remember { mutableStateOf("") }
    var sheetExpiryMillis by remember { mutableStateOf(0L) }
    var sheetErrorText by remember { mutableStateOf<String?>(null) }
    var unitMenuExpanded by remember { mutableStateOf(false) }

    val now = System.currentTimeMillis()
    val rawTotalStock = deduplicatedBatches.sumOf { it.quantity ?: 0.0 }
    val totalStock = if (rawTotalStock <= DONE_QTY_EPSILON) 0.0 else rawTotalStock
    val primaryUnit = deduplicatedBatches.firstOrNull()?.quantityUnit ?: ingredient?.unit.orEmpty().ifBlank { "pcs" }

    Scaffold(
        containerColor = cs.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            SmartPantrySectionHeader(
                title = "Ingredient details",
                onBack = onBackClick,
                showBack = true,
                action = {
                    if (ingredient != null) {
                        Row {
                            IconButton(onClick = { showExportMenu = true }) {
                                Icon(Icons.Outlined.Share, "Share & export", tint = cs.primary)
                            }
                            if (isOwner) {
                                IconButton(onClick = onEditClick) {
                                    Icon(Icons.Default.Edit, "Edit ingredient", tint = cs.primary)
                                }
                            }
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        if (ingredient == null) {
            Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = cs.primary)
            }
            return@Scaffold
        }

        val imgUrl = ingredient.localImagePath?.takeIf { File(it).exists() } ?: ingredient.image.orEmpty()
        val shelfLife = spFormatShelfLife(ingredient.minExpiredDuration, ingredient.maxExpiredDuration)

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(cs.background)
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 36.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            feedbackBanner?.let { msg ->
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (feedbackIsError) palette.dangerBg else palette.successBg
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                msg,
                                Modifier.weight(1f),
                                color = if (feedbackIsError) palette.dangerFg else palette.successFg,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold
                            )
                            IconButton(onClick = { feedbackBanner = null }, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Default.Close, "Dismiss", Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RecipePhoto(
                        url = imgUrl,
                        modifier = Modifier
                            .size(width = 112.dp, height = 98.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .border(1.dp, cs.outlineVariant, RoundedCornerShape(20.dp)),
                        recipeFallback = false
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Catalogue (Ingredient)",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = cs.onSurfaceVariant
                        )
                        Text(
                            text = ingredient.ingredientName,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = cs.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ingredient.category?.takeIf { it.isNotBlank() }?.let {
                                SpPillBadge(text = it, bg = cs.surfaceVariant, fg = cs.primary)
                            }
                            SpPillBadge(
                                text = if (!isOwner) "Community" else if (ingredient.isPublish == true) "Public" else "Private",
                                bg = if (ingredient.isPublish == true) palette.successBg else palette.warnBg,
                                fg = if (ingredient.isPublish == true) palette.successFg else palette.warnFg
                            )
                        }
                    }
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = cs.surfaceVariant,
                    border = BorderStroke(1.dp, cs.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 14.dp, horizontal = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Total Stock", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                            Text(
                                "${formatQty2(totalStock)} $primaryUnit",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = cs.primary
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Batches", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                            Text(
                                "${groupedBatches.size}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = cs.onSurface
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Shelf Life", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                            Text(
                                shelfLife ?: "—",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = cs.onSurface
                            )
                        }
                    }
                }
            }

            if (!ingredient.description.isNullOrBlank()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = cs.surfaceVariant,
                        border = BorderStroke(1.dp, cs.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(cs.surface),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Kitchen, null, tint = cs.primary, modifier = Modifier.size(18.dp))
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text("Storage notes & Description", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold, color = cs.onSurface)
                                Text(ingredient.description, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    "My inventory (${groupedBatches.size} ${if (groupedBatches.size == 1) "batch" else "batches"})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = cs.onSurface
                )
            }

            if (groupedBatches.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = cs.surfaceVariant,
                        border = BorderStroke(1.dp, cs.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "All batches used up! Tap \"+ Add batch\" below when restocked.",
                            modifier = Modifier.padding(18.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                }
            } else {
                val visibleBatches = if (showAllBatches) groupedBatches else groupedBatches.take(3)
                items(
                    items = visibleBatches.withIndex().toList(),
                    key = { indexed: IndexedValue<SpBatchGroup> ->
                        (indexed.value.representative.id ?: (-1L - indexed.index.toLong())) as Any
                    }
                ) { (idx, group) ->
                    val batch = group.representative
                    val batchUnitLabel = batch.quantityUnit.orEmpty().ifBlank { primaryUnit }
                    val formattedBatchQty = formatQty2(batch.quantity ?: 0.0)
                    val fresh = computeFreshness(
                        expiredDate = batch.expiredDate,
                        palette = palette,
                        neutralBg = cs.surfaceVariant,
                        neutralFg = cs.onSurfaceVariant,
                        neutralBar = cs.primaryContainer,
                        now = now,
                        typicalMaxDays = ingredient.maxExpiredDuration?.toInt() ?: 14,
                        locale = currentLocale
                    )
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = cs.surface,
                        border = BorderStroke(1.dp, cs.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(cs.surfaceVariant),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            "#${idx + 1}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = cs.primary
                                        )
                                    }
                                    Column {
                                        Text(
                                            "Batch ${idx + 1} · $formattedBatchQty $batchUnitLabel",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = cs.onSurface
                                        )
                                        Text(
                                            batch.locationStorage ?: "Pantry",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cs.onSurfaceVariant
                                        )
                                    }
                                }
                                SpPillBadge(text = fresh.label, bg = fresh.badgeBg, fg = fresh.badgeFg)
                            }

                            FreshnessProgressBar(ratio = fresh.ratio, barColor = fresh.barColor)

                            HorizontalDivider(color = cs.outlineVariant)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = cs.surfaceVariant,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            useSheetBatch = batch
                                            useAmountInput = ""
                                            useSelectedUnit = batchUnitLabel
                                            useErrorText = null
                                        }
                                ) {
                                    Box(Modifier.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                                        Text(
                                            "Consume / Use",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = cs.primary
                                        )
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = cs.surface,
                                    border = BorderStroke(1.dp, cs.outlineVariant),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            editingBatch = batch
                                            sheetErrorText = null
                                            sheetQty = formattedBatchQty
                                            sheetUnit = batchUnitLabel
                                            sheetLocation = batch.locationStorage.orEmpty().ifBlank { "Fridge" }
                                            val todayStart = startOfTodayMillis()
                                            val validExpiry = if (batch.expiredDate >= todayStart) batch.expiredDate else 0L
                                            sheetExpiryMillis = validExpiry
                                            val rem = if (validExpiry > 0L) {
                                                TimeUnit.MILLISECONDS.toDays(validExpiry - now).coerceAtLeast(0L)
                                            } else null
                                            sheetExpiryDaysText = rem?.toString().orEmpty()
                                        }
                                ) {
                                    Text(
                                        "Edit",
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = cs.onSurface
                                    )
                                }
                                IconButton(
                                    onClick = { deleteDialogGroup = group },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Default.DeleteOutline, "Delete", tint = palette.dangerFg, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }

                if (groupedBatches.size > 3) {
                    item {
                        OutlinedButton(
                            onClick = { showAllBatches = !showAllBatches },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, cs.outlineVariant)
                        ) {
                            Icon(
                                imageVector = if (showAllBatches) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = null,
                                tint = cs.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (showAllBatches) "Show less" else "View more (${groupedBatches.size - 3} more)",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = cs.primary
                            )
                        }
                    }
                }
            }

            item {
                SpPrimaryGradientButton(
                    text = "Add batch",
                    icon = Icons.Default.Add,
                    onClick = {
                        editingBatch = null
                        sheetErrorText = null
                        sheetQty = ""
                        sheetUnit = ingredient.unit?.ifBlank { "pcs" } ?: primaryUnit
                        sheetLocation = "Fridge"
                        val defaultDays = (ingredient.maxExpiredDuration ?: ingredient.minExpiredDuration)?.toInt()?.coerceAtLeast(0) ?: 7
                        sheetExpiryDaysText = defaultDays.toString()
                        val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, defaultDays) }
                        sheetExpiryMillis = endOfDayMillis(
                            cal.get(Calendar.YEAR),
                            cal.get(Calendar.MONTH),
                            cal.get(Calendar.DAY_OF_MONTH)
                        )
                        showAddSheet = true
                    }
                )
            }

            if (relatedRecipes.isNotEmpty()) {
                item {
                    Text(
                        "Recipes using ${ingredient.ingredientName} (${relatedRecipes.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = cs.onSurface
                    )
                }
                val visibleRecipes = if (showAllRecipes) relatedRecipes else relatedRecipes.take(3)
                items(visibleRecipes, key = { it.recipeId ?: it.hashCode().toLong() }) { recipe ->
                    val rId = recipe.recipeId ?: 0L
                    val rImg = recipe.localRecipeImage?.takeIf { File(it).exists() } ?: recipe.recipeImage.orEmpty()
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = cs.surface,
                        border = BorderStroke(1.dp, cs.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { if (rId > 0) onRecipeClick(rId) }
                    ) {
                        Row(
                            Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RecipePhoto(url = rImg, modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)))
                            Column(Modifier.weight(1f)) {
                                Text(recipe.recipeName, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.bodyMedium, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                recipe.recipeCategory?.takeIf { it.isNotBlank() }?.let {
                                    Text(it, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                                }
                            }
                            Icon(Icons.Default.ChevronRight, null, tint = cs.onSurfaceVariant)
                        }
                    }
                }

                if (relatedRecipes.size > 3) {
                    item {
                        OutlinedButton(
                            onClick = { showAllRecipes = !showAllRecipes },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, cs.outlineVariant)
                        ) {
                            Icon(
                                imageVector = if (showAllRecipes) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = null,
                                tint = cs.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (showAllRecipes) "Show less" else "View more (${relatedRecipes.size - 3} more)",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = cs.primary
                            )
                        }
                    }
                }
            }
        }

        val isSheetOpen = showAddSheet || editingBatch != null
        if (isSheetOpen) {
            val isEditing = editingBatch != null
            val dateFormat = remember { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()) }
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
                    showAddSheet = false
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
                        if (isEditing) "Edit batch · ${ingredient.ingredientName}" else "Add batch · ${ingredient.ingredientName}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = cs.onSurface
                    )

                    ingredient.weight?.takeIf { it > 0.0 }?.let { w ->
                        val refUnit = ingredient.unit.orEmpty().ifBlank { "pcs" }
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
                                Text("Recommended shelf life: $shelfLife", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = cs.primary)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ingredient.minExpiredDuration?.toInt()?.takeIf { it > 0 }?.let { minD ->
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
                                    ingredient.maxExpiredDuration?.toInt()?.takeIf { it > 0 }?.let { maxD ->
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
                            value = sheetQty.orEmpty(),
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
                                modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                            )
                            ExposedDropdownMenu(expanded = unitMenuExpanded, onDismissRequest = { unitMenuExpanded = false }) {
                                unitOptions.forEach { opt ->
                                    DropdownMenuItem(
                                        text = { Text(opt) },
                                        onClick = {
                                            sheetQty = convertQuantityWithUnitWeight(
                                                currentText = sheetQty.orEmpty(),
                                                fromUnit = sheetUnit,
                                                toUnit = opt,
                                                unitQuantity = ingredient.weight,
                                                unitQuantityUnit = ingredient.unit
                                            )
                                            sheetUnit = opt
                                            unitMenuExpanded = false
                                            sheetErrorText = null
                                        }
                                    )
                                }
                            }
                        }
                    }

                    val parsedSheetQty = sheetQty?.trim()?.toDoubleOrNull()
                    val equivalents = remember(sheetQty, sheetUnit, ingredient.weight, ingredient.unit) {
                        if (parsedSheetQty == null || !parsedSheetQty.isFinite() || parsedSheetQty <= 0.0) {
                            emptyList()
                        } else {
                            unitOptions
                                .filterNot { it.equals(sheetUnit, ignoreCase = true) }
                                .mapNotNull { target ->
                                    val converted = convertQuantityWithUnitWeight(
                                        currentText = sheetQty.orEmpty(),
                                        fromUnit = sheetUnit,
                                        toUnit = target,
                                        unitQuantity = ingredient.weight,
                                        unitQuantityUnit = ingredient.unit
                                    )
                                    val numeric = converted?.toDoubleOrNull()
                                    if (numeric != null && numeric.isFinite() && numeric > 0.0) {
                                        "${formatQty2(numeric)} $target"
                                    } else {
                                        null
                                    }
                                }
                                .distinct()
                                .take(3)
                        }
                    }

                    if (equivalents.isNotEmpty() && parsedSheetQty != null) {
                        Text(
                            text = "${formatQty2(parsedSheetQty)} $sheetUnit ≈ ${equivalents.joinToString(" · ")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Text("Storage location", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = cs.onSurface)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        locationOptions.forEach { spot ->
                            val selected = sheetLocation.equals(spot, ignoreCase = true)
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) palette.accentChipBg else cs.surfaceVariant,
                                border = BorderStroke(1.dp, if (selected) cs.primary else cs.outlineVariant),
                                modifier = Modifier.weight(1f).clickable {
                                    sheetLocation = spot
                                    val d = sheetExpiryDaysText.toIntOrNull()
                                    sheetErrorText = if (d != null) validateBatchExpiryDays(d) else null
                                }
                            ) {
                                Box(Modifier.padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                                    Text(spot, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = if (selected) palette.accentChipFg else cs.onSurface)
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
                            Text(if (sheetExpiryMillis > 0L) "Expiry date: ${dateFormat.format(Date(sheetExpiryMillis))}" else "Enter 0–3650 days or tap calendar icon")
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
                                    cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)
                                )
                                dialog.datePicker.minDate = todayStart
                                dialog.show()
                            }) { Icon(Icons.Default.Event, "Pick expiry date", tint = cs.primary) }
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
                        text = if (isEditing) "Save Changes" else "Confirm & Add Batch",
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
                            val check = CommunityAlignedIngredientValidator.validate(
                                rawName = ingredient.ingredientName,
                                rawQuantity = sheetQty.orEmpty(),
                                resolvedUnit,
                                rawDescription = "",
                                allowZero = false
                            )
                            val qty: Double? = (check.quantityText.ifBlank { sheetQty.orEmpty() })
                                .trim()
                                .toDoubleOrNull()
                            if (!check.isValid || check.quantityError != null || qty == null || !qty.isFinite() || qty <= DONE_QTY_EPSILON) {
                                sheetErrorText = check.quantityError ?: "Enter a valid quantity greater than 0."
                                return@SpPrimaryGradientButton
                            }
                            if (sheetExpiryMillis > 0L && sheetExpiryMillis < startOfTodayMillis()) {
                                sheetErrorText = "Duration cannot be less than 0 (< 0)."
                                return@SpPrimaryGradientButton
                            }

                            val targetEdit = editingBatch
                            showAddSheet = false
                            editingBatch = null
                            sheetErrorText = null

                            if (targetEdit != null) {
                                inventoryVm.updateAndMergeInventoryBatch(
                                    batch = targetEdit,
                                    newQuantity = qty,
                                    newUnit = resolvedUnit,
                                    newLocation = sheetLocation.ifBlank { "Pantry" },
                                    newExpiredDate = sheetExpiryMillis
                                ) { msg, ok -> feedbackBanner = msg; feedbackIsError = !ok }
                            } else {
                                inventoryVm.addOrMergeInventoryBatch(
                                    ingredientId = ingredientId,
                                    quantity = qty,
                                    unit = resolvedUnit,
                                    location = sheetLocation.ifBlank { "Pantry" },
                                    expiredDate = sheetExpiryMillis
                                ) { msg, ok -> feedbackBanner = msg; feedbackIsError = !ok }
                            }
                        }
                    )
                    Spacer(Modifier.height(10.dp))
                }
            }
        }

        useSheetBatch?.let { targetBatch ->
            val batchQty = targetBatch.quantity ?: 0.0
            val batchUnit = targetBatch.quantityUnit.orEmpty().ifBlank { primaryUnit }
            val formattedAvailableQty = formatQty2(batchQty)
            val useUnitOptions = remember(batchUnit) {
                val base = listOf("pcs", "g", "kg", "mL", "L")
                if (base.any { it.equals(batchUnit, ignoreCase = true) }) base else listOf(batchUnit) + base
            }

            ModalBottomSheet(
                onDismissRequest = {
                    useSheetBatch = null
                    useErrorText = null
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
                        "Use ${ingredient.ingredientName}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = cs.onSurface
                    )
                    Text(
                        "Available: $formattedAvailableQty $batchUnit",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = useAmountInput,
                            onValueChange = {
                                useAmountInput = it.take(12)
                                useErrorText = null
                            },
                            label = { Text("Quantity *") },
                            placeholder = { Text("0.00") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            isError = useErrorText != null,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        )

                        ExposedDropdownMenuBox(
                            expanded = useUnitMenuExpanded,
                            onExpandedChange = { useUnitMenuExpanded = !useUnitMenuExpanded },
                            modifier = Modifier.weight(1f)
                        ) {
                            OutlinedTextField(
                                value = useSelectedUnit,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Unit") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(useUnitMenuExpanded) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                                    .fillMaxWidth()
                            )
                            ExposedDropdownMenu(
                                expanded = useUnitMenuExpanded,
                                onDismissRequest = { useUnitMenuExpanded = false }
                            ) {
                                useUnitOptions.forEach { opt ->
                                    DropdownMenuItem(
                                        text = { Text(opt) },
                                        onClick = {
                                            useAmountInput = convertDetailBatchQuantity(useAmountInput, useSelectedUnit, opt)
                                            useSelectedUnit = opt
                                            useUnitMenuExpanded = false
                                            useErrorText = null
                                        }
                                    )
                                }
                            }
                        }
                    }

                    useErrorText?.let { errMsg ->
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
                        text = "Confirm Use",
                        icon = Icons.Default.Check,
                        onClick = {
                            val resolvedUseUnit = useSelectedUnit.ifBlank { batchUnit }
                            val entered = useAmountInput.trim().toDoubleOrNull()
                            if (entered == null || !entered.isFinite() || entered <= 0.0 ) {
                                useErrorText = "Enter a quantity greater than 0."
                                return@SpPrimaryGradientButton
                            }
                            if(entered > 2_000_000.0){
                            useErrorText = "Enter a quantity no more than 2000,000."
                            return@SpPrimaryGradientButton
                        }

                            val amtInBatchUnit = if (resolvedUseUnit.equals(batchUnit, ignoreCase = true)) {
                                entered
                            } else {
                                UnitConversionHelper.convert(
                                    amount = entered,
                                    fromUnit = resolvedUseUnit,
                                    toUnit = batchUnit,
                                    unitWeight = ingredient.weight,
                                    unitWeightUnit = ingredient.unit
                                )
                            }

                            if (amtInBatchUnit == null || !amtInBatchUnit.isFinite() || amtInBatchUnit <= 0.0) {
                                useErrorText = "Cannot convert $resolvedUseUnit to $batchUnit."
                                return@SpPrimaryGradientButton
                            }

                            if (amtInBatchUnit > batchQty + 1e-6) {
                                useErrorText = "Amount exceeds available stock ($formattedAvailableQty $batchUnit)."
                                return@SpPrimaryGradientButton
                            }

                            val maxInInputUnit = if (resolvedUseUnit.equals(batchUnit, ignoreCase = true)) {
                                batchQty
                            } else {
                                UnitConversionHelper.convert(
                                    amount = batchQty,
                                    fromUnit = batchUnit,
                                    toUnit = resolvedUseUnit,
                                    unitWeight = ingredient.weight,
                                    unitWeightUnit = ingredient.unit
                                ) ?: entered
                            }

                            val remainingAfterUse = maxInInputUnit - entered
                            val amountToDeductInInputUnit = if (remainingAfterUse <= DONE_QTY_EPSILON) {
                                maxInInputUnit
                            } else {
                                entered
                            }

                            useSheetBatch = null
                            useErrorText = null
                            inventoryVm.useInventoryAmount(
                                item = targetBatch,
                                amountToUse = amountToDeductInInputUnit,
                                usedUnit = resolvedUseUnit,
                                memberIds = groupedBatches.firstOrNull { it.representative.id == targetBatch.id }?.memberIds.orEmpty()
                            ) { msg, ok ->
                                feedbackBanner = msg
                                feedbackIsError = !ok
                            }
                        }
                    )
                    Spacer(Modifier.height(10.dp))
                }
            }
        }

        deleteDialogGroup?.let { group ->
            val groupUnit = group.representative.quantityUnit.orEmpty()
            val formattedGroupQty = formatQty2(group.totalQuantity)
            AlertDialog(
                onDismissRequest = { deleteDialogGroup = null },
                title = { Text("Delete batch?", fontWeight = FontWeight.Bold) },
                text = { Text("Remove $formattedGroupQty $groupUnit in ${group.representative.locationStorage ?: "Pantry"}? You can undo right after deleting.") },
                confirmButton = {
                    TextButton(onClick = {
                        val removedGroup = group
                        deleteDialogGroup = null
                        removedGroup.memberIds.forEach { inventoryVm.deleteInventoryItem(it) }

                        coroutineScope.launch {
                            snackbarHostState.currentSnackbarData?.dismiss()
                            val result = snackbarHostState.showSnackbar(
                                message = "Deleted batch (${formatQty2(removedGroup.totalQuantity)} $groupUnit)",
                                actionLabel = "Undo",
                                duration = SnackbarDuration.Long
                            )
                            if (result == SnackbarResult.ActionPerformed) {
                                inventoryVm.addOrMergeInventoryBatch(
                                    ingredientId = ingredientId,
                                    quantity = removedGroup.totalQuantity,
                                    unit = groupUnit.ifBlank { "pcs" },
                                    location = removedGroup.representative.locationStorage.orEmpty().ifBlank { "Pantry" },
                                    expiredDate = removedGroup.representative.expiredDate,
                                    onResult = { msg, ok ->
                                        if (!ok) {
                                            feedbackBanner = msg
                                            feedbackIsError = true
                                        }
                                    }
                                )
                            }
                        }
                    }) { Text("Delete", color = palette.dangerFg, fontWeight = FontWeight.Bold) }
                },
                dismissButton = { TextButton(onClick = { deleteDialogGroup = null }) { Text("Cancel") } }
            )
        }

        if (showExportMenu) {
            IngredientExportMenu(ingredient = ingredient, batches = deduplicatedBatches, onDismiss = { showExportMenu = false })
        }
    }
}