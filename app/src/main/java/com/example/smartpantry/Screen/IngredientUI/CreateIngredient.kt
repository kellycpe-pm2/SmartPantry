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
import com.example.smartpantry.hardware.rememberCameraCapture
import com.example.smartpantry.hardware.rememberGalleryPicker
import com.example.smartpantry.viewmodel.IngredientViewModel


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
    val storageOptions = listOf("Fridge", "Freezer", "Pantry")

    var pickedUri by remember { mutableStateOf<Uri?>(null) }
    var defaultStorage by rememberSaveable { mutableStateOf("Fridge") }
    var isPrivate by rememberSaveable { mutableStateOf(true) }

    // Auto-suggest storage zone when Category changes (can still be overridden by user)
    fun handleCategorySelected(selectedCategory: String) {
        vm.onCategoryChange(selectedCategory)
        defaultStorage = when (selectedCategory.lowercase()) {
            "meat & poultry", "meat", "seafood" -> "Freezer"
            "vegetables", "vegetable", "fruits", "fruit", "dairy & eggs", "dairy" -> "Fridge"
            else -> "Pantry"
        }
    }

    val openCamera = rememberCameraCapture { uri ->
        pickedUri = uri
        vm.onImagePicked(uri.toString())
    }
    val openGallery = rememberGalleryPicker { uri ->
        pickedUri = uri
        vm.onImagePicked(uri.toString())
    }

    LaunchedEffect(state.saved) {
        if (state.saved) {
            vm.consumeSaved()
            onBackClick()
        }
    }

    if (state.aiDialogVisible) {
        IngredientAiAssistantDialog(
            state = state,
            onDismiss = vm::closeAiAssistant,
            onSelectTab = vm::setAiTab,
            onGenerate = vm::requestAiSuggestions,
            onApply = vm::applyAiSuggestion,
            onChatInputChange = vm::onAiChatInputChange,
            onSendChat = vm::sendAiChatMessage
        )
    }

    state.error?.let { msg ->
        AlertDialog(
            onDismissRequest = { vm.clearError() },
            icon = { Icon(Icons.Default.Info, null, tint = palette.dangerFg) },
            title = { Text("Couldn't save", fontWeight = FontWeight.Bold) },
            text = { Text(msg) },
            confirmButton = {
                TextButton(onClick = { vm.clearError() }) {
                    Text("OK", color = cs.primary, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(cs.background)
    ) {
        // 1. Top Header Bar matching screenshot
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
                    text = "Create new ingredient",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = cs.onSurface
                )
                Text(
                    text = "Adds to catalogue only",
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
                    .clickable(enabled = !state.isSaving, onClick = vm::openAiAssistant)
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
                                val displayImage = pickedUri?.toString() ?: state.imagePath.orEmpty()
                                Box(
                                    modifier = Modifier
                                        .size(66.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(cs.surface)
                                        .border(1.dp, cs.outlineVariant, RoundedCornerShape(14.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (displayImage.isNotBlank()) {
                                        RecipePhoto(
                                            url = displayImage,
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
                                                .clickable(enabled = !state.isSaving) { openGallery() }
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
                                                .clickable(enabled = !state.isSaving) { openCamera() }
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
                    LabeledTextField(
                        label = "Ingredient Name *",
                        value = state.ingredientName,
                        onValueChange = { vm.onNameChange(it.take(100)) },
                        placeholder = "e.g. Kangkung (Water Spinach)"
                    )

                    // Section C: Category & Default Storage (2 Columns)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            LabeledDropdownField(
                                label = "Category",
                                value = state.category.ifBlank { "Vegetables" },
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
                            LabeledTextField(
                                label = "Default Quantity *",
                                value = state.quantityText,
                                onValueChange = { vm.onQuantityChange(it.take(12)) },
                                placeholder = "1",
                                keyboardType = KeyboardType.Decimal
                            )
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            LabeledDropdownField(
                                label = "Default Unit *",
                                value = state.unit.ifBlank { "pcs" },
                                options = unitOptions,
                                onSelected = vm::onUnitChange
                            )
                        }
                    }

                    // Section E: Min Shelf Life (days) & Max Shelf Life (days) (2 Columns)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            LabeledTextField(
                                label = "Min Shelf Life (days)",
                                value = state.minExpiryDays,
                                onValueChange = { vm.onMinExpiryChange(it.filter(Char::isDigit).take(4)) },
                                placeholder = "5",
                                keyboardType = KeyboardType.Number
                            )
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            LabeledTextField(
                                label = "Max Shelf Life (days)",
                                value = state.maxExpiryDays,
                                onValueChange = { vm.onMaxExpiryChange(it.filter(Char::isDigit).take(4)) },
                                placeholder = "10",
                                keyboardType = KeyboardType.Number
                            )
                        }
                    }

                    // Section F: Storage Advice
                    LabeledTextField(
                        label = "Storage Advice",
                        value = state.description,
                        onValueChange = { vm.onDescriptionChange(it.take(500)) },
                        placeholder = "e.g. Wrap in damp paper towel inside crisper drawer",
                        singleLine = false,
                        minLines = 3
                    )

                    // Section G: Private Personal Ingredient Toggle Card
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

            // Primary Save CTA Button
            SpPrimaryGradientButton(
                text = "Save Ingredient",
                icon = Icons.Default.Check,
                isLoading = state.isSaving,
                enabled = state.canSubmit,
                onClick = {
                    // isPrivate == true means isPublish = false
                    vm.setPublishOnCreate(!isPrivate)
                    vm.create()
                }
            )

            Spacer(Modifier.height(16.dp))
        }
    }
}

/**
 * Top-labeled rounded text field matching the clean SmartPantry form design.
 */
@Composable
private fun LabeledTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String = "",
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
    minLines: Int = 1
) {
    val cs = MaterialTheme.colorScheme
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
                unfocusedBorderColor = cs.outlineVariant
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * Top-labeled rounded dropdown field matching the Category / Default Storage / Unit pickers.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LabeledDropdownField(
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
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.ExtraBold,
            color = cs.onSurface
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
                trailingIcon = {
                    Icon(
                        imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = cs.onSurface
                    )
                },
                shape = RoundedCornerShape(14.dp),
                colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(
                    focusedContainerColor = cs.surface,
                    unfocusedContainerColor = cs.surface,
                    focusedBorderColor = cs.primary,
                    unfocusedBorderColor = cs.outlineVariant
                ),
                modifier = Modifier
                    .menuAnchor(androidx.compose.material3.ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    .fillMaxWidth()
            )

            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                containerColor = cs.surface
            ) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = option,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (option == value) FontWeight.Bold else FontWeight.Normal,
                                color = if (option == value) cs.primary else cs.onSurface
                            )
                        },
                        onClick = {
                            onSelected(option)
                            expanded = false
                        },
                        contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                    )
                }
            }
        }
    }
}

/**
 * Backwards-compatible alias for screens referencing CompactDropdownField.
 */
@Composable
fun CompactDropdownField(
    label: String,
    value: String,
    options: List<String>,
    onSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    LabeledDropdownField(
        label = label,
        value = value,
        options = options,
        onSelected = onSelected,
        modifier = modifier
    )
}