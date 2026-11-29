package com.example.smartpantry.Screen.IngredientUI

import android.app.DatePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.smartpantry.community.RecipePhoto
import com.example.smartpantry.community.SmartPantrySectionHeader
import com.example.smartpantry.community.quantityText
import com.example.smartpantry.model.IngredientUser
import com.example.smartpantry.model.Recipe
import com.example.smartpantry.storage.remote.supabase
import com.example.smartpantry.viewmodel.IngredientUserViewModel
import com.example.smartpantry.viewmodel.IngredientViewModel
import com.example.smartpantry.viewmodel.recipe_vm
import io.github.jan.supabase.auth.auth
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit


private fun spCalendarDayKey(ts: Long): String {
    if (ts <= 0L) return "NO_EXPIRY"
    val cal = Calendar.getInstance().apply { timeInMillis = ts }
    return "${cal.get(Calendar.YEAR)}-${cal.get(Calendar.DAY_OF_YEAR)}"
}

private data class SpBatchGroup(
    val representative: IngredientUser,
    val memberIds: List<Long>,
    val totalQuantity: Double
)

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
    var useDialogBatch by remember { mutableStateOf<IngredientUser?>(null) }
    var useAmountInput by remember { mutableStateOf("") }

    var showAllBatches by rememberSaveable(ingredientId) { mutableStateOf(false) }
    var showAllRecipes by rememberSaveable(ingredientId) { mutableStateOf(false) }

    var feedbackBanner by remember { mutableStateOf<String?>(null) }
    var feedbackIsError by remember { mutableStateOf(false) }
    val ingredient = remember(ingredients, ingredientId) {
        ingredients.firstOrNull { it.ingredientId == ingredientId }
    }

    val groupedBatches = remember(inventory, ingredientId) {
        inventory
            .filter { it.ingredientId == ingredientId && (it.quantity ?: 0.0) > 0.0 }
            .groupBy { batch ->
                "${batch.locationStorage.orEmpty().trim().lowercase()}|${spCalendarDayKey(batch.expiredDate)}|${batch.quantityUnit.orEmpty().trim().lowercase()}"
            }
            .values
            .map { group ->
                val primary = group.first()
                val combinedQty = group.sumOf { it.quantity ?: 0.0 }
                SpBatchGroup(
                    representative = primary.copy(quantity = combinedQty),
                    memberIds = group.mapNotNull { it.id },
                    totalQuantity = combinedQty
                )
            }
            .sortedBy { if (it.representative.expiredDate > 0L) it.representative.expiredDate else Long.MAX_VALUE }
    }

    val deduplicatedBatches = remember(groupedBatches) { groupedBatches.map { it.representative } }

    val relatedRecipes by produceState<List<Recipe>>(initialValue = emptyList(), recipes, ingredientId) {
        value = recipes.filter { recipe ->
            val rId = recipe.recipeId ?: return@filter false
            recipeVm.getIngredientsForRecipeOnce(rId).any { it.ingredientId == ingredientId }
        }
    }

    val currentUserId = remember { supabase.auth.currentUserOrNull()?.id }
    val isOwner = ingredient != null && !currentUserId.isNullOrBlank() && ingredient.userId == currentUserId

    var showExportMenu by remember { mutableStateOf(false) }
    var showAddSheet by remember { mutableStateOf(false) }
    var editingBatch by remember { mutableStateOf<IngredientUser?>(null) }
    var deleteDialogGroup by remember { mutableStateOf<SpBatchGroup?>(null) }

    var sheetQty by remember { mutableStateOf("") }
    var sheetUnit by remember { mutableStateOf("pcs") }
    var sheetLocation by remember { mutableStateOf("Fridge") }
    var sheetExpiryDaysText by remember { mutableStateOf("") }
    var sheetExpiryMillis by remember { mutableStateOf(0L) }
    var unitMenuExpanded by remember { mutableStateOf(false) }



    val now = System.currentTimeMillis()
    val totalStock = deduplicatedBatches.sumOf { it.quantity ?: 0.0 }
    val primaryUnit = deduplicatedBatches.firstOrNull()?.quantityUnit ?: ingredient?.unit.orEmpty().ifBlank { "pcs" }

    Scaffold(
        containerColor = cs.background,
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

            // 1. Horizontal Editorial Hero Card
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

            // 2. Summary 3-Metric Strip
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
                                "${quantityText(totalStock)} $primaryUnit",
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

            // 3. Storage Advice Card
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
                                Text("Storage information", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold, color = cs.onSurface)
                                Text(ingredient.description, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            // 4. Numbered Pantry Batches Header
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
                items(visibleBatches.withIndex().toList(), key = { it.value.representative.id ?: it.index.toLong() }) { (idx, group) ->
                    val batch = group.representative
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
                                            "Batch ${idx + 1} · ${quantityText(batch.quantity ?: 0.0)} ${batch.quantityUnit.orEmpty()}",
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
                                            useDialogBatch = batch
                                            useAmountInput = ""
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
                                            sheetQty = quantityText(batch.quantity ?: 0.0)
                                            sheetUnit = batch.quantityUnit.orEmpty().ifBlank { primaryUnit }
                                            sheetLocation = batch.locationStorage.orEmpty().ifBlank { "Fridge" }
                                            sheetExpiryMillis = batch.expiredDate
                                            val rem = if (batch.expiredDate > 0L) {
                                                TimeUnit.MILLISECONDS.toDays(batch.expiredDate - now).coerceAtLeast(0L)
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

            // 5. Full-width Gradient "+ Add batch" Button
            item {
                SpPrimaryGradientButton(
                    text = "Add batch",
                    icon = Icons.Default.Add,
                    onClick = {
                        editingBatch = null
                        sheetQty = ""
                        sheetUnit = ingredient.unit?.ifBlank { "pcs" } ?: primaryUnit
                        sheetLocation = "Fridge"
                        val defaultDays = (ingredient.maxExpiredDuration ?: ingredient.minExpiredDuration)?.toInt() ?: 7
                        sheetExpiryDaysText = defaultDays.toString()
                        sheetExpiryMillis = Calendar.getInstance().apply {
                            add(Calendar.DAY_OF_YEAR, defaultDays)
                            set(Calendar.HOUR_OF_DAY, 23)
                            set(Calendar.MINUTE, 59)
                        }.timeInMillis
                        showAddSheet = true
                    }
                )
            }

            // 6. Related Recipes Section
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


        // Slide-up Add/Edit Batch Bottom Sheet
        val isSheetOpen = showAddSheet || editingBatch != null
        if (isSheetOpen) {
            val isEditing = editingBatch != null
            val dateFormat = remember { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()) }
            val unitOptions = listOf("pcs", "g", "kg", "mL", "L", "pack", "bunch")
            val locationOptions = listOf("Fridge", "Freezer", "Pantry")

            ModalBottomSheet(
                onDismissRequest = { showAddSheet = false; editingBatch = null },
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                containerColor = cs.surface
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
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

                    // Quick Shelf-life Preset Bar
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
                                                sheetExpiryMillis = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, minD) }.timeInMillis
                                            },
                                            label = { Text("Min (${minD}d)", fontWeight = FontWeight.Bold) }
                                        )
                                    }
                                    ingredient.maxExpiredDuration?.toInt()?.takeIf { it > 0 }?.let { maxD ->
                                        AssistChip(
                                            onClick = {
                                                sheetExpiryDaysText = maxD.toString()
                                                sheetExpiryMillis = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, maxD) }.timeInMillis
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
                            onValueChange = { sheetQty = it },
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
                                    DropdownMenuItem(text = { Text(opt) }, onClick = { sheetUnit = opt; unitMenuExpanded = false })
                                }
                            }
                        }
                    }

                    Text("Storage location", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = cs.onSurface)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        locationOptions.forEach { spot ->
                            val selected = sheetLocation.equals(spot, ignoreCase = true)
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) palette.accentChipBg else cs.surfaceVariant,
                                border = BorderStroke(1.dp, if (selected) cs.primary else cs.outlineVariant),
                                modifier = Modifier.weight(1f).clickable { sheetLocation = spot }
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
                            val digits = input.filter { it.isDigit() }.take(4)
                            sheetExpiryDaysText = digits
                            val d = digits.toIntOrNull()
                            sheetExpiryMillis = if (d != null) {
                                Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, d); set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59) }.timeInMillis
                            } else 0L
                        },
                        label = { Text("Expires in (days)") },
                        supportingText = {
                            Text(if (sheetExpiryMillis > 0L) "Expiry date: ${dateFormat.format(Date(sheetExpiryMillis))}" else "Tap calendar icon to pick date")
                        },
                        trailingIcon = {
                            IconButton(onClick = {
                                val cal = Calendar.getInstance().apply { if (sheetExpiryMillis > 0L) timeInMillis = sheetExpiryMillis }
                                DatePickerDialog(
                                    context,
                                    { _, y, m, d ->
                                        val picked = Calendar.getInstance().apply { set(y, m, d, 23, 59, 0) }
                                        sheetExpiryMillis = picked.timeInMillis
                                        sheetExpiryDaysText = TimeUnit.MILLISECONDS.toDays(picked.timeInMillis - System.currentTimeMillis()).coerceAtLeast(0L).toString()
                                    },
                                    cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)
                                ).show()
                            }) { Icon(Icons.Default.Event, "Pick expiry date", tint = cs.primary) }
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    SpPrimaryGradientButton(
                        text = if (isEditing) "Save Changes" else "Confirm & Add Batch",
                        icon = Icons.Default.Check,
                        enabled = (sheetQty.toDoubleOrNull() ?: 0.0) > 0.0,
                        onClick = {
                            val qty = sheetQty.toDoubleOrNull() ?: 0.0
                            val targetEdit = editingBatch
                            showAddSheet = false
                            editingBatch = null
                            if (targetEdit != null) {
                                inventoryVm.updateAndMergeInventoryBatch(
                                    batch = targetEdit,
                                    newQuantity = qty,
                                    newUnit = sheetUnit.ifBlank { "pcs" },
                                    newLocation = sheetLocation.ifBlank { "Pantry" },
                                    newExpiredDate = sheetExpiryMillis
                                ) { msg, ok -> feedbackBanner = msg; feedbackIsError = !ok }
                            } else {
                                inventoryVm.addOrMergeInventoryBatch(
                                    ingredientId = ingredientId,
                                    quantity = qty,
                                    unit = sheetUnit.ifBlank { "pcs" },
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

        deleteDialogGroup?.let { group ->
            AlertDialog(
                onDismissRequest = { deleteDialogGroup = null },
                title = { Text("Delete batch?", fontWeight = FontWeight.Bold) },
                text = { Text("Remove ${quantityText(group.totalQuantity)} ${group.representative.quantityUnit.orEmpty()} in ${group.representative.locationStorage ?: "Pantry"}?") },
                confirmButton = {
                    TextButton(onClick = {
                        group.memberIds.forEach { inventoryVm.deleteInventoryItem(it) }
                        deleteDialogGroup = null
                    }) { Text("Delete", color = palette.dangerFg, fontWeight = FontWeight.Bold) }
                },
                dismissButton = { TextButton(onClick = { deleteDialogGroup = null }) { Text("Cancel") } }
            )
        }

        useDialogBatch?.let { targetBatch ->
            AlertDialog(
                onDismissRequest = { useDialogBatch = null },
                title = { Text("Use ${ingredient.ingredientName}", fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Available: ${quantityText(targetBatch.quantity ?: 0.0)} ${targetBatch.quantityUnit.orEmpty()}")
                        OutlinedTextField(
                            value = useAmountInput,
                            onValueChange = { useAmountInput = it },
                            label = { Text("Amount to deduct") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        val amt = useAmountInput.toDoubleOrNull() ?: 0.0
                        useDialogBatch = null
                        inventoryVm.useInventoryAmount(targetBatch, amt) { msg, ok ->
                            feedbackBanner = msg; feedbackIsError = !ok
                        }
                    }) { Text("Confirm", color = cs.primary, fontWeight = FontWeight.Bold) }
                },
                dismissButton = { TextButton(onClick = { useDialogBatch = null }) { Text("Cancel") } }
            )
        }

        if (showExportMenu) {
            IngredientExportMenu(ingredient = ingredient, batches = deduplicatedBatches, onDismiss = { showExportMenu = false })
        }
    }
}


