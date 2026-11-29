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
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.smartpantry.Ai.IngredientAiAssistantDialog
import com.example.smartpantry.community.RecipePhoto
import com.example.smartpantry.community.quantityText
import com.example.smartpantry.hardware.rememberCameraCapture
import com.example.smartpantry.hardware.rememberGalleryPicker
import com.example.smartpantry.viewmodel.IngredientViewModel

private fun convertCreateIngredientQuantity(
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

    val converted = when {
        cleanFrom.equals("g", ignoreCase = true) && cleanTo.equals("kg", ignoreCase = true) -> value / 1000.0
        cleanFrom.equals("kg", ignoreCase = true) && cleanTo.equals("g", ignoreCase = true) -> value * 1000.0
        cleanFrom.equals("mL", ignoreCase = true) && cleanTo.equals("L", ignoreCase = true) -> value / 1000.0
        cleanFrom.equals("L", ignoreCase = true) && cleanTo.equals("mL", ignoreCase = true) -> value * 1000.0
        else -> value
    }
    return quantityText(converted)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateIngredientScreen(
    onBackClick: () -> Unit,
    vm: IngredientViewModel = viewModel()
) {
    val cs = MaterialTheme.colorScheme
    val palette = spSemanticPalette()

    val state by vm.uiState.collectAsState()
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

    // No default values: saved across back navigation via rememberSaveable
    var name by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("") }
    var quantity by rememberSaveable { mutableStateOf("") }
    var unit by rememberSaveable { mutableStateOf("") }
    var minExpiry by rememberSaveable { mutableStateOf("") }
    var maxExpiry by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var imageUriText by rememberSaveable { mutableStateOf("") }
    var isPrivate by rememberSaveable { mutableStateOf(true) }

    var nameError by remember { mutableStateOf<String?>(null) }
    var categoryError by remember { mutableStateOf<String?>(null) }
    var quantityError by remember { mutableStateOf<String?>(null) }
    var unitError by remember { mutableStateOf<String?>(null) }
    var minExpiryError by remember { mutableStateOf<String?>(null) }
    var maxExpiryError by remember { mutableStateOf<String?>(null) }

    fun resetAllFields() {
        name = ""
        category = ""
        quantity = ""
        unit = ""
        minExpiry = ""
        maxExpiry = ""
        description = ""
        imageUriText = ""
        isPrivate = true
        nameError = null
        categoryError = null
        quantityError = null
        unitError = null
        minExpiryError = null
        maxExpiryError = null
        vm.clearError()
        vm.onNameChange("")
        vm.onCategoryChange("")
        vm.onQuantityChange("")
        vm.onUnitChange("")
        vm.onMinExpiryChange("")
        vm.onMaxExpiryChange("")
        vm.onDescriptionChange("")
        vm.onImagePicked("")
    }

    val openCamera = rememberCameraCapture { uri: Uri ->
        val uriStr = uri.toString()
        imageUriText = uriStr
        vm.onImagePicked(uriStr)
    }
    val openGallery = rememberGalleryPicker { uri: Uri ->
        val uriStr = uri.toString()
        imageUriText = uriStr
        vm.onImagePicked(uriStr)
    }

    LaunchedEffect(state.saved) {
        if (state.saved) {
            vm.consumeSaved()
            resetAllFields()
            onBackClick()
        }
    }

    if (state.aiDialogVisible) {
        IngredientAiAssistantDialog(
            state = state,
            onDismiss = vm::closeAiAssistant,
            onSelectTab = vm::setAiTab,
            onGenerate = vm::requestAiSuggestions,
            onApply = {
                vm.applyAiSuggestion()
                val updated = vm.uiState.value
                if (updated.ingredientName.isNotBlank()) name = updated.ingredientName
                if (updated.category.isNotBlank()) category = updated.category
                if (updated.quantityText.isNotBlank()) quantity = updated.quantityText
                if (updated.unit.isNotBlank()) unit = updated.unit
                if (updated.minExpiryDays.isNotBlank()) minExpiry = updated.minExpiryDays
                if (updated.maxExpiryDays.isNotBlank()) maxExpiry = updated.maxExpiryDays
                if (updated.description.isNotBlank()) description = updated.description
                nameError = null
                categoryError = null
                quantityError = null
                unitError = null
                minExpiryError = null
                maxExpiryError = null
            },
            onChatInputChange = vm::onAiChatInputChange,
            onSendChat = vm::sendAiChatMessage
        )
    }

    fun validateAndSubmit() {
        val cleanName = name.trim()
        nameError = when {
            cleanName.isBlank() -> "Required"
            cleanName.length < 2 -> "At least 2 chars"
            cleanName.length > 100 -> "Max 100 chars"
            else -> null
        }

        categoryError = if (category.isBlank()) "Required" else null

        val parsedQty = quantity.trim().toDoubleOrNull()
        quantityError = when {
            quantity.isBlank() -> "Required"
            parsedQty == null || parsedQty.isNaN() || !parsedQty.isFinite() -> "Invalid number"
            parsedQty <= 0.0 -> "Must be > 0"
            parsedQty > 100000.0 -> "Max 100,000"
            else -> null
        }

        unitError = if (unit.isBlank()) "Required" else null

        val minD = minExpiry.trim().toIntOrNull()
        val maxD = maxExpiry.trim().toIntOrNull()

        // Non-null required validation for both min and max shelf life
        minExpiryError = when {
            minExpiry.isBlank() -> "Min days required"
            minD == null || minD < 1 -> "Must be >= 1 day"
            minD > 3650 -> "Max 3,650 days"
            else -> null
        }

        maxExpiryError = when {
            maxExpiry.isBlank() -> "Max days required"
            maxD == null || maxD < 1 -> "Must be >= 1 day"
            maxD > 3650 -> "Max 3,650 days"
            minD != null && maxD < minD -> "Must be >= min ($minD)"
            else -> null
        }

        val isValid = nameError == null &&
                categoryError == null &&
                quantityError == null &&
                unitError == null &&
                minExpiryError == null &&
                maxExpiryError == null

        if (!isValid) return

        vm.onNameChange(cleanName)
        vm.onCategoryChange(category.trim())
        vm.onQuantityChange(quantity.trim())
        vm.onUnitChange(unit.trim())
        vm.onMinExpiryChange(minExpiry.trim())
        vm.onMaxExpiryChange(maxExpiry.trim())
        vm.onDescriptionChange(description.trim())
        if (imageUriText.isNotBlank()) vm.onImagePicked(imageUriText)
        vm.setPublishOnCreate(!isPrivate)
        vm.create()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(cs.background)
    ) {
        // 1. Top Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = cs.surfaceVariant,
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
                    text = "Create ingredient",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = cs.onSurface
                )
                Text(
                    text = "Catalogue item",
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant
                )
            }

            TextButton(
                onClick = ::resetAllFields,
                enabled = !state.isSaving
            ) {
                Text("Clear", fontWeight = FontWeight.SemiBold)
            }

            FilledTonalButton(
                onClick = {
                    vm.onNameChange(name)
                    vm.onCategoryChange(category)
                    vm.onQuantityChange(quantity)
                    vm.onUnitChange(unit)
                    vm.onMinExpiryChange(minExpiry)
                    vm.onMaxExpiryChange(maxExpiry)
                    vm.onDescriptionChange(description)
                    vm.openAiAssistant()
                },
                enabled = !state.isSaving,
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text("AI", fontWeight = FontWeight.SemiBold)
            }
        }

        state.error?.let { msg ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = palette.dangerBg,
                border = BorderStroke(1.dp, palette.dangerFg.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.ErrorOutline, null, tint = palette.dangerFg, modifier = Modifier.size(18.dp))
                    Text(
                        text = msg,
                        color = palette.dangerFg,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { vm.clearError() }, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Default.Close, "Dismiss", tint = palette.dangerFg, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        // 2. Scrollable Balanced Form Card
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = cs.surface,
                border = BorderStroke(1.dp, cs.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Photo row
                    val previewUrl = imageUriText.ifBlank { state.imagePath.orEmpty() }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(cs.surfaceVariant)
                                .border(1.dp, cs.outlineVariant, RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (previewUrl.isNotBlank()) {
                                RecipePhoto(
                                    url = previewUrl,
                                    modifier = Modifier.fillMaxSize(),
                                    recipeFallback = false
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Image,
                                    contentDescription = "No photo",
                                    tint = cs.onSurfaceVariant,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Photo (optional)",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = cs.onSurface
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { openGallery() },
                                    enabled = !state.isSaving,
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.PhotoLibrary, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Gallery", style = MaterialTheme.typography.labelMedium)
                                }
                                OutlinedButton(
                                    onClick = { openCamera() },
                                    enabled = !state.isSaving,
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.PhotoCamera, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Camera", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }

                    // Name field (full width)
                    CreateBalancedField(
                        label = "Ingredient Name *",
                        value = name,
                        onValueChange = {
                            name = it.take(100)
                            nameError = null
                            vm.onNameChange(name)
                        },
                        placeholder = "Enter ingredient name",
                        errorText = nameError
                    )

                    // Row 1: Category & Unit (equal 50/50 split)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            CreateBalancedDropdown(
                                label = "Category *",
                                value = category,
                                placeholder = "Select category",
                                options = categoryOptions,
                                errorText = categoryError,
                                onSelected = { selected ->
                                    category = selected
                                    categoryError = null
                                    vm.onCategoryChange(selected)
                                }
                            )
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            CreateBalancedDropdown(
                                label = "Unit *",
                                value = unit,
                                placeholder = "Select unit",
                                options = unitOptions,
                                errorText = unitError,
                                onSelected = { newUnit ->
                                    quantity = convertCreateIngredientQuantity(quantity, unit, newUnit)
                                    unit = newUnit
                                    unitError = null
                                    quantityError = null
                                    vm.onUnitChange(newUnit)
                                    vm.onQuantityChange(quantity)
                                }
                            )
                        }
                    }

                    // Row 2: Quantity (full width or paired with unit conversion)
                    CreateBalancedField(
                        label = "Quantity *",
                        value = quantity,
                        onValueChange = {
                            quantity = it.take(12)
                            quantityError = null
                            vm.onQuantityChange(quantity)
                        },
                        placeholder = "Enter quantity",
                        keyboardType = KeyboardType.Decimal,
                        errorText = quantityError
                    )

                    // Row 3: Min Shelf Life & Max Shelf Life (equal 50/50 split, both non-null required)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            CreateBalancedField(
                                label = "Min Shelf Life (days) *",
                                value = minExpiry,
                                onValueChange = {
                                    minExpiry = it.filter(Char::isDigit).take(4)
                                    minExpiryError = null
                                    maxExpiryError = null
                                    vm.onMinExpiryChange(minExpiry)
                                },
                                placeholder = "Min days",
                                keyboardType = KeyboardType.Number,
                                errorText = minExpiryError
                            )
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            CreateBalancedField(
                                label = "Max Shelf Life (days) *",
                                value = maxExpiry,
                                onValueChange = {
                                    maxExpiry = it.filter(Char::isDigit).take(4)
                                    minExpiryError = null
                                    maxExpiryError = null
                                    vm.onMaxExpiryChange(maxExpiry)
                                },
                                placeholder = "Max days",
                                keyboardType = KeyboardType.Number,
                                errorText = maxExpiryError
                            )
                        }
                    }

                    // Storage Advice
                    CreateBalancedField(
                        label = "Storage Advice",
                        value = description,
                        onValueChange = {
                            description = it.take(500)
                            vm.onDescriptionChange(description)
                        },
                        placeholder = "Optional storage notes",
                        singleLine = false,
                        minLines = 2
                    )

                    // Privacy toggle row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(cs.surfaceVariant.copy(alpha = 0.45f))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isPrivate) "Private Ingredient" else "Published Ingredient",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = cs.onSurface
                            )
                            Text(
                                text = if (isPrivate) "Only visible to you" else "Visible to community",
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

            Button(
                onClick = ::validateAndSubmit,
                enabled = !state.isSaving,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                if (state.isSaving) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Save Ingredient", fontWeight = FontWeight.Bold)
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun CreateBalancedField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String = "",
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
    minLines: Int = 1,
    errorText: String? = null
) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = cs.onSurface,
            maxLines = 1
        )
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            minLines = minLines,
            maxLines = if (singleLine) 1 else 4,
            isError = errorText != null,
            placeholder = {
                if (placeholder.isNotBlank()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant.copy(alpha = 0.7f),
                        maxLines = 1
                    )
                }
            },
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = cs.surface,
                unfocusedContainerColor = cs.surface,
                focusedBorderColor = cs.primary,
                unfocusedBorderColor = cs.outlineVariant,
                errorBorderColor = cs.error
            ),
            modifier = Modifier.fillMaxWidth()
        )
        if (errorText != null) {
            Text(
                text = errorText,
                color = cs.error,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateBalancedDropdown(
    label: String,
    value: String,
    placeholder: String,
    options: List<String>,
    errorText: String? = null,
    onSelected: (String) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var expanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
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
                isError = errorText != null,
                placeholder = {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant.copy(alpha = 0.7f),
                        maxLines = 1
                    )
                },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = cs.surface,
                    unfocusedContainerColor = cs.surface,
                    focusedBorderColor = cs.primary,
                    unfocusedBorderColor = cs.outlineVariant,
                    errorBorderColor = cs.error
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
        if (errorText != null) {
            Text(
                text = errorText,
                color = cs.error,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1
            )
        }
    }
}