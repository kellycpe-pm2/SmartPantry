package com.example.smartpantry.Screen.IngredientUI

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.smartpantry.Ai.IngredientAiAssistantDialog
import com.example.smartpantry.community.RecipePhoto
import com.example.smartpantry.community.quantityText
import com.example.smartpantry.hardware.rememberCameraCapture
import com.example.smartpantry.hardware.rememberGalleryPicker
import com.example.smartpantry.viewmodel.IngredientViewModel

// ============================================================================
// EDIT INGREDIENT SCREEN (Redesigned to match CreateIngredientScreen)
// ============================================================================
// Layout & Sections:
//  1. Top Header: Circular back button + "Edit ingredient" / "Updates catalogue item"
//     + solid dark teal pill "AI Assist" button on the right.
//  2. Outer rounded white form container card (`RoundedCornerShape(26.dp)`).
//  3. "Ingredient Photo (optional)" soft mint-tinted card with thumbnail preview,
//     solid teal "Gallery" button, outlined "Camera" button, and helper subtitle.
//  4. "Ingredient Name *" with inline duplicate & length validation.
//  5. Two-column row: "Category" & "Default Storage" dropdowns.
//  6. Two-column row: "Default Quantity *" & "Default Unit *" dropdown.
//  7. Two-column row: "Min Shelf Life (days)" & "Max Shelf Life (days)".
//  8. "Storage Advice" multi-line text field.
//  9. Visibility toggle card ("Private Personal Ingredient" / "Published Community Ingredient").
// 10. Full-width "Save Changes" gradient CTA button.
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditIngredientScreen(
    ingredientId: Long,
    onBackClick: () -> Unit,
    vm: IngredientViewModel = viewModel()
) {
    val cs = MaterialTheme.colorScheme
    val palette = spSemanticPalette()

    val ingredients by vm.ingredients.collectAsState()
    val aiState by vm.uiState.collectAsState()
    val original = remember(ingredients, ingredientId) {
        ingredients.find { it.ingredientId == ingredientId }
    }

    val unitOptions = listOf("pcs", "g", "kg", "mL", "L", "pack", "bag", "carton", "bunch")
    val categoryOptions = listOf(
        "Vegetables",
        "Fruits",
        "Meat & Poultry",
        "Seafood",
        "Dairy & Eggs",
        "Grains & Staples",
        "Condiments",
        "Other"
    )
    val storageOptions = listOf("Fridge", "Freezer", "Pantry")

    // Helper to normalize legacy singular categories into the new dropdown options
    fun normalizeCategory(raw: String?): String {
        return when (raw?.trim()?.lowercase()) {
            "vegetable", "vegetables" -> "Vegetables"
            "fruit", "fruits" -> "Fruits"
            "meat", "meat & poultry" -> "Meat & Poultry"
            "seafood" -> "Seafood"
            "dairy", "dairy & eggs" -> "Dairy & Eggs"
            "grain", "grains & staples" -> "Grains & Staples"
            "spice", "condiments" -> "Condiments"
            "other" -> "Other"
            else -> raw?.takeIf { it.isNotBlank() } ?: "Vegetables"
        }
    }

    fun inferStorage(cat: String): String {
        return when (cat.lowercase()) {
            "meat & poultry", "meat", "seafood" -> "Freezer"
            "vegetables", "vegetable", "fruits", "fruit", "dairy & eggs", "dairy" -> "Fridge"
            else -> "Pantry"
        }
    }

    var name by remember(original) { mutableStateOf(original?.ingredientName.orEmpty()) }
    var category by remember(original) { mutableStateOf(normalizeCategory(original?.category)) }
    var defaultStorage by remember(original) { mutableStateOf(inferStorage(normalizeCategory(original?.category))) }
    var weight by remember(original) {
        mutableStateOf(original?.weight?.takeIf { it > 0.0 }?.let { quantityText(it) } ?: "1")
    }
    var unit by remember(original) { mutableStateOf(original?.unit?.ifBlank { "pcs" } ?: "pcs") }
    var minExpiry by remember(original) {
        mutableStateOf(original?.minExpiredDuration?.toInt()?.takeIf { it > 0 }?.toString().orEmpty())
    }
    var maxExpiry by remember(original) {
        mutableStateOf(original?.maxExpiredDuration?.toInt()?.takeIf { it > 0 }?.toString().orEmpty())
    }
    var description by remember(original) { mutableStateOf(original?.description.orEmpty()) }
    var imagePath by remember(original) {
        mutableStateOf(original?.localImagePath?.takeIf { it.isNotBlank() } ?: original?.image.orEmpty())
    }
    var isPrivate by remember(original) { mutableStateOf(original?.isPublish != true) }

    var isSaving by remember { mutableStateOf(false) }
    var nameError by remember { mutableStateOf<String?>(null) }
    var quantityError by remember { mutableStateOf<String?>(null) }
    var shelfLifeError by remember { mutableStateOf<String?>(null) }
    var generalError by remember { mutableStateOf<String?>(null) }

    fun handleCategorySelected(selectedCategory: String) {
        category = selectedCategory
        defaultStorage = inferStorage(selectedCategory)
    }

    val openCamera = rememberCameraCapture { uri: Uri ->
        imagePath = uri.toString()
        vm.onImagePicked(uri.toString())
    }
    val openGallery = rememberGalleryPicker { uri: Uri ->
        imagePath = uri.toString()
        vm.onImagePicked(uri.toString())
    }

    // AI Assistant Dialog (syncs current ingredient fields on open & applies back on confirm)
    if (aiState.aiDialogVisible) {
        IngredientAiAssistantDialog(
            state = aiState,
            onDismiss = vm::closeAiAssistant,
            onSelectTab = vm::setAiTab,
            onGenerate = vm::requestAiSuggestions,
            onApply = {
                vm.applyAiSuggestion()
                val updatedAi = vm.uiState.value
                if (updatedAi.ingredientName.isNotBlank()) name = updatedAi.ingredientName
                if (updatedAi.category.isNotBlank()) handleCategorySelected(normalizeCategory(updatedAi.category))
                if (updatedAi.quantityText.isNotBlank()) weight = updatedAi.quantityText
                if (updatedAi.unit.isNotBlank()) unit = updatedAi.unit
                if (updatedAi.minExpiryDays.isNotBlank()) minExpiry = updatedAi.minExpiryDays
                if (updatedAi.maxExpiryDays.isNotBlank()) maxExpiry = updatedAi.maxExpiryDays
                if (updatedAi.description.isNotBlank()) description = updatedAi.description
                nameError = null
                quantityError = null
                shelfLifeError = null
            },
            onChatInputChange = vm::onAiChatInputChange,
            onSendChat = vm::sendAiChatMessage
        )
    }

    generalError?.let { msg ->
        AlertDialog(
            onDismissRequest = { generalError = null },
            icon = { Icon(Icons.Default.Info, null, tint = palette.dangerFg) },
            title = { Text("Couldn't save changes", fontWeight = FontWeight.Bold) },
            text = { Text(msg) },
            confirmButton = {
                TextButton(onClick = { generalError = null }) {
                    Text("OK", color = cs.primary, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    fun validateForm(): Boolean {
        val cleanName = name.trim()
        nameError = when {
            cleanName.isBlank() -> "Ingredient name is required."
            cleanName.length < 2 -> "Ingredient name must be at least 2 characters."
            cleanName.length > 100 -> "Ingredient name cannot exceed 100 characters."
            ingredients.any {
                it.ingredientId != ingredientId &&
                        it.ingredientName.trim().equals(cleanName, ignoreCase = true)
            } -> "Another ingredient named \"$cleanName\" already exists."
            else -> null
        }

        val parsedQty = weight.trim().toDoubleOrNull()
        quantityError = when {
            weight.isBlank() -> "Default quantity is required."
            parsedQty == null || parsedQty.isNaN() -> "Enter a valid numeric quantity."
            parsedQty <= 0.0 -> "Default quantity must be greater than 0."
            parsedQty > 100000.0 -> "Default quantity cannot exceed 100,000."
            else -> null
        }

        val minD = minExpiry.trim().toIntOrNull()
        val maxD = maxExpiry.trim().toIntOrNull()
        shelfLifeError = when {
            minExpiry.isNotBlank() && (minD == null || minD < 1) -> "Min shelf life must be at least 1 day."
            maxExpiry.isNotBlank() && (maxD == null || maxD < 1) -> "Max shelf life must be at least 1 day."
            minD != null && maxD != null && maxD < minD -> "Max shelf life ($maxD d) must be ≥ min ($minD d)."
            maxD != null && maxD > 3650 -> "Shelf life cannot exceed 3,650 days."
            else -> null
        }

        return nameError == null && quantityError == null && shelfLifeError == null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(cs.background)
    ) {
        // 1. Top Header Bar matching CreateIngredientScreen
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = cs.surfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onBackClick)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = cs.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Edit ingredient",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = cs.onSurface
                )
                Text(
                    text = "Updates catalogue item",
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant
                )
            }

            // Solid Teal Pill "AI Assist" Button
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = cs.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(enabled = !isSaving && original != null) {
                        vm.onNameChange(name)
                        vm.onCategoryChange(category)
                        vm.onQuantityChange(weight)
                        vm.onUnitChange(unit)
                        vm.onMinExpiryChange(minExpiry)
                        vm.onMaxExpiryChange(maxExpiry)
                        vm.onDescriptionChange(description)
                        vm.openAiAssistant()
                    }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = cs.onPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "AI Assist",
                        color = cs.onPrimary,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        if (original == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = cs.primary)
            }
            return@Column
        }

        // 2. Scrollable Main Form Card
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = cs.surface,
                border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.8f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Section A: Ingredient Photo (optional)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Ingredient Photo (optional)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = cs.onSurface
                        )

                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = cs.surfaceVariant.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.7f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(66.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(cs.surface)
                                        .border(1.dp, cs.outlineVariant, RoundedCornerShape(14.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (imagePath.isNotBlank()) {
                                        RecipePhoto(
                                            url = imagePath,
                                            modifier = Modifier.fillMaxSize(),
                                            recipeFallback = false
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.Image,
                                            contentDescription = "No image selected",
                                            tint = cs.onSurfaceVariant.copy(alpha = 0.6f),
                                            modifier = Modifier.size(26.dp)
                                        )
                                    }
                                }

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        // Solid Dark Teal Gallery Button
                                        Surface(
                                            shape = RoundedCornerShape(11.dp),
                                            color = cs.primary,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(11.dp))
                                                .clickable(enabled = !isSaving) { openGallery() }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.PhotoLibrary,
                                                    contentDescription = null,
                                                    tint = cs.onPrimary,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                                Text(
                                                    text = "Gallery",
                                                    color = cs.onPrimary,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }

                                        // Outlined White Camera Button
                                        Surface(
                                            shape = RoundedCornerShape(11.dp),
                                            color = cs.surface,
                                            border = BorderStroke(1.dp, cs.outlineVariant),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(11.dp))
                                                .clickable(enabled = !isSaving) { openCamera() }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.PhotoCamera,
                                                    contentDescription = null,
                                                    tint = cs.onSurface,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                                Text(
                                                    text = "Camera",
                                                    color = cs.onSurface,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }

                                    Text(
                                        text = "Supports JPG/PNG from gallery or camera",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.onSurfaceVariant,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }

                    // Section B: Ingredient Name *
                    EditLabeledTextField(
                        label = "Ingredient Name *",
                        value = name,
                        onValueChange = { name = it.take(100); nameError = null },
                        placeholder = "e.g. Kangkung (Water Spinach)",
                        errorText = nameError
                    )

                    // Section C: Category & Default Storage (2 Columns)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            LabeledDropdownField(
                                label = "Category",
                                value = category.ifBlank { "Vegetables" },
                                options = categoryOptions,
                                onSelected = ::handleCategorySelected
                            )
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            LabeledDropdownField(
                                label = "Default Storage",
                                value = defaultStorage,
                                options = storageOptions,
                                onSelected = { defaultStorage = it }
                            )
                        }
                    }

                    // Section D: Default Quantity * & Default Unit * (2 Columns)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            EditLabeledTextField(
                                label = "Default Quantity *",
                                value = weight,
                                onValueChange = { weight = it.take(12); quantityError = null },
                                placeholder = "1",
                                keyboardType = KeyboardType.Decimal,
                                errorText = quantityError
                            )
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            LabeledDropdownField(
                                label = "Default Unit *",
                                value = unit.ifBlank { "pcs" },
                                options = unitOptions,
                                onSelected = { unit = it }
                            )
                        }
                    }

                    // Section E: Min Shelf Life (days) & Max Shelf Life (days) (2 Columns)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                EditLabeledTextField(
                                    label = "Min Shelf Life (days)",
                                    value = minExpiry,
                                    onValueChange = {
                                        minExpiry = it.filter(Char::isDigit).take(4)
                                        shelfLifeError = null
                                    },
                                    placeholder = "5",
                                    keyboardType = KeyboardType.Number,
                                    isErrorOverride = shelfLifeError != null
                                )
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                EditLabeledTextField(
                                    label = "Max Shelf Life (days)",
                                    value = maxExpiry,
                                    onValueChange = {
                                        maxExpiry = it.filter(Char::isDigit).take(4)
                                        shelfLifeError = null
                                    },
                                    placeholder = "10",
                                    keyboardType = KeyboardType.Number,
                                    isErrorOverride = shelfLifeError != null
                                )
                            }
                        }
                        shelfLifeError?.let { err ->
                            Text(
                                text = err,
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.dangerFg,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    // Section F: Storage Advice
                    EditLabeledTextField(
                        label = "Storage Advice",
                        value = description,
                        onValueChange = {
                            description = com.example.smartpantry.Screen.CommunityScreen.cleanInput(it, 1000, 8)
                        },
                        placeholder = "e.g. Wrap in damp paper towel inside crisper drawer",
                        singleLine = false,
                        minLines = 3
                    )

                    // Section G: Private / Published Ingredient Toggle Card
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = cs.surfaceVariant.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.7f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isPrivate) "Private Personal Ingredient" else "Published Community Ingredient",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = cs.onSurface
                                )
                                Text(
                                    text = if (isPrivate) {
                                        "Only visible in your own account"
                                    } else {
                                        "Shared with all SmartPantry members"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = isPrivate,
                                onCheckedChange = { isPrivate = it },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = cs.primary,
                                    uncheckedThumbColor = Color.White,
                                    uncheckedTrackColor = cs.outlineVariant
                                )
                            )
                        }
                    }
                }
            }

            // Primary Save Changes CTA Button
            SpPrimaryGradientButton(
                text = "Save Changes",
                icon = Icons.Default.Check,
                isLoading = isSaving,
                enabled = !isSaving && name.isNotBlank(),
                onClick = {
                    if (!validateForm()) return@SpPrimaryGradientButton
                    val targetId = original.ingredientId ?: return@SpPrimaryGradientButton
                    isSaving = true
                    val updated = original.copy(
                        ingredientName = name.trim(),
                        category = category.trim().takeIf { it.isNotEmpty() },
                        weight = weight.trim().toDoubleOrNull(),
                        unit = unit.trim().takeIf { it.isNotEmpty() },
                        description = description.trim().takeIf { it.isNotEmpty() },
                        localImagePath = if (
                            imagePath.startsWith("content://") ||
                            imagePath.startsWith("file://") ||
                            imagePath.startsWith("/")
                        ) {
                            imagePath
                        } else {
                            original.localImagePath
                        },
                        minExpiredDuration = minExpiry.trim().toShortOrNull(),
                        maxExpiredDuration = maxExpiry.trim().toShortOrNull(),
                        isPublish = !isPrivate,
                        updateAt = System.currentTimeMillis()
                    )
                    vm.updateIngredient(targetId, updated)
                    onBackClick()
                }
            )

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun EditLabeledTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String = "",
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
    minLines: Int = 1,
    errorText: String? = null,
    isErrorOverride: Boolean = false
) {
    val cs = MaterialTheme.colorScheme
    val hasError = errorText != null || isErrorOverride
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.ExtraBold,
            color = cs.onSurface
        )
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            minLines = minLines,
            maxLines = if (singleLine) 1 else 5,
            isError = hasError,
            supportingText = errorText?.let { err ->
                {
                    Text(
                        text = err,
                        color = cs.error,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            },
            placeholder = {
                if (placeholder.isNotBlank()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant.copy(alpha = 0.65f)
                    )
                }
            },
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = cs.surface,
                unfocusedContainerColor = cs.surface,
                focusedBorderColor = cs.primary,
                unfocusedBorderColor = cs.outlineVariant,
                errorBorderColor = cs.error
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}