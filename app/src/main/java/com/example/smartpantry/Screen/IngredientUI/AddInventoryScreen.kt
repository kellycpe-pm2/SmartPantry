package com.example.smartpantry.Screen.InventoryUI

import android.app.DatePickerDialog
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.ui.zIndex
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.smartpantry.Ai.IngredientAiPriceCache
import com.example.smartpantry.Screen.CommunityScreen.RecipePhoto
import com.example.smartpantry.Screen.CommunityScreen.SmartPantrySectionHeader
import com.example.smartpantry.core.UnitConversionHelper
import com.example.smartpantry.Screen.IngredientUI.CommunityAlignedIngredientValidator
import com.example.smartpantry.Screen.IngredientUI.SpBottomToastBanner
import com.example.smartpantry.Screen.IngredientUI.SpPillBadge
import com.example.smartpantry.Screen.IngredientUI.SpPrimaryGradientButton
import com.example.smartpantry.Screen.IngredientUI.SpRecipeStyleSnackbar
import com.example.smartpantry.Screen.IngredientUI.spSemanticPalette
import com.example.smartpantry.model.Ingredient
import com.example.smartpantry.model.quantityText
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

private fun hasInternetConnection(context: Context): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return false
    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}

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
    var successMessage by remember { mutableStateOf<String?>(null) }
    var pendingDeleteIds by remember { mutableStateOf<Set<Long>>(emptySet()) }

    var configuringIngredient by remember { mutableStateOf<Ingredient?>(null) }
    var actionMenuIngredient by remember { mutableStateOf<Ingredient?>(null) }
    var detailSheetIngredient by remember { mutableStateOf<Ingredient?>(null) }
    var editingIngredient by remember { mutableStateOf<Ingredient?>(null) }
    var deleteConfirmIngredient by remember { mutableStateOf<Ingredient?>(null) }
    var publishConfirmTarget by remember { mutableStateOf<Pair<Ingredient, Boolean>?>(null) }
    var offlinePublishDialog by remember { mutableStateOf<String?>(null) }

    val currentUserId: String = remember { supabase.auth.currentUserOrNull()?.id ?: "" }
    val isOnline = remember(context) { hasInternetConnection(context) }

    val goToCreateIngredient: () -> Unit = {
        onCreateFullIngredientClick?.invoke()
    }

    LaunchedEffect(successMessage) {
        if (successMessage != null) {
            delay(3000L)
            successMessage = null
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            searchQuery = ""
            visFilter = "All"
            successMessage = null
            pendingDeleteIds = emptySet()
            configuringIngredient = null
            actionMenuIngredient = null
            detailSheetIngredient = null
            editingIngredient = null
            deleteConfirmIngredient = null
            publishConfirmTarget = null
            offlinePublishDialog = null
            stagedItems.toList().forEach { vm.removeStagedItem(it) }
        }
    }

    val filteredIngredients = remember(allIngredients, searchQuery, visFilter, pendingDeleteIds) {
        allIngredients.filter { ing ->
            val notPendingDelete = ing.ingredientId !in pendingDeleteIds
            val matchS = searchQuery.isBlank() ||
                    ing.ingredientName.contains(searchQuery, ignoreCase = true) ||
                    (ing.category ?: "").contains(searchQuery, ignoreCase = true)
            val matchVis = when (visFilter) {
                "Published" -> ing.isPublish == true
                "Private" -> ing.isPublish != true
                else -> true
            }
            notPendingDelete && matchS && matchVis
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
                successMessage = "Catalogue refreshed."
            } finally {
                isRefreshing = false
            }
        }
    }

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
                successMessage = message
            } catch (e: Exception) {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar("Failed to update: ${e.localizedMessage ?: "Unknown error"}")
            }
        }
    }

    val performTogglePublish: (Ingredient, Boolean) -> Unit = { target, makePublic ->
        val targetId = target.ingredientId
        val isOnline = hasInternetConnection(context)

        if (makePublic && !isOnline) {
            offlinePublishDialog = "Cannot publish to community because there is no internet connection."
        } else if (targetId == null) {
            coroutineScope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar("Ingredient ID is missing.")
            }
        } else {
            coroutineScope.launch {
                try {
                    val updated = target.copy(isPublish = makePublic)
                    if (onTogglePublish != null) {
                        onTogglePublish(updated, makePublic)
                    } else if (onUpdateIngredient != null) {
                        onUpdateIngredient(updated)
                    } else {
                        ingredientVm.updateIngredient(targetId, updated)
                    }

                    if (makePublic && isOnline) {
                        delay(250)
                        vm.refreshData()
                        ingredientVm.refreshIngredients(force = true)
                    }

                    successMessage = if (makePublic) {
                        "\"${target.ingredientName}\" is now published to community."
                    } else {
                        "\"${target.ingredientName}\" is now private."
                    }
                } catch (e: Exception) {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar("Failed to change visibility: ${e.localizedMessage ?: "Unknown error"}")
                }
            }
        }
    }
    val performDeleteIngredient: (Ingredient) -> Unit = { target ->
        val id = target.ingredientId
        if (id != null) {
            coroutineScope.launch {
                val removedStaged = stagedItems.filter { it.ingredientId == id }
                removedStaged.forEach { vm.removeStagedItem(it) }
                pendingDeleteIds = pendingDeleteIds + id

                snackbarHostState.currentSnackbarData?.dismiss()
                val result = snackbarHostState.showSnackbar(
                    message = "Deleted \"${target.ingredientName}\"",
                    actionLabel = "Undo",
                    withDismissAction = true,
                    duration = SnackbarDuration.Long
                )

                if (result == SnackbarResult.ActionPerformed) {
                    pendingDeleteIds = pendingDeleteIds - id
                    removedStaged.forEach { staged ->
                        vm.stageItem(
                            ingredientId = staged.ingredientId,
                            qty = staged.quantity ?: 1.0,
                            unit = staged.quantityUnit.orEmpty().ifBlank { "pcs" },
                            location = staged.locationStorage.orEmpty().ifBlank { "Pantry" },
                            expiredDate = staged.expiredDate,
                            userId = currentUserId,
                            ingredientUserPurchaseCost =
                                staged.ingredientUserUnitPrice?.let { price ->
                                    price * (staged.quantity ?: 1.0)
                                }
                        )
                    }
                    successMessage = "Restored \"${target.ingredientName}\"."
                } else {
                    try {
                        if (onDeleteIngredient != null) {
                            onDeleteIngredient(id)
                        } else {
                            ingredientVm.deleteIngredient(id)
                        }
                        delay(250)
                        vm.refreshData()
                        ingredientVm.refreshIngredients(force = true)
                        successMessage = "Permanently deleted \"${target.ingredientName}\"."
                    } catch (e: Exception) {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar("Failed to delete: ${e.localizedMessage ?: "Unknown error"}")
                    } finally {
                        pendingDeleteIds = pendingDeleteIds - id
                    }
                }
            }
        }
    }

    if (offlinePublishDialog != null) {
        AlertDialog(
            onDismissRequest = { offlinePublishDialog = null },
            icon = { Icon(Icons.Default.WifiOff, null, tint = palette.dangerFg) },
            title = { Text("Cannot Publish Offline", fontWeight = FontWeight.Bold) },
            text = { Text(offlinePublishDialog.orEmpty()) },
            confirmButton = {
                TextButton(onClick = { offlinePublishDialog = null }) {
                    Text("OK", fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    val hasActiveSnackbar = snackbarHostState.currentSnackbarData != null
    val hasVisibleToast = !hasActiveSnackbar && !successMessage.isNullOrBlank()
    val hasBottomSaveBar = stagedItems.isNotEmpty()
    val overlayBottomPadding = if (hasBottomSaveBar) 88.dp else 16.dp
    val saveBarBottomPadding = if (hasActiveSnackbar || hasVisibleToast) 84.dp else 12.dp

    Scaffold(
        containerColor = cs.background,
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
            if (hasBottomSaveBar) {
                Surface(
                    shadowElevation = 10.dp,
                    color = cs.surface,
                    border = BorderStroke(1.dp, cs.outlineVariant)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = saveBarBottomPadding)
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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(cs.background)
                .padding(innerPadding)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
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
                        item(span = { GridItemSpan(2) }) {
                            Text(
                                text = "Tap to add batch · Long-press any ingredient to view details",
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                        }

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

                                if (onCreateFullIngredientClick != null) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = cs.surfaceVariant,
                                        border = BorderStroke(1.dp, cs.outlineVariant),
                                        modifier = Modifier.clickable(onClick = goToCreateIngredient)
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
                        }

                        if (searchQuery.isNotBlank() && !exactMatchExists && onCreateFullIngredientClick != null) {
                            item(span = { GridItemSpan(2) }) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = cs.primaryContainer.copy(alpha = 0.65f),
                                    border = BorderStroke(1.dp, cs.primary),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable(onClick = goToCreateIngredient)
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
                                                text = "Open ingredient creation screen",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = cs.onPrimaryContainer.copy(alpha = 0.8f)
                                            )
                                        }
                                        Icon(Icons.Default.ChevronRight, null, tint = cs.onPrimaryContainer)
                                    }
                                }
                            }
                        }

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
                                                        onClick = {
                                                            vm.removeStagedItem(staged)
                                                            coroutineScope.launch {
                                                                snackbarHostState.currentSnackbarData?.dismiss()
                                                                val result = snackbarHostState.showSnackbar(
                                                                    message = "Removed \"${ing?.ingredientName ?: "item"}\" from batch",
                                                                    actionLabel = "Undo",
                                                                    duration = SnackbarDuration.Short
                                                                )
                                                                if (result == SnackbarResult.ActionPerformed) {
                                                                    vm.stageItem(
                                                                        ingredientId = staged.ingredientId,
                                                                        qty = staged.quantity ?: 1.0,
                                                                        unit = staged.quantityUnit.orEmpty().ifBlank { "pcs" },
                                                                        location = staged.locationStorage.orEmpty().ifBlank { "Pantry" },
                                                                        expiredDate = staged.expiredDate,
                                                                        userId = currentUserId,
                                                                        ingredientUserPurchaseCost =
                                                                            staged.ingredientUserUnitPrice?.let { price ->
                                                                                price * (staged.quantity ?: 1.0)
                                                                            }
                                                                    )
                                                                    successMessage = "Restored \"${ing?.ingredientName ?: "item"}\" to batch."
                                                                }
                                                            }
                                                        },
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
                                        if (onCreateFullIngredientClick != null) {
                                            Spacer(Modifier.height(4.dp))
                                            SpPrimaryGradientButton(
                                                text = "Create Ingredient",
                                                icon = Icons.Default.Add,
                                                onClick = goToCreateIngredient,
                                                modifier = Modifier.widthIn(max = 210.dp)
                                            )
                                        }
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
                                                    val publishBlockedOffline = !isPublic && !isOnline
                                                    Surface(
                                                        shape = RoundedCornerShape(6.dp),
                                                        color = when {
                                                            isPublic -> cs.surfaceVariant
                                                            publishBlockedOffline -> cs.surfaceVariant.copy(alpha = 0.65f)
                                                            else -> palette.accentChipBg
                                                        },
                                                        border = BorderStroke(
                                                            1.dp,
                                                            when {
                                                                isPublic -> cs.outlineVariant
                                                                publishBlockedOffline -> cs.outlineVariant
                                                                else -> cs.primary
                                                            }
                                                        ),
                                                        modifier = Modifier.clickable {
                                                            if (isPublic) {
                                                                actionMenuIngredient = ing
                                                            } else if (!hasInternetConnection(context)) {
                                                                offlinePublishDialog = "Cannot publish to community because there is no internet connection."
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
                                                            color = when {
                                                                isPublic -> cs.onSurfaceVariant
                                                                publishBlockedOffline -> cs.onSurfaceVariant
                                                                else -> palette.accentChipFg
                                                            }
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

                        if (onCreateFullIngredientClick != null) {
                            item(span = { GridItemSpan(2) }) {
                                OutlinedButton(
                                    onClick = goToCreateIngredient,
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

            AnimatedVisibility(
                visible = hasVisibleToast,
                enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .zIndex(24f)
                    .padding(start = 16.dp, end = 16.dp, bottom = overlayBottomPadding)
                    .navigationBarsPadding()
            ) {
                SpBottomToastBanner(
                    message = successMessage.orEmpty(),
                    palette = palette,
                    onDismiss = { successMessage = null }
                )
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .zIndex(25f)
                    .padding(start = 16.dp, end = 16.dp, bottom = overlayBottomPadding)
                    .navigationBarsPadding()
            ) { data ->
                SpRecipeStyleSnackbar(data = data, palette = palette)
            }
        }
    }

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
                    subtitle = if (isPublic) "Hide from shared catalogue"
                    else if (!isOnline) "Blocked offline — no internet connection"
                    else "Share with other SmartPantry users",
                    iconTint = if (isPublic) palette.warnFg else cs.primary,
                    containerColor = if (isPublic) palette.warnBg.copy(alpha = 0.55f) else cs.surfaceVariant,
                    onClick = {
                        actionMenuIngredient = null
                        if (!isPublic && !hasInternetConnection(context)) {
                            offlinePublishDialog = "Cannot publish to community because there is no internet connection."
                        } else {
                            publishConfirmTarget = menuIng to !isPublic
                        }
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
                                if (!isPublic && !hasInternetConnection(context)) {
                                    offlinePublishDialog = "Cannot publish to community because there is no internet connection."
                                } else {
                                    publishConfirmTarget = detailIng to !isPublic
                                }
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

                if (editError.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = palette.dangerBg,
                        border = BorderStroke(1.dp, palette.dangerFg.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.ErrorOutline, null, tint = palette.dangerFg, modifier = Modifier.size(18.dp))
                            Text(
                                text = editError,
                                color = palette.dangerFg,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = editName,
                    onValueChange = { editName = CommunityAlignedIngredientValidator.sanitizeName(it); editError = "" },
                    label = { Text("Ingredient name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                )

                CompactDropdownField(
                    label = "Category",
                    value = editCategory,
                    options = listOf(
                        "Vegetable",
                        "Fruit",
                        "Meat",
                        "Poultry",
                        "Seafood",
                        "Dairy & Eggs",
                        "Grains & Noodles",
                        "Legumes & Nuts",
                        "Oils & Fats",
                        "Spices & Herbs",
                        "Condiments & Sauces",
                        "Baking & Sweeteners",
                        "Canned & Jarred",
                        "Frozen Foods",
                        "Beverages",
                        "Other"
                    ),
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
                            options = listOf("g", "kg", "mL", "L", "pcs"),
                            onSelected = { newUnit ->
                                val converted = UnitConversionHelper.convert(
                                    amount = editWeight.trim().toDoubleOrNull() ?: 0.0,
                                    fromUnit = editUnit,
                                    toUnit = newUnit,
                                    unitWeight = targetIng.weight,
                                    unitWeightUnit = targetIng.unit
                                )
                                editWeight = if (converted != null && converted.isFinite())
                                    UnitConversionHelper.formatQuantity(converted)
                                else editWeight
                                editUnit = newUnit
                                editError = ""
                            }
                        )
                    }
                }

                OutlinedTextField(
                    value = editDescription,
                    onValueChange = { editDescription = CommunityAlignedIngredientValidator.sanitizeDescription(it); editError = "" },
                    label = { Text("Storage notes / description") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                )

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
                            onCheckedChange = { wantPublish ->
                                if (wantPublish && !hasInternetConnection(context)) {
                                    editIsPublish = false
                                    offlinePublishDialog = "Cannot publish to community because there is no internet connection."
                                } else {
                                    editIsPublish = wantPublish
                                }
                            }
                        )
                    }
                }

                SpPrimaryGradientButton(
                    text = "Update Ingredient",
                    icon = Icons.Default.Check,
                    onClick = {
                        if (editIsPublish && !hasInternetConnection(context)) {
                            editIsPublish = false
                            offlinePublishDialog = "Cannot publish to community because there is no internet connection."
                            return@SpPrimaryGradientButton
                        }
                        val check = CommunityAlignedIngredientValidator.validate(
                            rawName = editName,
                            rawQuantity = editWeight,
                            rawUnit = editUnit,
                            rawDescription = editDescription,
                            allowZero = false
                        )
                        val duplicate = allIngredients.any {
                            it.ingredientId != targetIng.ingredientId &&
                                    it.ingredientName.equals(check.name, ignoreCase = true)
                        }
                        when {
                            !check.isValid -> editError = check.nameError ?: check.quantityError ?: check.descriptionError ?: "Invalid input."
                            duplicate -> editError = "\"${check.name}\" already exists in the catalogue."
                            else -> {
                                val updated = targetIng.copy(
                                    ingredientName = check.name,
                                    category = editCategory,
                                    weight = check.quantityValue,
                                    unit = check.unit,
                                    description = check.description,
                                    isPublish = editIsPublish
                                )
                                editingIngredient = null
                                performUpdateIngredient(updated, "Successfully updated \"${check.name}\".")
                            }
                        }
                    }
                )
            }
        }
    }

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
                    text = "Remove \"${targetIng.ingredientName}\" from your ingredient catalogue? You can undo right after deleting."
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

    configuringIngredient?.let { ingredient ->
        PantryAddBatchSheet(
            ingredient = ingredient,
            currentUserId = currentUserId,
            onCancel = { configuringIngredient = null },
            onConfirm = { quantity, unit, location, expiry, cost ->
                val id = ingredient.ingredientId
                if (id == null) {
                    "Ingredient is unavailable."
                } else {
                    val computedDays = if (expiry > 0L) {
                        TimeUnit.MILLISECONDS.toDays((expiry - System.currentTimeMillis()).coerceAtLeast(0L)).toInt()
                    } else {
                        null
                    }
                    val stageError = vm.stageItem(
                        ingredientId = id,
                        qty = quantity,
                        unit = unit,
                        location = location,
                        expiredDate = expiry,
                        userId = currentUserId,
                        ingredientUserPurchaseCost = cost,
                        durationDays = computedDays
                    )
                    if (stageError == null) {
                        configuringIngredient = null
                        successMessage = "Staged ${quantityText(quantity)} $unit of \"${ingredient.ingredientName}\" ($location)."
                    }
                    stageError
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PantryAddBatchSheet(
    ingredient: Ingredient,
    currentUserId: String,
    onCancel: () -> Unit,
    initialQuantity: Double? = null,
    initialUnit: String? = null,
    initialTotalCost: Double? = null,
    confirmLabel: String = "Confirm & add to batch list",
    busy: Boolean = false,
    submitError: String? = null,
    showCancel: Boolean = false,
    onConfirm: (Double, String, String, Long, Double?) -> String?
) {
    val cs = MaterialTheme.colorScheme
    val palette = spSemanticPalette()
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val defaultQty = (initialQuantity ?: ingredient.weight)
        ?.takeIf { it > 0.0 }
        ?.let { quantityText(it) } ?: "1"

    var qty by remember(ingredient) { mutableStateOf(defaultQty) }
    var unit by remember(ingredient) {
        mutableStateOf((initialUnit ?: ingredient.unit)?.ifBlank { "pcs" } ?: "pcs")
    }

    val ingredientAiPriceSuggestion = remember(ingredient, currentUserId) {
        ingredient.ingredientId?.let { id ->
            IngredientAiPriceCache.get(userId = currentUserId, ingredientId = id)
        }
    }

    var ingredientUserPurchaseCost by remember(ingredient) {
        mutableStateOf(initialTotalCost?.let { String.format(Locale.US, "%.2f", it) }.orEmpty())
    }
    var ingredientUserUnknownCost by remember(ingredient) { mutableStateOf(false) }
    var ingredientUserCostManuallyEdited by remember(ingredient) { mutableStateOf(initialTotalCost != null) }

    LaunchedEffect(
        qty,
        unit,
        ingredientAiPriceSuggestion,
        ingredientUserUnknownCost,
        ingredientUserCostManuallyEdited
    ) {
        if (!ingredientUserCostManuallyEdited && !ingredientUserUnknownCost) {
            val suggestion = ingredientAiPriceSuggestion
            val enteredQty = qty.trim().toDoubleOrNull()

            ingredientUserPurchaseCost =
                if (
                    suggestion != null &&
                    suggestion.estimatedPurchaseCost != null &&
                    suggestion.unitQuantity.isFinite() &&
                    suggestion.unitQuantity > 0.0 &&
                    enteredQty != null &&
                    enteredQty.isFinite() &&
                    enteredQty > 0.0
                ) {
                    val convertedQty = UnitConversionHelper.convert(
                        amount = enteredQty,
                        fromUnit = unit,
                        toUnit = suggestion.unit
                    )

                    val estimatedCost = convertedQty?.let {
                        suggestion.estimatedPurchaseCost * (it / suggestion.unitQuantity)
                    }

                    if (estimatedCost != null && estimatedCost.isFinite() && estimatedCost >= 0.005) {
                        String.format(Locale.US, "%.2f", estimatedCost)
                    } else {
                        ""
                    }
                } else {
                    ""
                }
        }
    }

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
    var conversionNote by remember(ingredient) { mutableStateOf("") }
    val dateFormat = remember { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()) }
    val allUnits = remember { listOf("g", "kg", "mL", "L", "pcs") }

    ModalBottomSheet(
        onDismissRequest = { if (!busy) onCancel() },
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

            val visibleError = submitError ?: fieldError
            if (visibleError.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.dangerBg,
                    border = BorderStroke(1.dp, palette.dangerFg.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.ErrorOutline, null, tint = palette.dangerFg, modifier = Modifier.size(18.dp))
                        Text(
                            text = visibleError,
                            color = palette.dangerFg,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            ingredient.weight?.takeIf { it > 0.0 }?.let { w ->
                val u = ingredient.unit.orEmpty().ifBlank { "pcs" }
                Text(
                    text = "Unit reference: 1 count/pack unit = ${quantityText(w)} $u",
                    style = MaterialTheme.typography.labelMedium,
                    color = cs.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (ingredient.minExpiredDuration != null || ingredient.maxExpiredDuration != null) {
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
                                text = when {
                                    minD != null && maxD != null -> "Shelf life: $minD–${maxD}d"
                                    maxD != null -> "Max shelf life: ${maxD}d"
                                    else -> "Min shelf life: ${minD}d"
                                },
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
                                            fieldError = ""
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
                                            fieldError = ""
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
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
                OutlinedTextField(
                    value = qty,
                    onValueChange = { qty = it.take(12); fieldError = ""; conversionNote = "" },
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
                        options = allUnits,
                        onSelected = { newUnit ->
                            val rawAmount = qty.trim().toDoubleOrNull()
                            if (rawAmount != null && rawAmount.isFinite() && rawAmount > 0.0) {
                                val converted = UnitConversionHelper.convert(
                                    amount = rawAmount,
                                    fromUnit = unit,
                                    toUnit = newUnit,
                                    unitWeight = ingredient.weight,
                                    unitWeightUnit = ingredient.unit
                                )
                                if (converted != null && converted.isFinite()) {
                                    qty = UnitConversionHelper.formatQuantity(converted)
                                    conversionNote = ""
                                } else {
                                    conversionNote = "No unit weight set for $newUnit; enter quantity directly."
                                }
                            }
                            unit = newUnit
                            fieldError = ""
                        }
                    )
                }
            }

            if (conversionNote.isNotBlank()) {
                Text(
                    text = conversionNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant
                )
            }

            val parsedQtyNum = qty.trim().toDoubleOrNull()
            val equivalentLines = remember(qty, unit, ingredient.weight, ingredient.unit) {
                if (parsedQtyNum == null || !parsedQtyNum.isFinite() || parsedQtyNum <= 0.0) {
                    emptyList()
                } else {
                    allUnits
                        .filterNot { it.equals(unit, ignoreCase = true) }
                        .mapNotNull { target ->
                            val converted = UnitConversionHelper.convert(
                                amount = parsedQtyNum,
                                fromUnit = unit,
                                toUnit = target,
                                unitWeight = ingredient.weight,
                                unitWeightUnit = ingredient.unit
                            )
                            if (converted != null && converted.isFinite()) {
                                "${UnitConversionHelper.formatQuantity(converted)} $target"
                            } else {
                                null
                            }
                        }
                        .distinct()
                        .take(3)
                }
            }

            if (equivalentLines.isNotEmpty() && parsedQtyNum != null) {
                Text(
                    text = "${quantityText(parsedQtyNum)} $unit ≈ ${equivalentLines.joinToString(" · ")}",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }

            OutlinedTextField(
                value = ingredientUserPurchaseCost,
                onValueChange = {
                    ingredientUserPurchaseCost = it
                    ingredientUserCostManuallyEdited = true
                    fieldError = ""
                },
                label = { Text("Total estimated purchase cost (RM) *") },
                placeholder = { Text("e.g. 12.50") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                enabled = !ingredientUserUnknownCost,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                supportingText = {
                    if (
                        ingredientAiPriceSuggestion != null &&
                        !ingredientUserCostManuallyEdited &&
                        !ingredientUserUnknownCost &&
                        ingredientUserPurchaseCost.isNotBlank()
                    ) {
                        Text(
                            text = "AI-suggested estimate. Actual prices may vary.",
                            color = cs.primary
                        )
                    } else {
                        Text("Enter the total cost for the quantity above.")
                    }
                }
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Checkbox(
                    checked = ingredientUserUnknownCost,
                    onCheckedChange = {
                        ingredientUserUnknownCost = it
                        fieldError = ""
                    }
                )
                Text(
                    text = "I don't know the purchase cost",
                    style = MaterialTheme.typography.bodyMedium
                )
            }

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
                            .clickable { location = spot; fieldError = "" }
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

            OutlinedTextField(
                value = daysText,
                onValueChange = { input ->
                    val hasMinus = input.trimStart().startsWith("-")
                    val digits = input.filter(Char::isDigit).take(5)
                    daysText = if (hasMinus) "-$digits" else digits
                    fieldError = ""

                    if (hasMinus) {
                        fieldError = "Duration cannot be less than 0 (less than 0)."
                        expiryMillis = 0L
                        return@OutlinedTextField
                    }

                    val d = digits.toIntOrNull()
                    if (d != null) {
                        if (d > 3650) {
                            fieldError = "Duration cannot be greater than 3650 (greater than 3650)."
                        } else {
                            expiryMillis = Calendar.getInstance().apply {
                                add(Calendar.DAY_OF_YEAR, d)
                                set(Calendar.HOUR_OF_DAY, 23)
                                set(Calendar.MINUTE, 59)
                            }.timeInMillis
                        }
                    } else {
                        expiryMillis = 0L
                    }
                },
                label = { Text("Expires in (days)") },
                supportingText = {
                    Text(if (expiryMillis > 0L) "Expiry date: ${dateFormat.format(Date(expiryMillis))}" else "Enter 0–3650 days or tap calendar")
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
                                val diffDays = TimeUnit.MILLISECONDS.toDays(
                                    (picked.timeInMillis - System.currentTimeMillis()).coerceAtLeast(0L)
                                ).toInt()
                                daysText = diffDays.toString()
                                fieldError = ""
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

            SnackbarHost(hostState = snackbarHostState)

            SpPrimaryGradientButton(
                text = confirmLabel,
                enabled = !busy,
                isLoading = busy,
                icon = Icons.Default.Check,
                onClick = {
                    val rawDays = daysText.trim().toIntOrNull()
                    if (daysText.trim().startsWith("-") || (rawDays != null && rawDays < 0)) {
                        val msg = "Duration cannot be less than 0 (less than 0). Cannot add."
                        fieldError = msg
                        coroutineScope.launch {
                            snackbarHostState.currentSnackbarData?.dismiss()
                            snackbarHostState.showSnackbar(msg)
                        }
                        return@SpPrimaryGradientButton
                    }
                    if (rawDays != null && rawDays > 3650) {
                        val msg = "Duration cannot be greater than 3650 (greater than 3650). Cannot add."
                        fieldError = msg
                        coroutineScope.launch {
                            snackbarHostState.currentSnackbarData?.dismiss()
                            snackbarHostState.showSnackbar(msg)
                        }
                        return@SpPrimaryGradientButton
                    }

                    val batchCheck = CommunityAlignedIngredientValidator.validate(
                        rawName = ingredient.ingredientName,
                        rawQuantity = qty,
                        rawUnit = unit,
                        rawDescription = ingredient.description.orEmpty(),
                        allowZero = false
                    )
                    val parsedQty = batchCheck.quantityValue
                    if (!batchCheck.isValid || parsedQty == null || parsedQty <= 0.0) {
                        fieldError = batchCheck.quantityError ?: "Please enter a valid quantity greater than 0."
                        return@SpPrimaryGradientButton
                    }
                    val cleanUnit = batchCheck.unit
                    val cleanLoc = location.ifBlank { "Pantry" }
                    val purchaseCost =
                        if (ingredientUserUnknownCost) null
                        else ingredientUserPurchaseCost.trim().toDoubleOrNull()

                    if (!ingredientUserUnknownCost &&
                        (purchaseCost == null || !purchaseCost.isFinite() || purchaseCost < 0.0)
                    ) {
                        fieldError = "Enter a valid purchase cost or select unknown cost."
                        return@SpPrimaryGradientButton
                    }
                    onConfirm(parsedQty, cleanUnit, cleanLoc, expiryMillis, purchaseCost)?.let {
                        fieldError = it
                    }
                }
            )
            if (showCancel) {
                OutlinedButton(onClick = onCancel, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Text("Cancel")
                }
            }
        }
    }
}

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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompactDropdownField(
    label: String,
    value: String,
    options: List<String>,
    onSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    var expanded by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = cs.onSurface,
            maxLines = 1
        )
        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = !expanded },
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedTextField(
                value = value,
                onValueChange = {},
                readOnly = true,
                singleLine = true,
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = cs.surface,
                    unfocusedContainerColor = cs.surface,
                    focusedBorderColor = cs.primary,
                    unfocusedBorderColor = cs.outlineVariant
                ),
                modifier = Modifier
                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    .fillMaxWidth()
            )
            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option) },
                        onClick = {
                            onSelected(option)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}
