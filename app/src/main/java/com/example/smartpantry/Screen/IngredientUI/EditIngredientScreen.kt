package com.example.smartpantry.Screen.IngredientUI

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.smartpantry.Ai.GeminiScanHelper
import com.example.smartpantry.Ai.IngredientAiAssistantDialog
import com.example.smartpantry.Screen.CommunityScreen.RecipePhoto
import com.example.smartpantry.Screen.CommunityScreen.UnitConversionHelper
import com.example.smartpantry.hardware.rememberCameraCapture
import com.example.smartpantry.hardware.rememberGalleryPicker
import com.example.smartpantry.model.quantityText
import com.example.smartpantry.viewmodel.IngredientViewModel
import kotlinx.coroutines.launch

private fun hasInternetForEditPublish(context: Context): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return false
    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditIngredientScreen(
    ingredientId: Long,
    onBackClick: () -> Unit,
    vm: IngredientViewModel = viewModel()
) {
    val cs = MaterialTheme.colorScheme
    val palette = spSemanticPalette()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val ingredients by vm.ingredients.collectAsState()
    val aiState by vm.uiState.collectAsState()
    val original = remember(ingredients, ingredientId) {
        ingredients.find { it.ingredientId == ingredientId }
    }

    val unitOptions = listOf("g", "kg", "mL", "L")

    val categoryOptions = listOf(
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
    )
    val storageOptions = listOf("Fridge", "Freezer", "Pantry")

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
            else -> raw?.takeIf { it.isNotBlank() }.orEmpty()
        }
    }

    fun inferStorage(cat: String): String {
        return when (cat.trim().lowercase()) {
            "meat & poultry", "meat", "seafood" -> "Freezer"
            "vegetables", "vegetable", "fruits", "fruit", "dairy & eggs", "dairy" -> "Fridge"
            "grains & staples", "grain", "condiments", "spice", "other" -> "Pantry"
            else -> ""
        }
    }

    var name by remember(original) { mutableStateOf(original?.ingredientName.orEmpty()) }
    var category by remember(original) { mutableStateOf(normalizeCategory(original?.category)) }
    var defaultStorage by remember(original) {
        mutableStateOf(inferStorage(normalizeCategory(original?.category)))
    }
    var weight by remember(original) {
        mutableStateOf(original?.weight?.takeIf { it > 0.0 }?.let { quantityText(it) }.orEmpty())
    }
    var unit by remember(original) { mutableStateOf(original?.unit.orEmpty()) }
    var minExpiry by remember(original) {
        mutableStateOf(original?.minExpiredDuration?.toInt()?.takeIf { it >= 0 }?.toString().orEmpty())
    }
    var maxExpiry by remember(original) {
        mutableStateOf(original?.maxExpiredDuration?.toInt()?.takeIf { it >= 0 }?.toString().orEmpty())
    }
    var description by remember(original) { mutableStateOf(original?.description.orEmpty()) }
    var imagePath by remember(original) {
        mutableStateOf(original?.localImagePath?.takeIf { it.isNotBlank() } ?: original?.image.orEmpty())
    }
    var isPrivate by remember(original) { mutableStateOf(original?.isPublish != true) }

    var isSaving by remember { mutableStateOf(false) }
    var isScanningImage by remember { mutableStateOf(false) }
    var scanErrorMessage by remember { mutableStateOf<String?>(null) }
    var offlinePublishPopup by remember { mutableStateOf<String?>(null) }

    var nameError by remember { mutableStateOf<String?>(null) }
    var quantityError by remember { mutableStateOf<String?>(null) }
    var unitError by remember { mutableStateOf<String?>(null) }
    var minExpiryError by remember { mutableStateOf<String?>(null) }
    var maxExpiryError by remember { mutableStateOf<String?>(null) }
    var descriptionError by remember { mutableStateOf<String?>(null) }

    val isOnline = remember(context) { hasInternetForEditPublish(context) }

    LaunchedEffect(isOnline) {
        if (!isOnline) {
            isPrivate = true
        }
    }

    val handleBack: () -> Unit = {
        if (!isSaving && !isScanningImage) {
            vm.onImagePicked(null)
            vm.clearError()
            onBackClick()
        }
    }

    BackHandler(enabled = !isSaving && !isScanningImage, onBack = handleBack)

    fun handleCategorySelected(selectedCategory: String) {
        category = selectedCategory
        val inferred = inferStorage(selectedCategory)
        if (inferred.isNotBlank()) defaultStorage = inferred
    }

    fun runScanOnUploadedImage(sourcePath: String) {
        if (isScanningImage || isSaving) return
        if (!GeminiScanHelper.isOnline(context)) {
            scanErrorMessage = "No internet connection. Connect to Wi-Fi or mobile data to upload or scan an ingredient image."
            return
        }
        if (sourcePath.isBlank()) {
            scanErrorMessage = "Upload an image first, then tap Scan."
            return
        }

        isScanningImage = true
        scanErrorMessage = null

        scope.launch {
            GeminiScanHelper.scanIngredientFromPath(context, sourcePath)
                .onSuccess { scanned ->
                    isScanningImage = false
                    if (scanned.name.isNotBlank()) {
                        name = CommunityAlignedIngredientValidator.sanitizeName(scanned.name)
                    }
                    if (scanned.category.isNotBlank()) {
                        handleCategorySelected(normalizeCategory(scanned.category))
                    }
                    unit = GeminiScanHelper.sanitizeAllowedUnit(scanned.unit)
                    weight = quantityText(scanned.quantity)
                    scanned.minExpiredDays?.let { minExpiry = it.coerceIn(0, 3650).toString() }
                    scanned.maxExpiredDays?.let { maxExpiry = it.coerceIn(0, 3650).toString() }
                    if (scanned.description.isNotBlank()) {
                        description = CommunityAlignedIngredientValidator.sanitizeDescription(scanned.description)
                    }
                    nameError = null
                    quantityError = null
                    unitError = null
                    minExpiryError = null
                    maxExpiryError = null
                    descriptionError = null
                }
                .onFailure { err ->
                    isScanningImage = false
                    scanErrorMessage = err.message ?: "Unable to scan ingredient image."
                }
        }
    }

    val openCamera = rememberCameraCapture { uri: Uri? ->
        if (uri == null) {
            if (!GeminiScanHelper.isOnline(context)) {
                scanErrorMessage = "No internet connection. Connect to Wi-Fi or mobile data to upload an ingredient image."
            }
            return@rememberCameraCapture
        }
        val uriStr = uri.toString()
        imagePath = uriStr
        scanErrorMessage = null
        vm.onImagePicked(uriStr)
        if (!GeminiScanHelper.isOnline(context)) {
            scanErrorMessage = "No internet connection. Connect to Wi-Fi or mobile data to upload or scan an ingredient image."
        } else {
            runScanOnUploadedImage(uriStr)
        }
    }

    val openGallery = rememberGalleryPicker { uri: Uri? ->
        if (uri == null) {
            if (!GeminiScanHelper.isOnline(context)) {
                scanErrorMessage = "No internet connection. Connect to Wi-Fi or mobile data to upload an ingredient image."
            }
            return@rememberGalleryPicker
        }
        val uriStr = uri.toString()
        imagePath = uriStr
        scanErrorMessage = null
        vm.onImagePicked(uriStr)
        if (!GeminiScanHelper.isOnline(context)) {
            scanErrorMessage = "No internet connection. Connect to Wi-Fi or mobile data to upload or scan an ingredient image."
        } else {
            runScanOnUploadedImage(uriStr)
        }
    }

    if (offlinePublishPopup != null) {
        AlertDialog(
            onDismissRequest = { offlinePublishPopup = null },
            icon = { Icon(Icons.Default.WifiOff, null, tint = palette.dangerFg) },
            title = { Text("Cannot Publish Offline", fontWeight = FontWeight.Bold) },
            text = { Text(offlinePublishPopup.orEmpty()) },
            confirmButton = {
                TextButton(onClick = { offlinePublishPopup = null }) {
                    Text("OK", fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    if (aiState.aiDialogVisible) {
        IngredientAiAssistantDialog(
            state = aiState,
            onDismiss = vm::closeAiAssistant,
            onSelectTab = vm::setAiTab,
            onGenerate = vm::requestAiSuggestions,
            onApply = {
                vm.applyAiSuggestion()
                val updatedAi = vm.uiState.value
                if (updatedAi.ingredientName.isNotBlank()) {
                    name = CommunityAlignedIngredientValidator.sanitizeName(updatedAi.ingredientName)
                }
                if (updatedAi.category.isNotBlank()) handleCategorySelected(normalizeCategory(updatedAi.category))
                if (updatedAi.quantityText.isNotBlank()) weight = updatedAi.quantityText
                if (updatedAi.unit.isNotBlank()) unit = GeminiScanHelper.sanitizeAllowedUnit(updatedAi.unit)
                if (updatedAi.minExpiryDays.isNotBlank()) minExpiry = updatedAi.minExpiryDays
                if (updatedAi.maxExpiryDays.isNotBlank()) maxExpiry = updatedAi.maxExpiryDays
                if (updatedAi.description.isNotBlank()) {
                    description = CommunityAlignedIngredientValidator.sanitizeDescription(updatedAi.description)
                }
                nameError = null
                quantityError = null
                unitError = null
                minExpiryError = null
                maxExpiryError = null
                descriptionError = null
            },
            onChatInputChange = vm::onAiChatInputChange,
            onSendChat = vm::sendAiChatMessage
        )
    }

    fun validateForm(): Boolean {
        if (!isPrivate && !hasInternetForEditPublish(context)) {
            isPrivate = true
            offlinePublishPopup = "Cannot publish to community because there is no internet connection."
            return false
        }

        val cleanUnit = GeminiScanHelper.sanitizeAllowedUnit(unit).takeIf { unit.isNotBlank() }.orEmpty()
        val coreCheck = CommunityAlignedIngredientValidator.validate(
            rawName = name,
            rawQuantity = weight,
            rawUnit = cleanUnit,
            rawDescription = description,
            allowZero = false
        )
        name = CommunityAlignedIngredientValidator.sanitizeName(name)
        description = coreCheck.description
        if (coreCheck.isValid && coreCheck.quantityText.isNotBlank()) {
            weight = coreCheck.quantityText
        }

        val duplicateName = ingredients.any {
            it.ingredientId != ingredientId &&
                    it.ingredientName.trim().equals(coreCheck.name, ignoreCase = true)
        }
        nameError = when {
            coreCheck.nameError != null -> coreCheck.nameError
            duplicateName -> "Name already exists"
            else -> null
        }
        descriptionError = coreCheck.descriptionError
        quantityError = if (weight.isBlank()) "Required" else coreCheck.quantityError
        unitError = if (cleanUnit.isBlank() || cleanUnit !in unitOptions) "Required" else null

        val minD = minExpiry.trim().toIntOrNull()
        val maxD = maxExpiry.trim().toIntOrNull()

        minExpiryError = when {
            minExpiry.isBlank() -> "Min days required"
            minD == null || minD < 0 -> "Cannot be < 0"
            minD > 3650 -> "Cannot be > 3650"
            else -> null
        }

        maxExpiryError = when {
            maxExpiry.isBlank() -> "Max days required"
            maxD == null || maxD < 0 -> "Cannot be < 0"
            maxD > 3650 -> "Cannot be > 3650"
            minD != null && maxD < minD -> "Must be >= min ($minD)"
            else -> null
        }

        return coreCheck.isValid &&
                nameError == null &&
                descriptionError == null &&
                quantityError == null &&
                unitError == null &&
                minExpiryError == null &&
                maxExpiryError == null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(cs.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = cs.surfaceVariant,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(onClick = handleBack)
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
                    fontWeight = FontWeight.Bold,
                    color = cs.onSurface
                )
                Text(
                    text = "Catalogue item",
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant
                )
            }

            FilledTonalButton(
                onClick = {
                    vm.onNameChange(name)
                    vm.onCategoryChange(category)
                    vm.onQuantityChange(weight)
                    vm.onUnitChange(unit)
                    vm.onMinExpiryChange(minExpiry)
                    vm.onMaxExpiryChange(maxExpiry)
                    vm.onDescriptionChange(description)
                    vm.openAiAssistant()
                },
                enabled = !isSaving && !isScanningImage && original != null,
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("AI Assist", fontWeight = FontWeight.SemiBold)
            }
        }

        if (original == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = cs.primary)
            }
            return@Column
        }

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
                            if (imagePath.isNotBlank()) {
                                RecipePhoto(
                                    url = imagePath,
                                    modifier = Modifier.fillMaxSize(),
                                    recipeFallback = false
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Image,
                                    contentDescription = "No image",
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
                                    enabled = !isSaving && !isScanningImage,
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
                                    enabled = !isSaving && !isScanningImage,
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

                    OutlinedButton(
                        onClick = { runScanOnUploadedImage(imagePath) },
                        enabled = !isSaving && !isScanningImage && imagePath.isNotBlank(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isScanningImage) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Scanning ingredient...", style = MaterialTheme.typography.labelLarge)
                        } else {
                            Icon(Icons.Default.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Scan", fontWeight = FontWeight.SemiBold)
                        }
                    }

                    scanErrorMessage?.let { errText ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = cs.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ErrorOutline,
                                    contentDescription = null,
                                    tint = cs.onErrorContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = errText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onErrorContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { scanErrorMessage = null },
                                    modifier = Modifier.size(22.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Dismiss",
                                        tint = cs.onErrorContainer,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                    }

                    BalancedField(
                        label = "Ingredient Name *",
                        value = name,
                        onValueChange = {
                            name = CommunityAlignedIngredientValidator.sanitizeName(it)
                            nameError = null
                        },
                        placeholder = "Enter ingredient name (max 50 chars)",
                        errorText = nameError
                    )

                    BalancedDropdown(
                        label = "Category",
                        value = category,
                        placeholder = "Select category",
                        options = categoryOptions,
                        onSelected = ::handleCategorySelected
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            BalancedField(
                                label = "Quantity *",
                                value = weight,
                                onValueChange = { weight = it.take(12); quantityError = null },
                                placeholder = "Enter amount",
                                keyboardType = KeyboardType.Decimal,
                                errorText = quantityError
                            )
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            BalancedDropdown(
                                label = "Unit *",
                                value = unit,
                                placeholder = "Select unit",
                                options = unitOptions,
                                errorText = unitError,
                                onSelected = { newUnit ->
                                    val converted = UnitConversionHelper.convert(
                                        amount = weight.trim().toDoubleOrNull() ?: 0.0,
                                        fromUnit = unit,
                                        toUnit = newUnit
                                    )
                                    weight = if (converted != null && converted.isFinite())
                                        UnitConversionHelper.formatQuantity(converted)
                                    else weight
                                    unit = newUnit
                                    unitError = null
                                    quantityError = null
                                }
                            )
                        }
                    }

                    BalancedDropdown(
                        label = "Storage",
                        value = defaultStorage,
                        placeholder = "Select storage",
                        options = storageOptions,
                        onSelected = { defaultStorage = it }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            BalancedField(
                                label = "Min Shelf Life (days) *",
                                value = minExpiry,
                                onValueChange = {
                                    minExpiry = it.filter(Char::isDigit).take(5)
                                    minExpiryError = null
                                    maxExpiryError = null
                                },
                                placeholder = "Min days (0–3650)",
                                keyboardType = KeyboardType.Number,
                                errorText = minExpiryError
                            )
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            BalancedField(
                                label = "Max Shelf Life (days) *",
                                value = maxExpiry,
                                onValueChange = {
                                    maxExpiry = it.filter(Char::isDigit).take(5)
                                    minExpiryError = null
                                    maxExpiryError = null
                                },
                                placeholder = "Max days (0–3650)",
                                keyboardType = KeyboardType.Number,
                                errorText = maxExpiryError
                            )
                        }
                    }

                    BalancedField(
                        label = "Storage notes & Description",
                        value = description,
                        onValueChange = {
                            description = CommunityAlignedIngredientValidator.sanitizeDescription(it)
                            descriptionError = null
                        },
                        placeholder = "Optional storage notes & description (max 5000 chars)",
                        singleLine = false,
                        minLines = 2,
                        errorText = descriptionError
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(cs.surfaceVariant.copy(alpha = 0.45f))
                            .clickable {
                                if (!hasInternetForEditPublish(context)) {
                                    isPrivate = true
                                    offlinePublishPopup = "Cannot publish to community because there is no internet connection."
                                }
                            }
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
                                text = if (!isOnline) "Offline: publishing to community is blocked"
                                else if (isPrivate) "Only visible to you"
                                else "Visible to community",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (!isOnline) palette.dangerFg else cs.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = isPrivate,
                            enabled = isOnline,
                            onCheckedChange = { wantPrivate ->
                                if (!wantPrivate && !hasInternetForEditPublish(context)) {
                                    isPrivate = true
                                    offlinePublishPopup = "Cannot publish to community because there is no internet connection."
                                } else {
                                    isPrivate = wantPrivate
                                }
                            },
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
                onClick = {
                    if (!validateForm()) return@Button
                    val targetId = original.ingredientId ?: return@Button
                    val cleanUnit = GeminiScanHelper.sanitizeAllowedUnit(unit)
                    isSaving = true
                    val updated = original.copy(
                        ingredientName = CommunityAlignedIngredientValidator.sanitizeName(name),
                        category = category.trim().takeIf { it.isNotEmpty() },
                        weight = weight.trim().toDoubleOrNull(),
                        unit = cleanUnit,
                        description = CommunityAlignedIngredientValidator.sanitizeDescription(description).takeIf { it.isNotEmpty() },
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
                        isPublish = !isPrivate && hasInternetForEditPublish(context),
                        updateAt = System.currentTimeMillis()
                    )
                    vm.onImagePicked(null)
                    vm.updateIngredient(targetId, updated)
                    onBackClick()
                },
                enabled = !isSaving && !isScanningImage && name.isNotBlank(),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                if (isSaving) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Save Changes", fontWeight = FontWeight.Bold)
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun BalancedField(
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
private fun BalancedDropdown(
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