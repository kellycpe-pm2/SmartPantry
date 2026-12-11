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
import androidx.compose.runtime.saveable.rememberSaveable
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

private fun hasInternetForPublish(context: Context): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return false
    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateIngredientScreen(
    initialName: String = "",
    onBackClick: () -> Unit,
    vm: IngredientViewModel = viewModel()
) {
    val cs = MaterialTheme.colorScheme
    val palette = spSemanticPalette()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val state by vm.uiState.collectAsState()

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

    var name by rememberSaveable(initialName) { mutableStateOf(initialName) }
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
    var descriptionError by remember { mutableStateOf<String?>(null) }

    var isScanningImage by remember { mutableStateOf(false) }
    var scanErrorMessage by remember { mutableStateOf<String?>(null) }
    var offlinePublishPopup by remember { mutableStateOf<String?>(null) }

    val isOnline = remember(context) { hasInternetForPublish(context) }

    LaunchedEffect(isOnline) {
        if (!isOnline) {
            isPrivate = true
        }
    }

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
        descriptionError = null
        scanErrorMessage = null
        offlinePublishPopup = null
        isScanningImage = false
        vm.clearForm()
        vm.onImagePicked(null)
    }

    val handleBack: () -> Unit = {
        if (!state.isSaving && !isScanningImage) {
            resetAllFields()
            onBackClick()
        }
    }

    BackHandler(enabled = !state.isSaving && !isScanningImage, onBack = handleBack)

    fun runScanOnUploadedImage(sourcePath: String) {
        if (isScanningImage || state.isSaving) return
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
                    if (scanned.category in categoryOptions) {
                        category = scanned.category
                    }
                    val cleanUnit = GeminiScanHelper.sanitizeAllowedUnit(scanned.unit)
                    unit = cleanUnit
                    quantity = quantityText(scanned.quantity)
                    scanned.minExpiredDays?.let { minExpiry = it.coerceIn(1, 3650).toString() }
                    scanned.maxExpiredDays?.let { maxExpiry = it.coerceIn(1, 3650).toString() }
                    if (scanned.description.isNotBlank()) {
                        description = CommunityAlignedIngredientValidator.sanitizeDescription(scanned.description)
                    }
                    nameError = null
                    categoryError = null
                    quantityError = null
                    unitError = null
                    minExpiryError = null
                    maxExpiryError = null
                    descriptionError = null
                    vm.onNameChange(name)
                    vm.onCategoryChange(category)
                    vm.onQuantityChange(quantity)
                    vm.onUnitChange(unit)
                    if (minExpiry.isNotBlank()) vm.onMinExpiryChange(minExpiry)
                    if (maxExpiry.isNotBlank()) vm.onMaxExpiryChange(maxExpiry)
                    vm.onDescriptionChange(description)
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
        imageUriText = uriStr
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
        imageUriText = uriStr
        scanErrorMessage = null
        vm.onImagePicked(uriStr)
        if (!GeminiScanHelper.isOnline(context)) {
            scanErrorMessage = "No internet connection. Connect to Wi-Fi or mobile data to upload or scan an ingredient image."
        } else {
            runScanOnUploadedImage(uriStr)
        }
    }

    LaunchedEffect(state.saved) {
        if (state.saved) {
            vm.consumeSaved()
            resetAllFields()
            onBackClick()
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

    if (state.aiDialogVisible) {
        IngredientAiAssistantDialog(
            state = state,
            onDismiss = vm::closeAiAssistant,
            onSelectTab = vm::setAiTab,
            onGenerate = vm::requestAiSuggestions,
            onApply = {
                vm.applyAiSuggestion()
                val updated = vm.uiState.value
                if (updated.ingredientName.isNotBlank()) {
                    name = CommunityAlignedIngredientValidator.sanitizeName(updated.ingredientName)
                }
                if (updated.category.isNotBlank()) category = updated.category
                if (updated.quantityText.isNotBlank()) quantity = updated.quantityText
                if (updated.unit.isNotBlank()) unit = GeminiScanHelper.sanitizeAllowedUnit(updated.unit)
                if (updated.minExpiryDays.isNotBlank()) minExpiry = updated.minExpiryDays
                if (updated.maxExpiryDays.isNotBlank()) maxExpiry = updated.maxExpiryDays
                if (updated.description.isNotBlank()) {
                    description = CommunityAlignedIngredientValidator.sanitizeDescription(updated.description)
                }
                nameError = null
                categoryError = null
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

    fun validateAndSubmit() {
        if (!isPrivate && !hasInternetForPublish(context)) {
            isPrivate = true
            offlinePublishPopup = "Cannot publish to community because there is no internet connection."
            return
        }

        val cleanUnit = GeminiScanHelper.sanitizeAllowedUnit(unit).takeIf { unit.isNotBlank() }.orEmpty()
        val coreCheck = CommunityAlignedIngredientValidator.validate(
            rawName = name,
            rawQuantity = quantity,
            rawUnit = cleanUnit,
            rawDescription = description,
            allowZero = false
        )
        name = CommunityAlignedIngredientValidator.sanitizeName(name)
        description = coreCheck.description
        if (coreCheck.isValid && coreCheck.quantityText.isNotBlank()) {
            quantity = coreCheck.quantityText
        }

        nameError = coreCheck.nameError
        descriptionError = coreCheck.descriptionError
        categoryError = if (category.isBlank()) "Required" else null
        quantityError = if (quantity.isBlank()) "Required" else coreCheck.quantityError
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

        val isValid = coreCheck.isValid &&
                nameError == null &&
                descriptionError == null &&
                categoryError == null &&
                quantityError == null &&
                unitError == null &&
                minExpiryError == null &&
                maxExpiryError == null

        if (!isValid) return

        vm.onNameChange(coreCheck.name)
        vm.onCategoryChange(category.trim())
        vm.onQuantityChange(coreCheck.quantityText)
        vm.onUnitChange(cleanUnit)
        vm.onMinExpiryChange(minExpiry.trim())
        vm.onMaxExpiryChange(maxExpiry.trim())
        vm.onDescriptionChange(coreCheck.description)
        if (imageUriText.isNotBlank()) vm.onImagePicked(imageUriText)
        vm.setPublishOnCreate(!isPrivate && hasInternetForPublish(context))
        vm.create()
    }

    val previewUrl = imageUriText.ifBlank { state.imagePath.orEmpty() }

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
            horizontalArrangement = Arrangement.spacedBy(10.dp)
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
                enabled = !state.isSaving && !isScanningImage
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
                enabled = !state.isSaving && !isScanningImage,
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
                                    enabled = !state.isSaving && !isScanningImage,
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
                                    enabled = !state.isSaving && !isScanningImage,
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
                        onClick = { runScanOnUploadedImage(previewUrl) },
                        enabled = !state.isSaving && !isScanningImage && previewUrl.isNotBlank(),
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

                    CreateBalancedField(
                        label = "Ingredient Name *",
                        value = name,
                        onValueChange = {
                            name = CommunityAlignedIngredientValidator.sanitizeName(it)
                            nameError = null
                            vm.onNameChange(name)
                        },
                        placeholder = "Enter ingredient name (max 50 chars)",
                        errorText = nameError
                    )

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

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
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
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            CreateBalancedDropdown(
                                label = "Unit *",
                                value = unit,
                                placeholder = "Select unit",
                                options = unitOptions,
                                errorText = unitError,
                                onSelected = { newUnit ->
                                    val converted = UnitConversionHelper.convert(
                                        amount = quantity.trim().toDoubleOrNull() ?: 0.0,
                                        fromUnit = unit,
                                        toUnit = newUnit
                                    )
                                    quantity = if (converted != null && converted.isFinite())
                                        UnitConversionHelper.formatQuantity(converted)
                                    else quantity
                                    unit = newUnit
                                    unitError = null
                                    quantityError = null
                                    vm.onUnitChange(newUnit)
                                    vm.onQuantityChange(quantity)
                                }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            CreateBalancedField(
                                label = "Min Shelf Life (days) *",
                                value = minExpiry,
                                onValueChange = {
                                    minExpiry = it.filter(Char::isDigit).take(5)
                                    minExpiryError = null
                                    maxExpiryError = null
                                    vm.onMinExpiryChange(minExpiry)
                                },
                                placeholder = "Min days (0–3650)",
                                keyboardType = KeyboardType.Number,
                                errorText = minExpiryError
                            )
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            CreateBalancedField(
                                label = "Max Shelf Life (days) *",
                                value = maxExpiry,
                                onValueChange = {
                                    maxExpiry = it.filter(Char::isDigit).take(5)
                                    minExpiryError = null
                                    maxExpiryError = null
                                    vm.onMaxExpiryChange(maxExpiry)
                                },
                                placeholder = "Max days (0–3650)",
                                keyboardType = KeyboardType.Number,
                                errorText = maxExpiryError
                            )
                        }
                    }

                    CreateBalancedField(
                        label = "Storage notes & Description",
                        value = description,
                        onValueChange = {
                            description = CommunityAlignedIngredientValidator.sanitizeDescription(it)
                            descriptionError = null
                            vm.onDescriptionChange(description)
                        },
                        placeholder = "Optional storage note & description (max 5000 chars)",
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
                                if (!hasInternetForPublish(context)) {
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
                                if (!wantPrivate && !hasInternetForPublish(context)) {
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
                onClick = ::validateAndSubmit,
                enabled = !state.isSaving && !isScanningImage,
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