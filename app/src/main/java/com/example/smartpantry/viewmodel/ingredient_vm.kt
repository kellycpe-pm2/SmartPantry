
package com.example.smartpantry.viewmodel

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.smartpantry.Ai.IngredientAiChatMessage
import com.example.smartpantry.Ai.IngredientAiRepository
import com.example.smartpantry.Ai.IngredientAiSuggestion
import com.example.smartpantry.model.Ingredient
import com.example.smartpantry.storage.local.AppDatabase
import com.example.smartpantry.storage.local.deleteLocalImage
import com.example.smartpantry.storage.local.saveImageToInternalStorage
import com.example.smartpantry.storage.local.toEntity
import com.example.smartpantry.storage.local.toModel
import com.example.smartpantry.storage.remote.*
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import java.io.File

data class CreateIngredientUiState(
    val ingredientName: String = "",
    val category: String = "",
    val quantityText: String = "",
    val unit: String = "",
    val description: String = "",
    val imagePath: String? = null,
    val minExpiryDays: String = "",
    val maxExpiryDays: String = "",
    val isSaving: Boolean = false,
    val error: String? = null,
    val saved: Boolean = false,
    val aiDialogVisible: Boolean = false,
    val aiLoading: Boolean = false,
    val aiError: String? = null,
    val aiSuggestion: IngredientAiSuggestion? = null,
    val aiTab: String = "suggestions",
    val aiChatInput: String = "",
    val aiChatMessages: List<IngredientAiChatMessage> = emptyList(),
    val aiChatSending: Boolean = false,
) {
    val canSubmit: Boolean get() = ingredientName.isNotBlank() && !isSaving
}

@OptIn(ExperimentalCoroutinesApi::class)
class IngredientViewModel(app: Application) : AndroidViewModel(app) {
    private val dao by lazy { AppDatabase.get(app).ingredientDao() }

    private val allowedCategories = listOf(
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

    private val allowedUnits = listOf(
        "g",
        "kg",
        "mL",
        "L",
        "pcs",
        "pack",
        "bag",
        "carton",
        "bunch"
    )

    private val activeUserId: Flow<String?> = supabase.auth.sessionStatus
        .map { status ->
            when (status) {
                is SessionStatus.Authenticated -> status.session.user?.id
                else -> supabase.auth.currentUserOrNull()?.id
            }
        }
        .distinctUntilChanged()

    private val _ingredients = MutableStateFlow<List<Ingredient>>(emptyList())
    val ingredients: StateFlow<List<Ingredient>> = _ingredients.asStateFlow()

    private val _uiState = MutableStateFlow(CreateIngredientUiState())
    val uiState: StateFlow<CreateIngredientUiState> = _uiState.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private var lastSyncTime = 0L
    private val syncIntervalMs = 5 * 60 * 1000L
    private var publishOnCreate: Boolean = false

    init {
        viewModelScope.launch {
            activeUserId.collect { uid ->
                if (uid.isNullOrBlank()) {
                    _ingredients.value = emptyList()
                    _uiState.value = CreateIngredientUiState()
                } else {
                    withContext(Dispatchers.IO) {
                        dao.deleteOtherUsersPrivate(uid)
                    }
                    refreshIngredients(force = true)
                    syncPendingImages()
                }
            }
        }

        viewModelScope.launch {
            activeUserId
                .flatMapLatest { uid ->
                    if (uid.isNullOrBlank()) flowOf(emptyList())
                    else dao.observeForUser(uid)
                }
                .collect { entities ->
                    _ingredients.value = entities.map { it.toModel() }
                }
        }
    }

    // --- Form Updaters ---
    fun onNameChange(v: String)        = _uiState.update { it.copy(ingredientName = v, error = null) }
    fun onQuantityChange(v: String)    = _uiState.update { it.copy(quantityText = v, error = null) }
    fun onMinExpiryChange(v: String)   = _uiState.update { it.copy(minExpiryDays = v, error = null) }
    fun onMaxExpiryChange(v: String)   = _uiState.update { it.copy(maxExpiryDays = v, error = null) }
    fun onCategoryChange(v: String)    = _uiState.update { it.copy(category = v, error = null) }
    fun onUnitChange(v: String)        = _uiState.update { it.copy(unit = v, error = null) }
    fun onDescriptionChange(v: String) = _uiState.update { it.copy(description = v) }
    fun onImagePicked(path: String?)   = _uiState.update { it.copy(imagePath = path) }
    fun clearError()                   = _uiState.update { it.copy(error = null) }
    fun consumeSaved()                 = _uiState.update { it.copy(saved = false) }
    fun setPublishOnCreate(publish: Boolean) { publishOnCreate = publish }

    fun clearForm() {
        publishOnCreate = false
        _uiState.update {
            it.copy(
                ingredientName = "",
                category = "",
                quantityText = "",
                unit = "",
                description = "",
                imagePath = null,
                minExpiryDays = "",
                maxExpiryDays = "",
                error = null,
                saved = false
            )
        }
    }

    fun canEditIngredient(ingredient: Ingredient): Boolean {
        val uid = currentUserId() ?: return false
        return ingredient.userId == uid
    }

    private fun restrictCategory(raw: String): String {
        val trimmed = raw.trim()
        allowedCategories.firstOrNull { it.equals(trimmed, ignoreCase = true) }?.let { return it }
        return when (trimmed.lowercase()) {
            "vegetables" -> "Vegetable"
            "fruits" -> "Fruit"
            "meat & poultry" -> "Meat"
            "dairy" -> "Dairy & Eggs"
            else -> "Other"
        }
    }

    private fun restrictUnit(raw: String): String {
        val trimmed = raw.trim()
        allowedUnits.firstOrNull { it.equals(trimmed, ignoreCase = true) }?.let { return it }
        return when (trimmed.lowercase()) {
            "ml" -> "mL"
            "l" -> "L"
            "pc", "piece", "pieces" -> "pcs"
            "packs" -> "pack"
            "bags" -> "bag"
            "cartons" -> "carton"
            "bunches" -> "bunch"
            else -> "pcs"
        }
    }

    private fun formatUnitQty(value: Double): String {
        val clean = value.takeIf { it.isFinite() && it > 0.0 } ?: 1.0
        return if (clean % 1.0 == 0.0) clean.toInt().toString() else clean.toString()
    }

    // ==========================================
    // GEMINI AI INGREDIENT ASSISTANT
    // ==========================================
    fun openAiAssistant() {
        _uiState.update { it.copy(aiDialogVisible = true, aiError = null, aiTab = "suggestions") }
        if (_uiState.value.ingredientName.isNotBlank()) requestAiSuggestions()
    }

    fun closeAiAssistant() {
        _uiState.update { it.copy(aiDialogVisible = false, aiError = null) }
    }

    fun setAiTab(tab: String) {
        _uiState.update { it.copy(aiTab = tab, aiError = null) }
    }

    fun onAiChatInputChange(value: String) {
        _uiState.update { it.copy(aiChatInput = value) }
    }

    fun requestAiSuggestions() {
        val ingredientName = _uiState.value.ingredientName.trim()
        if (ingredientName.isBlank()) {
            _uiState.update { it.copy(aiError = "Enter an ingredient name first, then ask AI.") }
            return
        }
        if (_uiState.value.aiLoading) return

        _uiState.update { it.copy(aiLoading = true, aiError = null, aiSuggestion = null, aiTab = "suggestions") }
        viewModelScope.launch {
            try {
                val accessToken = supabase.auth.currentSessionOrNull()?.accessToken
                    ?: throw IllegalStateException("Please sign in again before using the AI assistant.")
                val suggestion = IngredientAiRepository.suggest(accessToken, ingredientName)
                _uiState.update { it.copy(aiSuggestion = suggestion, aiLoading = false) }
            } catch (e: Exception) {
                Log.e("IngredientAI", "Suggestion request failed", e)
                _uiState.update { it.copy(aiLoading = false, aiError = e.message ?: "Unable to get AI suggestions.") }
            }
        }
    }

    fun applyAiSuggestion() {
        val suggestion = _uiState.value.aiSuggestion ?: return
        val restrictedCategory = restrictCategory(suggestion.category)
        val restrictedUnit = restrictUnit(suggestion.unit)
        val filledQuantity = formatUnitQty(suggestion.unitQuantity)

        _uiState.update {
            it.copy(
                ingredientName = suggestion.normalizedName.trim().ifBlank { it.ingredientName },
                category = restrictedCategory,
                quantityText = filledQuantity,
                unit = restrictedUnit,
                minExpiryDays = suggestion.minExpiryDays.toString(),
                maxExpiryDays = suggestion.maxExpiryDays.toString(),
                description = buildString {
                    append(suggestion.description.trim())
                    if (suggestion.storageAdvice.isNotBlank()) {
                        if (isNotEmpty()) append("\n\n")
                        append("Storage advice: ")
                        append(suggestion.storageAdvice.trim())
                    }
                },
                aiDialogVisible = false,
                aiError = null
            )
        }
    }

    fun sendAiChatMessage() {
        val current = _uiState.value
        val message = current.aiChatInput.trim()
        if (message.isBlank() || current.aiChatSending) return
        val ingredientName = current.ingredientName.trim()
            .ifBlank { current.aiSuggestion?.normalizedName.orEmpty() }
            .ifBlank { "general pantry ingredients" }
        val previousHistory = current.aiChatMessages
        val userMessage = IngredientAiChatMessage(role = "user", text = message)
        _uiState.update {
            it.copy(
                aiChatMessages = it.aiChatMessages + userMessage,
                aiChatInput = "",
                aiChatSending = true,
                aiError = null,
                aiTab = "chat"
            )
        }
        viewModelScope.launch {
            try {
                val accessToken = supabase.auth.currentSessionOrNull()?.accessToken
                    ?: throw IllegalStateException("Please sign in again before chatting with AI.")
                val reply = IngredientAiRepository.chat(accessToken, ingredientName, message, previousHistory)
                _uiState.update {
                    it.copy(
                        aiChatMessages = it.aiChatMessages + IngredientAiChatMessage("assistant", reply),
                        aiChatSending = false
                    )
                }
            } catch (e: Exception) {
                Log.e("IngredientAI", "Chat request failed", e)
                _uiState.update { it.copy(aiChatSending = false, aiError = e.message ?: "Unable to send your question.") }
            }
        }
    }

    private fun currentUserId(): String? =
        try { supabase.auth.currentUserOrNull()?.id } catch (_: Exception) { null }

    // ==========================================
    // CREATE (Non-null required Min & Max Shelf Life)
    // ==========================================
    fun create() {
        val s = _uiState.value
        if (s.isSaving) return

        val name = s.ingredientName.trim()
        if (name.isBlank()) {
            _uiState.update { it.copy(error = "Ingredient name is required.") }
            return
        }

        val isDuplicate = _ingredients.value.any {
            it.ingredientName.trim().equals(name, ignoreCase = true)
        }
        if (isDuplicate) {
            _uiState.update { it.copy(error = "An ingredient named \"$name\" already exists.") }
            return
        }

        val weight: Double? = if (s.quantityText.isNotBlank()) {
            val parsed = s.quantityText.trim().toDoubleOrNull()
            if (parsed == null || !parsed.isFinite() || parsed <= 0.0) {
                _uiState.update { it.copy(error = "Quantity must be a number greater than 0.") }
                return
            }
            parsed
        } else null

        val minParsed = s.minExpiryDays.trim().toIntOrNull()
        if (s.minExpiryDays.isBlank() || minParsed == null || minParsed <= 0 || minParsed > Short.MAX_VALUE) {
            _uiState.update { it.copy(error = "Min expiry days is required and must be a positive number.") }
            return
        }

        val maxParsed = s.maxExpiryDays.trim().toIntOrNull()
        if (s.maxExpiryDays.isBlank() || maxParsed == null || maxParsed <= 0 || maxParsed > Short.MAX_VALUE) {
            _uiState.update { it.copy(error = "Max expiry days is required and must be a positive number.") }
            return
        }

        if (minParsed > maxParsed) {
            _uiState.update { it.copy(error = "Min expiry days cannot be greater than max expiry days.") }
            return
        }

        val minDays: Short = minParsed.toShort()
        val maxDays: Short = maxParsed.toShort()

        val uid = currentUserId()
        if (uid.isNullOrBlank()) {
            _uiState.update { it.copy(error = "Please sign in before creating an ingredient.") }
            return
        }

        _uiState.update { it.copy(isSaving = true, error = null) }

        viewModelScope.launch {
            try {
                val persistedPath = s.imagePath?.let { path ->
                    withContext(Dispatchers.IO) {
                        try {
                            if (path.startsWith("/data")) path
                            else saveImageToInternalStorage(getApplication(), Uri.parse(path))
                        } catch (e: Exception) {
                            Log.e("IngredientSync", "Image save failed", e)
                            null
                        }
                    }
                }

                val ingredient = Ingredient(
                    ingredientName = name,
                    category = s.category.takeIf { it.isNotEmpty() },
                    weight = weight,
                    unit = s.unit.takeIf { it.isNotEmpty() },
                    description = s.description.takeIf { it.isNotEmpty() },
                    image = null,
                    localImagePath = persistedPath,
                    minExpiredDuration = minDays,
                    maxExpiredDuration = maxDays,
                    createAt = System.currentTimeMillis(),
                    updateAt = System.currentTimeMillis(),
                    isPublish = publishOnCreate,
                    userId = uid
                )

                val localId = dao.insert(ingredient.toEntity())
                Log.d("IngredientSync", "Saved locally: id=localId,publish=publishOnCreate, image=$persistedPath")

                _uiState.update { it.copy(isSaving = false, saved = true) }
                yield()
                _uiState.update {
                    it.copy(
                        ingredientName = "", category = "", quantityText = "",
                        unit = "", description = "", imagePath = null,
                        minExpiryDays = "", maxExpiryDays = ""
                    )
                }

                uploadImageOnly(localId)

                if (publishOnCreate) {
                    publishIngredientToSupabase(localId)
                }
            } catch (e: Exception) {
                Log.e("IngredientSync", "Save failed", e)
                _uiState.update { it.copy(isSaving = false, error = com.example.smartpantry.core.userMessage(e)) }
            }
        }
    }

    private fun uploadImageOnly(localId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val entity = dao.getById(localId) ?: return@launch
                val localPath = entity.localImagePath ?: return@launch
                if (entity.image != null) return@launch

                val file = File(localPath)
                if (!file.exists()) {
                    Log.e("IngredientSync", "Local image file missing: $localPath")
                    return@launch
                }

                Log.d("IngredientSync", "Uploading image: ${file.length()} bytes")
                val remoteUrl = uploadIngredientImage(Uri.fromFile(file), getApplication())
                Log.d("IngredientSync", "Image uploaded: $remoteUrl")

                if (remoteUrl != null) {
                    val updated = entity.toModel().copy(image = remoteUrl)
                    dao.insert(updated.toEntity())
                }
            } catch (e: Exception) {
                Log.e("IngredientSync", "Image upload failed", e)
            }
        }
    }

    private fun publishIngredientToSupabase(localId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val entity = dao.getById(localId) ?: return@launch
                val model = entity.toModel().copy(isPublish = true)
                dao.insert(model.toEntity())
                val created = createIngredient(model)
                if (created.ingredientId != null && created.ingredientId > 0) {
                    dao.deleteById(localId)
                    dao.insert(
                        created.copy(localImagePath = model.localImagePath ?: created.localImagePath)
                            .toEntity()
                    )
                }
                Log.d("IngredientSync", "Published to Supabase: id=$localId")
            } catch (e: Exception) {
                Log.e("IngredientSync", "Publish failed", e)
            }
        }
    }

    fun syncPendingImages() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val uid = currentUserId() ?: return@launch
                val all = dao.observeForUser(uid).first()
                all.filter { it.userId == uid && it.localImagePath != null && it.image == null }
                    .forEach { uploadImageOnly(it.id) }
            } catch (e: Exception) {
                Log.e("IngredientSync", "Pending sync failed", e)
            }
        }
    }

    fun refreshIngredients(force: Boolean = false) {
        val uid = currentUserId() ?: return
        val now = System.currentTimeMillis()
        if (!force && (now - lastSyncTime) < syncIntervalMs) return
        if (_isRefreshing.value) return

        _isRefreshing.value = true
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    dao.deleteOtherUsersPrivate(uid)
                }
                val remote = getIngredients()
                if (remote.isNotEmpty()) {
                    dao.insertAll(remote.map { it.toEntity() })
                }
                lastSyncTime = System.currentTimeMillis()
            } catch (e: Exception) {
                Log.e("IngredientSync", "Refresh failed", e)
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    fun updateIngredient(id: Long?, updated: Ingredient) {
        if (id == null || id <= 0L) return
        val cleanName = updated.ingredientName.trim()
        if (cleanName.isBlank()) return

        val isDuplicate = _ingredients.value.any {
            it.ingredientId != id && it.ingredientName.trim().equals(cleanName, ignoreCase = true)
        }
        if (isDuplicate) {
            _uiState.update { it.copy(error = "An ingredient named \"$cleanName\" already exists.") }
            return
        }

        if (updated.weight != null && (!updated.weight.isFinite() || updated.weight <= 0.0)) return
        val minD = updated.minExpiredDuration ?: return
        val maxD = updated.maxExpiredDuration ?: return
        if (minD <= 0 || maxD <= 0 || minD > maxD) return

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val uid = currentUserId() ?: return@launch
                val existing = dao.getById(id) ?: return@launch
                if (existing.userId != uid) return@launch

                val merged = updated.copy(
                    ingredientId = id,
                    ingredientName = cleanName,
                    userId = uid,
                    updateAt = System.currentTimeMillis()
                )
                dao.insert(merged.toEntity())
                com.example.smartpantry.storage.remote.updateIngredient(id, merged)
                refreshIngredients(force = true)
            } catch (e: Exception) {
                Log.e("IngredientSync", "Update failed", e)
            }
        }
    }

    fun deleteIngredient(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val uid = currentUserId() ?: return@launch
                val existing = dao.getById(id) ?: return@launch
                if (existing.userId != uid) return@launch

                deleteLocalImage(existing.localImagePath)
                dao.deleteById(id)
                com.example.smartpantry.storage.remote.deleteIngredient(id)
                refreshIngredients(force = true)
            } catch (e: Exception) {
                Log.e("IngredientSync", "Delete failed", e)
            }
        }
    }

    fun togglePublish(id: Long, ing: Ingredient, targetPublish: Boolean? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val uid = currentUserId() ?: return@launch
                val existing = dao.getById(id) ?: return@launch
                if (existing.userId != uid) return@launch

                val newState = targetPublish ?: !(ing.isPublish ?: false)
                val updated = ing.copy(
                    ingredientId = id,
                    isPublish = newState,
                    userId = uid,
                    updateAt = System.currentTimeMillis()
                )
                dao.insert(updated.toEntity())

                if (newState) {
                    uploadImageOnly(id)
                    val created = createIngredient(updated)
                    if (created.ingredientId != null && created.ingredientId > 0 && created.ingredientId != id) {
                        dao.deleteById(id)
                        dao.insert(
                            created.copy(localImagePath = updated.localImagePath ?: created.localImagePath)
                                .toEntity()
                        )
                    }
                    Log.d("IngredientSync", "Published to Supabase: localId=id,remoteId={created.ingredientId}")
                } else {
                    com.example.smartpantry.storage.remote.deleteIngredient(id)
                    Log.d("IngredientSync", "Unpublished from Supabase: id=$id")
                }
            } catch (e: Exception) {
                Log.e("IngredientSync", "Toggle publish failed", e)
                _uiState.update {
                    it.copy(error = e.localizedMessage ?: "Failed to sync publish status to Supabase.")
                }
            }
        }
    }
}

