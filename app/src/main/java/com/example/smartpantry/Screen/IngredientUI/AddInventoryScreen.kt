package com.example.smartpantry.Screen.InventoryUI

import android.app.DatePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.smartpantry.Screen.IngredientUI.CompactDropdownField
import com.example.smartpantry.Screen.IngredientUI.SpPillBadge
import com.example.smartpantry.Screen.IngredientUI.SpPrimaryGradientButton
import com.example.smartpantry.Screen.IngredientUI.spSemanticPalette
import com.example.smartpantry.community.RecipePhoto
import com.example.smartpantry.community.SmartPantrySectionHeader
import com.example.smartpantry.community.quantityText
import com.example.smartpantry.model.Ingredient
import com.example.smartpantry.storage.remote.supabase
import com.example.smartpantry.viewmodel.IngredientUserViewModel
import com.example.smartpantry.viewmodel.IngredientViewModel
import io.github.jan.supabase.auth.auth
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit


@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun AddInventoryFlowScreen(
    onBackClick: () -> Unit,
    onCreateFullIngredientClick: (() -> Unit)? = null,
    onEditIngredientClick: ((Long) -> Unit)? = null,
    onViewIngredientDetail: ((Long) -> Unit)? = null,
    onUpdateIngredient: ((Ingredient) -> Unit)? = null,
    onDeleteIngredient: ((Long) -> Unit)? = null,
    onTogglePublish: ((Ingredient, Boolean) -> Unit)? = null,
    vm: IngredientUserViewModel = viewModel(),
    ingredientVm: IngredientViewModel = viewModel()
) {
    val cs = MaterialTheme.colorScheme
    val palette = spSemanticPalette()
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val allIngredients by vm.allIngredients.collectAsState()
    val stagedItems by vm.stagedItems.collectAsState()
    val isLoading by vm.isLoading.collectAsState()

    var searchQuery by remember { mutableStateOf("") }
    var visFilter by remember { mutableStateOf("All") }

    // Sheet & Dialog States
    var configuringIngredient by remember { mutableStateOf<Ingredient?>(null) }
    var actionMenuIngredient by remember { mutableStateOf<Ingredient?>(null) }
    var detailSheetIngredient by remember { mutableStateOf<Ingredient?>(null) }
    var editingIngredient by remember { mutableStateOf<Ingredient?>(null) }
    var deleteConfirmIngredient by remember { mutableStateOf<Ingredient?>(null) }
    var publishConfirmTarget by remember { mutableStateOf<Pair<Ingredient, Boolean>?>(null) }
    var showCreateSheet by remember { mutableStateOf(false) }
    var showCreateAgainPrompt by remember { mutableStateOf(false) }
    var newlyCreatedIngredient by remember { mutableStateOf<Ingredient?>(null) }

    val currentUserId: String = remember { supabase.auth.currentUserOrNull()?.id ?: "" }

    val filteredIngredients = remember(allIngredients, searchQuery, visFilter) {
        allIngredients.filter { ing ->
            val matchS = searchQuery.isBlank() ||
                    ing.ingredientName.contains(searchQuery, ignoreCase = true) ||
                    (ing.category ?: "").contains(searchQuery, ignoreCase = true)
            val matchVis = when (visFilter) {
                "Published" -> ing.isPublish == true
                "Private" -> ing.isPublish != true
                else -> true
            }
            matchS && matchVis
        }
    }

    val exactMatchExists = remember(allIngredients, searchQuery) {
        allIngredients.any { it.ingredientName.equals(searchQuery.trim(), ignoreCase = true) }
    }

    var isRefreshing by remember { mutableStateOf(false) }

    val onRefresh: () -> Unit = {
        coroutineScope.launch {
            isRefreshing = true
            try {
                vm.refreshData()
                vm.refreshInventory(force = true)
                ingredientVm.refreshIngredients(force = true)
                delay(400)
            } finally {
                isRefreshing = false
            }
        }
    }

    // Helper: Execute ingredient update (uses optional callback or IngredientViewModel)
    val performUpdateIngredient: (Ingredient, String) -> Unit = { updated, message ->
        coroutineScope.launch {
            try {
                if (onUpdateIngredient != null) {
                    onUpdateIngredient(updated)
                } else {
                    updated.ingredientId?.let { id ->
                        ingredientVm.updateIngredient(id, updated)
                    }
                }
                delay(250)
                vm.refreshData()
                ingredientVm.refreshIngredients(force = true)
                snackbarHostState.showSnackbar(message)
            } catch (e: Exception) {
                snackbarHostState.showSnackbar("Failed to update: ${e.localizedMessage ?: "Unknown error"}")
            }
        }
    }

    // Helper: Execute publish / unpublish toggle
    val performTogglePublish: (Ingredient, Boolean) -> Unit = { target, makePublic ->
        coroutineScope.launch {
            try {
                val updated = target.copy(isPublish = makePublic)
                if (onTogglePublish != null) {
                    onTogglePublish(updated, makePublic)
                } else if (onUpdateIngredient != null) {
                    onUpdateIngredient(updated)
                } else {
                    updated.ingredientId?.let { id ->
                        ingredientVm.updateIngredient(id, updated)
                    }
                }
                delay(250)
                vm.refreshData()
                ingredientVm.refreshIngredients(force = true)
                snackbarHostState.showSnackbar(
                    if (makePublic) "\"${target.ingredientName}\" is now published to community."
                    else "\"${target.ingredientName}\" is now private."
                )
            } catch (e: Exception) {
                snackbarHostState.showSnackbar("Failed to change visibility: ${e.localizedMessage ?: "Unknown error"}")
            }
        }
    }

    // Helper: Execute ingredient deletion
    val performDeleteIngredient: (Ingredient) -> Unit = { target ->
        val id = target.ingredientId
        if (id != null) {
            coroutineScope.launch {
                try {
                    if (onDeleteIngredient != null) {
                        onDeleteIngredient(id)
                    } else {
                        ingredientVm.deleteIngredient(id)
                    }
                    // Also unstage any staged batches referencing this deleted ingredient
                    stagedItems.filter { it.ingredientId == id }.forEach { vm.removeStagedItem(it) }
                    delay(250)
                    vm.refreshData()
                    ingredientVm.refreshIngredients(force = true)
                    snackbarHostState.showSnackbar("Deleted \"${target.ingredientName}\" from catalogue.")
                } catch (e: Exception) {
                    snackbarHostState.showSnackbar("Failed to delete: ${e.localizedMessage ?: "Unknown error"}")
                }
            }
        }
    }

    Scaffold(
        containerColor = cs.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            SmartPantrySectionHeader(
                title = "Select Ingredients",
                showBack = true,
                onBack = onBackClick,
                action = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (stagedItems.isNotEmpty()) {
                            SpPillBadge(
                                text = "${stagedItems.size} staged",
                                bg = palette.accentChipBg,
                                fg = palette.accentChipFg
                            )
                        }
                        IconButton(onClick = onRefresh, enabled = !isLoading) {
                            Icon(Icons.Default.Refresh, "Refresh catalogue", tint = cs.primary)
                        }
                    }
                }
            )
        },
        bottomBar = {
            if (stagedItems.isNotEmpty()) {
                Surface(
                    shadowElevation = 10.dp,
                    color = cs.surface,
                    border = BorderStroke(1.dp, cs.outlineVariant)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        SpPrimaryGradientButton(
                            text = "Save ${stagedItems.size} ${if (stagedItems.size == 1) "item" else "items"} to pantry",
                            icon = Icons.Default.Check,
                            onClick = {
                                vm.saveAllToInventory()
                                onBackClick()
                            }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(cs.background)
                .padding(innerPadding)
        ) {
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
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 110.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Subtitle helper text
                    item(span = { GridItemSpan(2) }) {
                        Text(
                            text = "Tap to add batch · Long-press any ingredient to view details",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                    }

                    // 1. Search Bar
                    item(span = { GridItemSpan(2) }) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it.take(80) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            placeholder = {
                                Text(
                                    "Search ingredient catalog...",
                                    color = cs.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            },
                            leadingIcon = { Icon(Icons.Default.Search, null, tint = cs.onSurfaceVariant) },
                            trailingIcon = if (searchQuery.isNotBlank()) ({
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Default.Close, "Clear search", tint = cs.onSurfaceVariant)
                                }
                            }) else null,
                            shape = RoundedCornerShape(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = cs.surface,
                                unfocusedContainerColor = cs.surface,
                                focusedBorderColor = cs.primary,
                                unfocusedBorderColor = cs.outlineVariant
                            )
                        )
                    }

                    // 2. Filter Pills + Quick "+ New" Button
                    item(span = { GridItemSpan(2) }) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("All", "Published", "Private").forEach { tab ->
                                    val active = visFilter == tab
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (active) palette.accentChipBg else cs.surface,
                                        border = BorderStroke(1.dp, if (active) cs.primary else cs.outlineVariant),
                                        modifier = Modifier.clickable { visFilter = tab }
                                    ) {
                                        Text(
                                            text = tab,
                                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (active) palette.accentChipFg else cs.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = cs.surfaceVariant,
                                border = BorderStroke(1.dp, cs.outlineVariant),
                                modifier = Modifier.clickable {
                                    if (onCreateFullIngredientClick != null) {
                                        onCreateFullIngredientClick()
                                    } else {
                                        showCreateSheet = true
                                    }
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Default.Add, null, tint = cs.primary, modifier = Modifier.size(15.dp))
                                    Text(
                                        text = "New",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = cs.primary
                                    )
                                }
                            }
                        }
                    }

                    // 3. Quick Create Prompt when search has no exact match
                    if (searchQuery.isNotBlank() && !exactMatchExists) {
                        item(span = { GridItemSpan(2) }) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = cs.primaryContainer.copy(alpha = 0.65f),
                                border = BorderStroke(1.dp, cs.primary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { showCreateSheet = true }
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.Default.AddCircleOutline, null, tint = cs.onPrimaryContainer)
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = "Create \"${searchQuery.trim()}\"",
                                            fontWeight = FontWeight.ExtraBold,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = cs.onPrimaryContainer
                                        )
                                        Text(
                                            text = "Add to your catalogue and stage for pantry",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cs.onPrimaryContainer.copy(alpha = 0.8f)
                                        )
                                    }
                                    Icon(Icons.Default.ChevronRight, null, tint = cs.onPrimaryContainer)
                                }
                            }
                        }
                    }

                    // 4. Staged Items Summary Card
                    if (stagedItems.isNotEmpty()) {
                        item(span = { GridItemSpan(2) }) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = cs.surfaceVariant,
                                border = BorderStroke(1.dp, cs.primary),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Added in this session (${stagedItems.size})",
                                            fontWeight = FontWeight.ExtraBold,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = cs.primary
                                        )
                                        Text(
                                            text = "Tap Save below",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cs.onSurfaceVariant
                                        )
                                    }
                                    stagedItems.forEach { staged ->
                                        val ing = allIngredients.find { it.ingredientId == staged.ingredientId }
                                        val expLabel = if (staged.expiredDate > 0L) {
                                            val dLeft = TimeUnit.MILLISECONDS.toDays(
                                                staged.expiredDate - System.currentTimeMillis()
                                            ).coerceAtLeast(0L)
                                            " · ${dLeft}d"
                                        } else ""

                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = cs.surface,
                                            border = BorderStroke(1.dp, cs.outlineVariant),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Column(Modifier.weight(1f)) {
                                                    Text(
                                                        text = ing?.ingredientName ?: "Ingredient",
                                                        fontWeight = FontWeight.Bold,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = cs.onSurface
                                                    )
                                                    Text(
                                                        text = "${quantityText(staged.quantity ?: 0.0)} ${staged.quantityUnit.orEmpty()} · ${staged.locationStorage.orEmpty()}$expLabel",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = cs.onSurfaceVariant
                                                    )
                                                }
                                                IconButton(
                                                    onClick = { vm.removeStagedItem(staged) },
                                                    modifier = Modifier.size(32.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Default.DeleteOutline,
                                                        contentDescription = "Remove staged item",
                                                        tint = palette.dangerFg,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 5. 2-Column Ingredient Catalogue Grid
                    if (filteredIngredients.isEmpty()) {
                        item(span = { GridItemSpan(2) }) {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = cs.surfaceVariant,
                                border = BorderStroke(1.dp, cs.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.SearchOff, null, tint = cs.primary, modifier = Modifier.size(32.dp))
                                    Text(
                                        text = "No matching ingredients",
                                        fontWeight = FontWeight.ExtraBold,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = cs.onSurface
                                    )
                                    Text(
                                        text = "Create a custom ingredient to add it straight into your pantry.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = cs.onSurfaceVariant
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    SpPrimaryGradientButton(
                                        text = "Create Ingredient",
                                        icon = Icons.Default.Add,
                                        onClick = { showCreateSheet = true },
                                        modifier = Modifier.widthIn(max = 210.dp)
                                    )
                                }
                            }
                        }
                    } else {
                        items(filteredIngredients, key = { it.ingredientId ?: it.hashCode().toLong() }) { ing ->
                            val imgUrl = ing.localImagePath?.takeIf { File(it).exists() } ?: ing.image.orEmpty()
                            val isOwn = currentUserId.isNotBlank() && ing.userId == currentUserId
                            val isPublic = ing.isPublish == true
                            val stagedCount = stagedItems.count { it.ingredientId == ing.ingredientId }
                            val defaultQtyLabel = ing.weight?.takeIf { it > 0.0 }?.let { quantityText(it) } ?: "1"
                            val defaultUnitLabel = ing.unit?.ifBlank { "pcs" } ?: "pcs"

                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = cs.surface,
                                border = BorderStroke(
                                    width = if (stagedCount > 0) 1.5.dp else 1.dp,
                                    color = if (stagedCount > 0) cs.primary else cs.outlineVariant
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .combinedClickable(
                                        onClick = { configuringIngredient = ing },
                                        onLongClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            detailSheetIngredient = ing
                                        }
                                    )
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    // Top Cover Photo + Published/Private Pill + Staged/Own Badges
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(106.dp)
                                            .background(cs.surfaceVariant)
                                    ) {
                                        RecipePhoto(
                                            url = imgUrl,
                                            modifier = Modifier.fillMaxSize(),
                                            recipeFallback = false
                                        )

                                        // Top-left Published / Private Badge
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (isPublic) cs.primary.copy(alpha = 0.92f) else cs.inverseSurface.copy(alpha = 0.88f),
                                            modifier = Modifier
                                                .align(Alignment.TopStart)
                                                .padding(8.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (isPublic) Icons.Default.Public else Icons.Default.Lock,
                                                    contentDescription = null,
                                                    tint = if (isPublic) cs.onPrimary else cs.inverseOnSurface,
                                                    modifier = Modifier.size(11.dp)
                                                )
                                                Text(
                                                    text = if (isPublic) "Published" else "Private",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isPublic) cs.onPrimary else cs.inverseOnSurface
                                                )
                                            }
                                        }

                                        // Top-right Staged Count & Own More Options Button
                                        Row(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(6.dp),
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (stagedCount > 0) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = cs.primary
                                                ) {
                                                    Text(
                                                        text = "+$stagedCount",
                                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        color = cs.onPrimary
                                                    )
                                                }
                                            }
                                            if (isOwn) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = cs.surface.copy(alpha = 0.94f),
                                                    modifier = Modifier
                                                        .size(26.dp)
                                                        .clip(CircleShape)
                                                        .clickable { actionMenuIngredient = ing }
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(
                                                            Icons.Default.MoreVert,
                                                            contentDescription = "Manage ingredient",
                                                            tint = cs.onSurface,
                                                            modifier = Modifier.size(15.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    // Bottom Info Section
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            text = ing.ingredientName,
                                            fontWeight = FontWeight.ExtraBold,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = cs.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${ing.category ?: "Groceries"} · $defaultQtyLabel $defaultUnitLabel",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cs.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        if (isOwn) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "+ Add Batch",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = cs.primary
                                                )
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = if (isPublic) cs.surfaceVariant else palette.accentChipBg,
                                                    border = BorderStroke(1.dp, if (isPublic) cs.outlineVariant else cs.primary),
                                                    modifier = Modifier.clickable {
                                                        if (isPublic) {
                                                            actionMenuIngredient = ing
                                                        } else {
                                                            publishConfirmTarget = ing to true
                                                        }
                                                    }
                                                ) {
                                                    Text(
                                                        text = if (isPublic) "Manage" else "Publish",
                                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        color = if (isPublic) cs.onSurfaceVariant else palette.accentChipFg
                                                    )
                                                }
                                            }
                                        } else {
                                            Text(
                                                text = "Tap to add to pantry",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = cs.primary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Bottom "Create New Ingredient" Outlined CTA Button
                    item(span = { GridItemSpan(2) }) {
                        OutlinedButton(
                            onClick = {
                                if (onCreateFullIngredientClick != null) {
                                    onCreateFullIngredientClick()
                                } else {
                                    showCreateSheet = true
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.5f))
                        ) {
                            Icon(Icons.Default.Add, null, tint = cs.primary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Create New Ingredient",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = cs.primary
                            )
                        }
                    }
                }
            }
        }
    }

    // ========================================================================
    // MANAGE INGREDIENT ACTION SHEET (OPENED VIA ⋮ OR "MANAGE" CHIP)
    // ========================================================================
    actionMenuIngredient?.let { menuIng ->
        val isPublic = menuIng.isPublish == true

        ModalBottomSheet(
            onDismissRequest = { actionMenuIngredient = null },
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = cs.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = menuIng.ingredientName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = cs.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    SpPillBadge(
                        text = if (isPublic) "Published" else "Private",
                        bg = if (isPublic) palette.successBg else palette.warnBg,
                        fg = if (isPublic) palette.successFg else palette.warnFg
                    )
                }

                ManageActionRow(
                    icon = Icons.Default.AddCircleOutline,
                    title = "Add Batch to Pantry",
                    subtitle = "Set quantity, storage zone and expiry date",
                    iconTint = cs.primary,
                    containerColor = cs.surfaceVariant,
                    onClick = {
                        actionMenuIngredient = null
                        configuringIngredient = menuIng
                    }
                )

                ManageActionRow(
                    icon = Icons.Default.Info,
                    title = "View Details",
                    subtitle = "See shelf life, default unit and storage notes",
                    iconTint = cs.primary,
                    containerColor = cs.surfaceVariant,
                    onClick = {
                        actionMenuIngredient = null
                        detailSheetIngredient = menuIng
                    }
                )

                ManageActionRow(
                    icon = Icons.Default.Edit,
                    title = "Edit Ingredient",
                    subtitle = "Update name, category, default quantity or notes",
                    iconTint = cs.primary,
                    containerColor = cs.surfaceVariant,
                    onClick = {
                        actionMenuIngredient = null
                        val ingId = menuIng.ingredientId
                        if (onEditIngredientClick != null && ingId != null) {
                            onEditIngredientClick(ingId)
                        } else {
                            editingIngredient = menuIng
                        }
                    }
                )

                ManageActionRow(
                    icon = if (isPublic) Icons.Default.Lock else Icons.Default.Public,
                    title = if (isPublic) "Unpublish (Make Private)" else "Publish to Community",
                    subtitle = if (isPublic) "Hide from shared catalogue" else "Share with other SmartPantry users",
                    iconTint = if (isPublic) palette.warnFg else cs.primary,
                    containerColor = if (isPublic) palette.warnBg.copy(alpha = 0.55f) else cs.surfaceVariant,
                    onClick = {
                        actionMenuIngredient = null
                        publishConfirmTarget = menuIng to !isPublic
                    }
                )

                ManageActionRow(
                    icon = Icons.Default.DeleteOutline,
                    title = "Delete Ingredient",
                    subtitle = "Permanently remove from your catalogue",
                    iconTint = palette.dangerFg,
                    containerColor = palette.dangerBg.copy(alpha = 0.55f),
                    titleColor = palette.dangerFg,
                    onClick = {
                        actionMenuIngredient = null
                        deleteConfirmIngredient = menuIng
                    }
                )

                Spacer(Modifier.height(4.dp))
            }
        }
    }

    // ========================================================================
    // VIEW MORE DETAILS BOTTOM SHEET (OPENED VIA LONG-PRESS ON ANY CARD)
    // ========================================================================
    detailSheetIngredient?.let { detailIng ->
        val detailImg = detailIng.localImagePath?.takeIf { File(it).exists() } ?: detailIng.image.orEmpty()
        val isOwn = currentUserId.isNotBlank() && detailIng.userId == currentUserId
        val isPublic = detailIng.isPublish == true
        val minD = detailIng.minExpiredDuration?.toInt()?.takeIf { it > 0 }
        val maxD = detailIng.maxExpiredDuration?.toInt()?.takeIf { it > 0 }
        val shelfLifeText = when {
            minD != null && maxD != null && minD != maxD -> "${minD}–${maxD} days"
            maxD != null -> "$maxD days"
            minD != null -> "$minD days"
            else -> "Not specified"
        }

        ModalBottomSheet(
            onDismissRequest = { detailSheetIngredient = null },
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = cs.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = detailIng.ingredientName,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = cs.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    SpPillBadge(
                        text = if (isPublic) "Published" else "Private",
                        bg = if (isPublic) palette.successBg else palette.warnBg,
                        fg = if (isPublic) palette.successFg else palette.warnFg
                    )
                }

                RecipePhoto(
                    url = detailImg,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(175.dp)
                        .clip(RoundedCornerShape(18.dp)),
                    recipeFallback = false
                )

                // Structured Ingredient Info Card
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cs.surfaceVariant,
                    border = BorderStroke(1.dp, cs.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Category", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                            Text(
                                text = detailIng.category?.ifBlank { "Groceries" } ?: "Groceries",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = cs.onSurface
                            )
                        }
                        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.6f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Default amount", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                            Text(
                                text = "${quantityText(detailIng.weight ?: 1.0)} ${detailIng.unit?.ifBlank { "pcs" } ?: "pcs"}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = cs.onSurface
                            )
                        }
                        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.6f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Estimated shelf life", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                            Text(
                                text = shelfLifeText,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = cs.onSurface
                            )
                        }
                    }
                }

                // Storage Notes / Description
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Storage notes & description",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = cs.onSurface
                    )
                    Text(
                        text = detailIng.description?.takeIf { it.isNotBlank() }
                            ?: "No storage notes provided for this ingredient.",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                }

                SpPrimaryGradientButton(
                    text = "Add Batch to Pantry",
                    icon = Icons.Default.Add,
                    onClick = {
                        configuringIngredient = detailIng
                        detailSheetIngredient = null
                    }
                )

                if (onViewIngredientDetail != null && detailIng.ingredientId != null) {
                    OutlinedButton(
                        onClick = {
                            val id = detailIng.ingredientId
                            detailSheetIngredient = null
                            if (id != null) onViewIngredientDetail(id)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, cs.outlineVariant)
                    ) {
                        Icon(Icons.Default.OpenInNew, null, modifier = Modifier.size(16.dp), tint = cs.primary)
                        Spacer(Modifier.width(6.dp))
                        Text("Open Full Detail Page", fontWeight = FontWeight.Bold, color = cs.primary)
                    }
                }

                if (isOwn) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                detailSheetIngredient = null
                                val ingId = detailIng.ingredientId
                                if (onEditIngredientClick != null && ingId != null) {
                                    onEditIngredientClick(ingId)
                                } else {
                                    editingIngredient = detailIng
                                }
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Default.Edit, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Edit", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = {
                                detailSheetIngredient = null
                                publishConfirmTarget = detailIng to !isPublic
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(
                                if (isPublic) Icons.Default.Lock else Icons.Default.Public,
                                null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(if (isPublic) "Unpublish" else "Publish", fontWeight = FontWeight.Bold)
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            detailSheetIngredient = null
                            deleteConfirmIngredient = detailIng
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.dangerFg),
                        border = BorderStroke(1.dp, palette.dangerBg)
                    ) {
                        Icon(Icons.Default.DeleteOutline, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Delete Ingredient", fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(Modifier.height(4.dp))
            }
        }
    }

    // ========================================================================
    // INLINE EDIT / UPDATE INGREDIENT BOTTOM SHEET
    // ========================================================================
    editingIngredient?.let { targetIng ->
        var editName by remember(targetIng) { mutableStateOf(targetIng.ingredientName) }
        var editCategory by remember(targetIng) { mutableStateOf(targetIng.category?.ifBlank { "Vegetable" } ?: "Vegetable") }
        var editWeight by remember(targetIng) {
            mutableStateOf(targetIng.weight?.takeIf { it > 0.0 }?.let { quantityText(it) } ?: "1")
        }
        var editUnit by remember(targetIng) { mutableStateOf(targetIng.unit?.ifBlank { "pcs" } ?: "pcs") }
        var editDescription by remember(targetIng) { mutableStateOf(targetIng.description.orEmpty()) }
        var editIsPublish by remember(targetIng) { mutableStateOf(targetIng.isPublish == true) }
        var editError by remember { mutableStateOf("") }

        ModalBottomSheet(
            onDismissRequest = { editingIngredient = null },
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = cs.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Edit ingredient",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = cs.onSurface
                )

                OutlinedTextField(
                    value = editName,
                    onValueChange = { editName = it.take(100); editError = "" },
                    label = { Text("Ingredient name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                )

                CompactDropdownField(
                    label = "Category",
                    value = editCategory,
                    options = listOf("Vegetable", "Fruit", "Meat", "Dairy", "Grain", "Spice", "Other"),
                    onSelected = { editCategory = it }
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
                    OutlinedTextField(
                        value = editWeight,
                        onValueChange = { editWeight = it.take(12); editError = "" },
                        label = { Text("Default qty *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    )
                    Box(Modifier.weight(1f)) {
                        CompactDropdownField(
                            label = "Unit",
                            value = editUnit,
                            options = listOf("g", "kg", "mL", "L", "pcs", "pack", "bag", "carton", "bunch"),
                            onSelected = { editUnit = it }
                        )
                    }
                }

                OutlinedTextField(
                    value = editDescription,
                    onValueChange = { editDescription = it.take(300) },
                    label = { Text("Storage notes / description") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                )

                // Publish / Private Toggle Card
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = cs.surfaceVariant,
                    border = BorderStroke(1.dp, cs.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = if (editIsPublish) "Published to Community" else "Private Ingredient",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurface
                            )
                            Text(
                                text = if (editIsPublish) "Visible to all SmartPantry households"
                                else "Only visible in your own account",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = editIsPublish,
                            onCheckedChange = { editIsPublish = it }
                        )
                    }
                }

                if (editError.isNotBlank()) {
                    Text(
                        text = editError,
                        color = palette.dangerFg,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold
                    )
                }

                SpPrimaryGradientButton(
                    text = "Update Ingredient",
                    icon = Icons.Default.Check,
                    onClick = {
                        val cleanName = editName.trim()
                        val parsedW = editWeight.toDoubleOrNull()
                        val duplicate = allIngredients.any {
                            it.ingredientId != targetIng.ingredientId &&
                                    it.ingredientName.equals(cleanName, ignoreCase = true)
                        }
                        when {
                            cleanName.length < 2 -> editError = "Ingredient name must be at least 2 characters."
                            duplicate -> editError = "\"$cleanName\" already exists in the catalogue."
                            parsedW == null || parsedW <= 0.0 -> editError = "Default quantity must be greater than 0."
                            else -> {
                                val updated = targetIng.copy(
                                    ingredientName = cleanName,
                                    category = editCategory,
                                    weight = parsedW,
                                    unit = editUnit,
                                    description = editDescription.trim(),
                                    isPublish = editIsPublish
                                )
                                editingIngredient = null
                                performUpdateIngredient(updated, "Updated \"$cleanName\".")
                            }
                        }
                    }
                )
            }
        }
    }

    // ========================================================================
    // PUBLISH / UNPUBLISH CONFIRMATION DIALOG
    // ========================================================================
    publishConfirmTarget?.let { (targetIng, makePublic) ->
        AlertDialog(
            onDismissRequest = { publishConfirmTarget = null },
            icon = {
                Icon(
                    imageVector = if (makePublic) Icons.Default.Public else Icons.Default.Lock,
                    contentDescription = null,
                    tint = if (makePublic) cs.primary else palette.warnFg
                )
            },
            title = {
                Text(
                    text = if (makePublic) "Publish \"${targetIng.ingredientName}\"?" else "Unpublish \"${targetIng.ingredientName}\"?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (makePublic) {
                        "Publishing makes this ingredient visible in the shared SmartPantry catalogue so other users can use it."
                    } else {
                        "Unpublishing sets this ingredient back to Private so only your account can see it in the catalogue."
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        publishConfirmTarget = null
                        performTogglePublish(targetIng, makePublic)
                    }
                ) {
                    Text(
                        text = if (makePublic) "Publish" else "Unpublish",
                        color = cs.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { publishConfirmTarget = null }) { Text("Cancel") }
            }
        )
    }

    // ========================================================================
    // DELETE INGREDIENT CONFIRMATION DIALOG
    // ========================================================================
    deleteConfirmIngredient?.let { targetIng ->
        AlertDialog(
            onDismissRequest = { deleteConfirmIngredient = null },
            icon = {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = null,
                    tint = palette.dangerFg
                )
            },
            title = {
                Text(
                    text = "Delete \"${targetIng.ingredientName}\"?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "This will permanently remove \"${targetIng.ingredientName}\" from your ingredient catalogue. This action cannot be undone."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteConfirmIngredient = null
                        performDeleteIngredient(targetIng)
                    }
                ) {
                    Text(
                        text = "Delete",
                        color = palette.dangerFg,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmIngredient = null }) { Text("Cancel") }
            }
        )
    }

    // ========================================================================
    // BOTTOM SHEET 1: CONFIGURE PANTRY BATCH (QUANTITY, UNIT, ZONE, EXPIRY)
    // ========================================================================
    configuringIngredient?.let { ingredient ->
        val defaultQty = ingredient.weight?.takeIf { it > 0.0 }?.let { quantityText(it) } ?: "1"
        var qty by remember(ingredient) { mutableStateOf(defaultQty) }
        var unit by remember(ingredient) { mutableStateOf(ingredient.unit?.ifBlank { "pcs" } ?: "pcs") }
        var location by remember(ingredient) {
            mutableStateOf(
                when (ingredient.category?.lowercase()) {
                    "meat", "meat & poultry", "seafood" -> "Freezer"
                    "vegetable", "vegetables", "fruit", "fruits", "dairy", "dairy & eggs" -> "Fridge"
                    else -> "Pantry"
                }
            )
        }
        val initialDays = (ingredient.maxExpiredDuration ?: ingredient.minExpiredDuration)?.toInt()?.takeIf { it > 0 } ?: 7
        var daysText by remember(ingredient) { mutableStateOf(initialDays.toString()) }
        var expiryMillis by remember(ingredient) {
            mutableLongStateOf(
                Calendar.getInstance().apply {
                    add(Calendar.DAY_OF_YEAR, initialDays)
                    set(Calendar.HOUR_OF_DAY, 23)
                    set(Calendar.MINUTE, 59)
                }.timeInMillis
            )
        }
        var fieldError by remember { mutableStateOf("") }
        val dateFormat = remember { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()) }

        ModalBottomSheet(
            onDismissRequest = { configuringIngredient = null },
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = cs.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Add batch · ${ingredient.ingredientName}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = cs.onSurface
                )

                // Shelf-Life Quick Recommendation Card
                val minD = ingredient.minExpiredDuration?.toInt()?.takeIf { it > 0 }
                val maxD = ingredient.maxExpiredDuration?.toInt()?.takeIf { it > 0 }
                if (minD != null || maxD != null) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = cs.surfaceVariant,
                        border = BorderStroke(1.dp, cs.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Recommended shelf life",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = cs.primary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (minD != null) {
                                    SpPillBadge(
                                        text = "Min ${minD}d",
                                        bg = if (daysText == minD.toString()) cs.primary else cs.surface,
                                        fg = if (daysText == minD.toString()) cs.onPrimary else cs.primary,
                                        modifier = Modifier.clickable {
                                            daysText = minD.toString()
                                            expiryMillis = Calendar.getInstance().apply {
                                                add(Calendar.DAY_OF_YEAR, minD)
                                                set(Calendar.HOUR_OF_DAY, 23)
                                                set(Calendar.MINUTE, 59)
                                            }.timeInMillis
                                        }
                                    )
                                }
                                if (maxD != null) {
                                    SpPillBadge(
                                        text = "Max ${maxD}d",
                                        bg = if (daysText == maxD.toString()) cs.primary else cs.surface,
                                        fg = if (daysText == maxD.toString()) cs.onPrimary else cs.primary,
                                        modifier = Modifier.clickable {
                                            daysText = maxD.toString()
                                            expiryMillis = Calendar.getInstance().apply {
                                                add(Calendar.DAY_OF_YEAR, maxD)
                                                set(Calendar.HOUR_OF_DAY, 23)
                                                set(Calendar.MINUTE, 59)
                                            }.timeInMillis
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Quantity & Unit Row
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
                    OutlinedTextField(
                        value = qty,
                        onValueChange = { qty = it.take(12); fieldError = "" },
                        label = { Text("Quantity *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    )
                    Box(Modifier.weight(1f)) {
                        CompactDropdownField(
                            label = "Unit",
                            value = unit,
                            options = listOf("g", "kg", "mL", "L", "pcs", "pack", "bag", "carton", "bunch"),
                            onSelected = { unit = it }
                        )
                    }
                }

                // Storage Zone Selector
                Text(
                    text = "Storage location",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.labelMedium,
                    color = cs.onSurface
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Fridge", "Freezer", "Pantry").forEach { spot ->
                        val active = location.equals(spot, ignoreCase = true)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) palette.accentChipBg else cs.surfaceVariant,
                            border = BorderStroke(1.dp, if (active) cs.primary else cs.outlineVariant),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { location = spot }
                        ) {
                            Box(Modifier.padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    text = spot,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (active) palette.accentChipFg else cs.onSurface
                                )
                            }
                        }
                    }
                }

                // Expiry Days Input + Calendar Picker
                OutlinedTextField(
                    value = daysText,
                    onValueChange = { input ->
                        val digits = input.filter(Char::isDigit).take(4)
                        daysText = digits
                        val d = digits.toIntOrNull()
                        expiryMillis = if (d != null) {
                            Calendar.getInstance().apply {
                                add(Calendar.DAY_OF_YEAR, d)
                                set(Calendar.HOUR_OF_DAY, 23)
                                set(Calendar.MINUTE, 59)
                            }.timeInMillis
                        } else 0L
                    },
                    label = { Text("Expires in (days)") },
                    supportingText = {
                        Text(
                            if (expiryMillis > 0L) "Expiry date: ${dateFormat.format(Date(expiryMillis))}"
                            else "Tap calendar icon to pick a specific date"
                        )
                    },
                    trailingIcon = {
                        IconButton(onClick = {
                            val cal = Calendar.getInstance().apply {
                                if (expiryMillis > 0L) timeInMillis = expiryMillis
                            }
                            DatePickerDialog(
                                context,
                                { _, y, m, d ->
                                    val picked = Calendar.getInstance().apply { set(y, m, d, 23, 59, 0) }
                                    expiryMillis = picked.timeInMillis
                                    daysText = TimeUnit.MILLISECONDS.toDays(
                                        picked.timeInMillis - System.currentTimeMillis()
                                    ).coerceAtLeast(0L).toString()
                                },
                                cal.get(Calendar.YEAR),
                                cal.get(Calendar.MONTH),
                                cal.get(Calendar.DAY_OF_MONTH)
                            ).apply {
                                datePicker.minDate = System.currentTimeMillis() - 1000L
                            }.show()
                        }) {
                            Icon(Icons.Default.Event, "Pick expiry date", tint = cs.primary)
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                )

                if (fieldError.isNotBlank()) {
                    Text(
                        text = fieldError,
                        color = palette.dangerFg,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold
                    )
                }

                SpPrimaryGradientButton(
                    text = "Confirm & add to batch list",
                    icon = Icons.Default.Check,
                    onClick = {
                        val parsedQty = qty.toDoubleOrNull()
                        if (parsedQty == null || parsedQty <= 0.0) {
                            fieldError = "Please enter a valid quantity greater than 0."
                            return@SpPrimaryGradientButton
                        }
                        val targetId = ingredient.ingredientId ?: return@SpPrimaryGradientButton
                        vm.stageItem(
                            ingredientId = targetId,
                            qty = parsedQty,
                            unit = unit.ifBlank { "pcs" },
                            location = location.ifBlank { "Pantry" },
                            expiredDate = expiryMillis,
                            userId = currentUserId
                        )
                        configuringIngredient = null
                    }
                )
            }
        }
    }

    // ========================================================================
    // BOTTOM SHEET 2: QUICK CREATE INGREDIENT IN CATALOGUE
    // ========================================================================
    if (showCreateSheet) {
        var newName by remember { mutableStateOf(searchQuery.trim()) }
        var newCategory by remember { mutableStateOf("Vegetable") }
        var newWeight by remember { mutableStateOf("1") }
        var newUnit by remember { mutableStateOf("pcs") }
        var createError by remember { mutableStateOf("") }

        ModalBottomSheet(
            onDismissRequest = { showCreateSheet = false },
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = cs.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Create new ingredient",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = cs.onSurface
                )

                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it.take(100); createError = "" },
                    label = { Text("Ingredient name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                )

                CompactDropdownField(
                    label = "Category",
                    value = newCategory,
                    options = listOf("Vegetable", "Fruit", "Meat", "Dairy", "Grain", "Spice", "Other"),
                    onSelected = { newCategory = it }
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
                    OutlinedTextField(
                        value = newWeight,
                        onValueChange = { newWeight = it.take(12); createError = "" },
                        label = { Text("Default qty *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    )
                    Box(Modifier.weight(1f)) {
                        CompactDropdownField(
                            label = "Unit",
                            value = newUnit,
                            options = listOf("g", "kg", "mL", "L", "pcs", "pack", "bag", "carton", "bunch"),
                            onSelected = { newUnit = it }
                        )
                    }
                }

                if (createError.isNotBlank()) {
                    Text(
                        text = createError,
                        color = palette.dangerFg,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold
                    )
                }

                SpPrimaryGradientButton(
                    text = "Create ingredient",
                    icon = Icons.Default.Add,
                    onClick = {
                        val cleanName = newName.trim()
                        val parsedW = newWeight.toDoubleOrNull()
                        when {
                            cleanName.length < 2 -> createError = "Ingredient name must be at least 2 characters."
                            allIngredients.any { it.ingredientName.equals(cleanName, ignoreCase = true) } ->
                                createError = "\"$cleanName\" already exists in the catalogue."
                            parsedW == null || parsedW <= 0.0 ->
                                createError = "Default quantity must be greater than 0."
                            else -> {
                                vm.createNewIngredient(cleanName, newCategory, parsedW, newUnit) { created ->
                                    newlyCreatedIngredient = created
                                    showCreateSheet = false
                                    showCreateAgainPrompt = true
                                    searchQuery = ""
                                }
                            }
                        }
                    }
                )
            }
        }
    }

    if (showCreateAgainPrompt) {
        AlertDialog(
            onDismissRequest = { showCreateAgainPrompt = false },
            title = { Text("Ingredient created", fontWeight = FontWeight.Bold) },
            text = { Text("Would you like to add \"${newlyCreatedIngredient?.ingredientName ?: "this ingredient"}\" to your pantry now, or create another?") },
            confirmButton = {
                TextButton(onClick = {
                    showCreateAgainPrompt = false
                    configuringIngredient = newlyCreatedIngredient
                }) { Text("Add to pantry", color = cs.primary, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = {
                    showCreateAgainPrompt = false
                    showCreateSheet = true
                }) { Text("Create another") }
            }
        )
    }
}

/**
 * Reusable action row for the Manage Ingredient bottom sheet.
 */
@Composable
private fun ManageActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    iconTint: androidx.compose.ui.graphics.Color,
    containerColor: androidx.compose.ui.graphics.Color,
    titleColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyMedium,
                    color = titleColor
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}