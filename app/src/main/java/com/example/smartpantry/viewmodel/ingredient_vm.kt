package com.example.smartpantry.viewmodel

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.smartpantry.Ai.IngredientAiChatMessage
import com.example.smartpantry.Ai.IngredientAiPriceCache
import com.example.smartpantry.Ai.IngredientAiRepository
import com.example.smartpantry.Ai.IngredientAiSuggestion
import com.example.smartpantry.model.Ingredient
import com.example.smartpantry.model.quantityText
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
    val ingredientAppliedAiSuggestion: IngredientAiSuggestion? = null,
    val aiTab: String = "suggestions",
    val aiChatInput: String = "",
    val aiChatMessages: List<IngredientAiChatMessage> = emptyList(),
    val aiChatSending: Boolean = false,
) {
    val canSubmit: Boolean get() = ingredientName.isNotBlank() && unit.isNotBlank() && !isSaving
}

@OptIn(ExperimentalCoroutinesApi::class)
class IngredientViewModel(app: Application) : AndroidViewModel(app) {
    private val dao by lazy { AppDatabase.get(app).ingredientDao() }

    private val allowedCategories = listOf(
        "Vegetable", "Fruit", "Meat", "Poultry", "Seafood",
        "Dairy & Eggs", "Grains & Noodles", "Legumes & Nuts",
        "Oils & Fats", "Spices & Herbs", "Condiments & Sauces",
        "Baking & Sweeteners", "Canned & Jarred", "Frozen Foods",
        "Beverages", "Other"
    )
    private val allowedUnits = listOf("g", "kg", "mL", "L")

    private val activeUserId: Flow<String?> = supabase.auth.sessionStatus
        .map { status ->
            when (status) {
                is SessionStatus.Authenticated -> status.session.user?.id?.trim()?.takeIf { it.isNotBlank() }
                else -> supabase.auth.currentUserOrNull()?.id?.trim()?.takeIf { it.isNotBlank() }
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
                    withContext(Dispatchers.IO) { dao.deleteOtherUsersPrivate(uid) }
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
                saved = false,
                aiSuggestion = null,
                ingredientAppliedAiSuggestion = null
            )
        }
    }


    fun canEditIngredient(ingredient: Ingredient): Boolean {
        val uid = currentUserId() ?: return false
        return ingredient.userId?.trim().equals(uid, ignoreCase = true)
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
            "ml" -> "mL"; "l" -> "L"; "kg" -> "kg"; "g" -> "g"; else -> "g"
        }
    }

    private fun formatUnitQty(value: Double): String =
        quantityText(value.takeIf { it.isFinite() && it > 0.0 } ?: 1.0)

    fun openAiAssistant() {
        _uiState.update { it.copy(aiDialogVisible = true, aiError = null, aiTab = "suggestions") }
        if (_uiState.value.ingredientName.isNotBlank()) requestAiSuggestions()
    }
    fun closeAiAssistant() = _uiState.update { it.copy(aiDialogVisible = false, aiError = null) }
    fun setAiTab(tab: String) = _uiState.update { it.copy(aiTab = tab, aiError = null) }
    fun onAiChatInputChange(value: String) = _uiState.update { it.copy(aiChatInput = value) }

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
        val cleanUnit = suggestion.unit.trim()

        if (cleanUnit.isBlank()) {
            _uiState.update {
                it.copy(
                    aiError = "Quantity unit is required. Please select a unit."
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                ingredientName = suggestion.normalizedName.trim()
                    .ifBlank { it.ingredientName },
                category = restrictCategory(suggestion.category),
                quantityText = formatUnitQty(suggestion.unitQuantity),
                unit = restrictUnit(cleanUnit),
                minExpiryDays = suggestion.minExpiryDays.toString(),
                maxExpiryDays = suggestion.maxExpiryDays.toString(),
                description = suggestion.description.trim(),
                ingredientAppliedAiSuggestion = suggestion,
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
        val userMessage = IngredientAiChatMessage(role = "user", text = message)
        _uiState.update {
            it.copy(
                aiChatMessages = it.aiChatMessages + userMessage,
                aiChatInput = "", aiChatSending = true, aiError = null, aiTab = "chat"
            )
        }
        viewModelScope.launch {
            try {
                val accessToken = supabase.auth.currentSessionOrNull()?.accessToken
                    ?: throw IllegalStateException("Please sign in again before chatting with AI.")
                val reply = IngredientAiRepository.chat(accessToken, ingredientName, message, current.aiChatMessages)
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
        try { supabase.auth.currentUserOrNull()?.id?.trim()?.takeIf { it.isNotBlank() } } catch (_: Exception) { null }

    fun create() {
        val s = _uiState.value
        if (s.isSaving) return

        val name = s.ingredientName.trim()
        if (name.isBlank()) { _uiState.update { it.copy(error = "Ingredient name is required.") }; return }

        if (s.ingredientName.length > 50) {
            _uiState.update { it.copy(error = "Name cannot exceed 50 characters.") }; return
        }

        if (s.unit.isBlank()) {
            _uiState.update { it.copy(error = "Quantity unit is required.") }; return
        }

        val weight: Double? = if (s.quantityText.isNotBlank()) {
            val parsed = s.quantityText.trim().toDoubleOrNull()
            if (parsed == null || !parsed.isFinite() || parsed <= 0.0  ) {
                _uiState.update { it.copy(error = "Qty must be > 0.") }; return
            }else if(parsed >2000000){
                _uiState.update { it.copy(error = "Qty must be < 2000000.") }; return
            }
            parsed
        } else null

        val minParsed = s.minExpiryDays.trim().toIntOrNull()
        if (s.minExpiryDays.isBlank() || minParsed == null || minParsed <= 0 || minParsed > Short.MAX_VALUE) {
            _uiState.update { it.copy(error = "Min expiry days is required.") }; return
        }
        val maxParsed = s.maxExpiryDays.trim().toIntOrNull()
        if (s.maxExpiryDays.isBlank() || maxParsed == null || maxParsed <= 0 || maxParsed > Short.MAX_VALUE) {
            _uiState.update { it.copy(error = "Max expiry days is required.") }; return
        }
        if (minParsed > maxParsed) {
            _uiState.update { it.copy(error = "Min expiry cannot exceed max expiry.") }; return
        }
        if (s.description.length > 5000) {
            _uiState.update { it.copy(error = "Description cannot exceed 5000 characters.") }; return
        }

        val minDays: Short = minParsed.toShort()
        val maxDays: Short = maxParsed.toShort()

        val uid = currentUserId()
        if (uid.isNullOrBlank()) { _uiState.update { it.copy(error = "Please sign in first.") }; return }

        val shouldPublish = publishOnCreate
        publishOnCreate = false

        _uiState.update { it.copy(isSaving = true, error = null) }

        viewModelScope.launch {
            try {
                val persistedPath = s.imagePath?.let { path ->
                    withContext(Dispatchers.IO) {
                        try {
                            if (path.startsWith("/data")) path
                            else saveImageToInternalStorage(getApplication(), Uri.parse(path))
                        } catch (e: Exception) { Log.e("IngredientSync", "Image save failed", e); null }
                    }
                }

                val tempId = withContext(Dispatchers.IO) {
                    val min = dao.getMinLocalId() ?: 0L
                    if (min >= 0L) -1L else min - 1L
                }

                val now = System.currentTimeMillis()
                val draft = Ingredient(
                    ingredientId = tempId,
                    ingredientName = name,
                    category = s.category.takeIf { it.isNotEmpty() },
                    weight = weight,
                    unit = s.unit.trim(),
                    description = s.description.takeIf { it.isNotEmpty() },
                    image = null,
                    localImagePath = persistedPath,
                    minExpiredDuration = minDays,
                    maxExpiredDuration = maxDays,
                    createAt = now,
                    updateAt = now,
                    isPublish = shouldPublish,
                    userId = uid
                )
                withContext(Dispatchers.IO) {
                    dao.insert(draft.toEntity().copy(syncState = "pending_create"))
                }


                s.ingredientAppliedAiSuggestion?.let { suggestion ->
                    if (
                        suggestion.normalizedName.trim()
                            .equals(name, ignoreCase = true) &&
                        suggestion.category.equals(s.category, ignoreCase = true)
                    ) {
                        IngredientAiPriceCache.save(
                            userId = uid,
                            ingredientId = tempId,
                            suggestion = suggestion
                        )
                    }
                }


                _uiState.update { it.copy(isSaving = false, saved = true) }
                yield()
                _uiState.update {
                    it.copy(
                        ingredientName = "", category = "", quantityText = "",
                        unit = "", description = "", imagePath = null,
                        minExpiryDays = "", maxExpiryDays = ""
                    )
                }

                if (isDeviceOnline(getApplication())) {
                    tryPublishPending(tempId)
                }
            } catch (e: Exception) {
                Log.e("IngredientSync", "Save failed", e)
                _uiState.update { it.copy(isSaving = false, error = com.example.smartpantry.core.userMessage(e)) }
            }
        }
    }

    private suspend fun tryPublishPending(localId: Long) {
        withContext(Dispatchers.IO) {
            val entity = dao.getById(localId) ?: return@withContext
            try {
                val remoteImageUrl = entity.localImagePath?.let { path ->
                    val file = File(path)
                    if (file.exists()) {
                        try { uploadIngredientImage(Uri.fromFile(file), getApplication()) }
                        catch (e: Exception) { null }
                    } else null
                }

                val created = createIngredient(
                    entity.toModel().copy(ingredientId = null, image = remoteImageUrl)
                )
                val remoteId = created.ingredientId ?: return@withContext

                entity.userId?.let { uid ->
                    IngredientAiPriceCache.move(
                        userId = uid,
                        oldId = localId,
                        newId = remoteId
                    )
                }

                dao.replaceLocalWithRemote(
                    oldLocalId = localId,
                    remote = created.toEntity().copy(
                        syncState = "synced",
                        localImagePath = entity.localImagePath ?: created.localImagePath
                    )
                )

                val uid = entity.userId?.trim()?.takeIf { it.isNotBlank() } ?: currentUserId()
                if (uid != null && localId < 0L) {
                    val db = AppDatabase.get(getApplication())
                    val userDao = db.ingredientUserDao()
                    val affectedBatches = userDao.getAllByUser(uid)
                        .filter { it.ingredientId == localId }
                    for (batch in affectedBatches) {
                        val nextBatchSync = if (batch.id < 0L) "pending_create" else "pending_update"
                        userDao.insert(batch.copy(ingredientId = remoteId, syncState = nextBatchSync))
                    }

                    val recipeIngDao = db.recipeIngredientDao()
                    val affectedRecipeIngs = recipeIngDao.getAll()
                        .filter { it.ingredientId == localId }
                    for (recIng in affectedRecipeIngs) {
                        val nextRecSync = if (recIng.id < 0L) "pending_create" else "pending_update"
                        recipeIngDao.insert(recIng.copy(ingredientId = remoteId, syncState = nextRecSync))
                    }
                }

                Log.d("IngredientSync", "Synced: $localId -> $remoteId")
            } catch (e: Exception) {
                Log.w("IngredientSync", "Still pending: $localId", e)
            }
        }
    }

    fun syncPendingImages() {
        if (!isDeviceOnline(getApplication())) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val uid = currentUserId() ?: return@launch
                val all = dao.observeForUser(uid).first()
                all.filter {
                    it.userId?.trim().equals(uid, ignoreCase = true) &&
                            it.localImagePath != null &&
                            it.image == null &&
                            it.syncState == "synced"
                }.forEach { entity ->
                    try {
                        val file = File(entity.localImagePath!!)
                        if (!file.exists()) return@forEach
                        val url = uploadIngredientImage(Uri.fromFile(file), getApplication()) ?: return@forEach
                        val updated = entity.toModel().copy(image = url)
                        com.example.smartpantry.storage.remote.updateIngredient(entity.ingredientId, updated)
                        dao.insert(updated.toEntity().copy(syncState = "synced"))
                    } catch (e: Exception) {
                        Log.e("IngredientSync", "Pending image sync failed for ${entity.ingredientId}", e)
                    }
                }
            } catch (e: Exception) {
                Log.e("IngredientSync", "Pending sync failed", e)
            }
        }
    }

    fun refreshIngredients(force: Boolean = false) {
        if (!isDeviceOnline(getApplication())) {
            Log.d("IngredientSync", "Device offline, skipping refresh to protect cache.")
            return
        }

        val uid = currentUserId() ?: return
        val now = System.currentTimeMillis()
        if (!force && (now - lastSyncTime) < syncIntervalMs) return
        if (_isRefreshing.value) return

        _isRefreshing.value = true
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { dao.deleteOtherUsersPrivate(uid) }

                val pendingCreates = withContext(Dispatchers.IO) { dao.getPendingCreates(uid) }
                for (row in pendingCreates) {
                    tryPublishPending(row.ingredientId)
                }

                val pendingUpdates = withContext(Dispatchers.IO) { dao.getPendingUpdates(uid) }
                val failedUpdateIds = mutableSetOf<Long>()
                for (row in pendingUpdates) {
                    try {
                        com.example.smartpantry.storage.remote.updateIngredient(
                            row.ingredientId,
                            row.toModel().copy(userId = uid)
                        )
                        withContext(Dispatchers.IO) {
                            dao.updateSyncState(row.ingredientId, "synced")
                        }
                        Log.d("IngredientSync", "Replayed update: ${row.ingredientId}")
                    } catch (e: Exception) {
                        failedUpdateIds.add(row.ingredientId)
                        Log.w("IngredientSync", "Update replay failed: ${row.ingredientId}", e)
                    }
                }

                val pendingDeletes = withContext(Dispatchers.IO) { dao.getPendingDeletes(uid) }
                val failedDeleteIds = mutableSetOf<Long>()
                for (row in pendingDeletes) {
                    try {
                        com.example.smartpantry.storage.remote.deleteIngredient(row.ingredientId)
                        withContext(Dispatchers.IO) {
                            deleteLocalImage(row.localImagePath)
                            dao.deleteById(row.ingredientId)
                        }
                        Log.d("IngredientSync", "Replayed delete: ${row.ingredientId}")
                    } catch (e: Exception) {
                        failedDeleteIds.add(row.ingredientId)
                        Log.w("IngredientSync", "Delete replay failed: ${row.ingredientId}", e)
                    }
                }

                val remote = getIngredients().filterNot {
                    it.ingredientId in failedDeleteIds || it.ingredientId in failedUpdateIds
                }
                if (remote.isNotEmpty()) {
                    withContext(Dispatchers.IO) {
                        dao.insertAll(remote.map { it.toEntity().copy(syncState = "synced") })
                    }
                }

                val remoteIds = remote.mapNotNull { it.ingredientId }.toSet()
                withContext(Dispatchers.IO) {
                    if (remoteIds.isEmpty()) {
                        dao.deleteAllSyncedForUser(uid)
                    } else {
                        dao.deleteSyncedNotIn(uid, remoteIds)
                    }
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
        if (id == null || id == 0L) return
        val cleanName = updated.ingredientName.trim()
        if (cleanName.isBlank()) { _uiState.update { it.copy(error = "Ingredient name is required.") }; return }

        if (updated.unit.isNullOrBlank()) {
            _uiState.update { it.copy(error = "Quantity unit is required.") }; return
        }

        if (updated.weight != null && (!updated.weight.isFinite() || updated.weight <= 0.0)) {
            _uiState.update { it.copy(error = "Quantity must be a number greater than 0.") }; return
        }
        val minD = updated.minExpiredDuration; val maxD = updated.maxExpiredDuration
        if (minD == null || maxD == null) { _uiState.update { it.copy(error = "Min and max expiry days are required.") }; return }
        if (minD <= 0 || maxD <= 0) { _uiState.update { it.copy(error = "Expiry days must be positive.") }; return }
        if (minD > maxD) { _uiState.update { it.copy(error = "Min expiry cannot exceed max expiry.") }; return }

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val uid = currentUserId() ?: return@launch
                val existing = dao.getById(id) ?: return@launch
                if (!existing.userId.isNullOrBlank() && !existing.userId.trim().equals(uid, ignoreCase = true)) {
                    return@launch
                }

                val finalLocalPath = when {
                    updated.localImagePath.isNullOrBlank() -> existing.localImagePath
                    updated.localImagePath!!.startsWith("/data") -> updated.localImagePath
                    else -> try {
                        saveImageToInternalStorage(getApplication(), Uri.parse(updated.localImagePath!!))
                    } catch (_: Exception) { existing.localImagePath }
                }
                val imageChanged = finalLocalPath != existing.localImagePath
                if (imageChanged) existing.localImagePath?.let { deleteLocalImage(it) }

                val merged = updated.copy(
                    ingredientId = id,
                    ingredientName = cleanName,
                    unit = updated.unit.trim(),
                    userId = uid,
                    createAt = existing.createAt,
                    updateAt = System.currentTimeMillis(),
                    localImagePath = finalLocalPath,
                    image = if (imageChanged) null else (updated.image ?: existing.image)
                )

                if (id < 0L) {
                    dao.insert(merged.toEntity().copy(syncState = "pending_create"))
                    if (isDeviceOnline(getApplication())) {
                        tryPublishPending(id)
                    }
                    return@launch
                }

                dao.insert(merged.toEntity().copy(syncState = "pending_update"))

                if (isDeviceOnline(getApplication())) {
                    try {
                        var remoteUrl = merged.image
                        if (remoteUrl.isNullOrBlank() && !finalLocalPath.isNullOrBlank()) {
                            val file = File(finalLocalPath)
                            if (file.exists()) {
                                remoteUrl = uploadIngredientImage(Uri.fromFile(file), getApplication())
                            }
                        }
                        val payload = merged.copy(image = remoteUrl)
                        com.example.smartpantry.storage.remote.updateIngredient(id, payload)
                        dao.insert(payload.toEntity().copy(syncState = "synced"))
                    } catch (e: Exception) {
                        Log.d("IngredientSync", "Offline/remote update queued: id=$id", e)
                    }
                } else {
                    Log.d("IngredientSync", "Offline update queued: id=$id")
                }
            } catch (e: Exception) {
                Log.e("IngredientSync", "Update failed", e)
                _uiState.update { it.copy(error = "Failed to update ingredient. Try again.") }
            }
        }
    }

    fun deleteIngredient(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val uid = currentUserId() ?: return@launch
                val existing = dao.getById(id) ?: return@launch
                if (!existing.userId.isNullOrBlank() && !existing.userId.trim().equals(uid, ignoreCase = true)) {
                    return@launch
                }

                if (id < 0L) {
                    deleteLocalImage(existing.localImagePath)
                    dao.deleteById(id)
                    return@launch
                }

                dao.updateSyncState(id, "pending_delete")

                if (isDeviceOnline(getApplication())) {
                    try {
                        com.example.smartpantry.storage.remote.deleteIngredient(id)
                        deleteLocalImage(existing.localImagePath)
                        dao.deleteById(id)
                    } catch (e: Exception) {
                        Log.d("IngredientSync", "Offline/remote delete queued: $id", e)
                    }
                } else {
                    Log.d("IngredientSync", "Offline delete queued: $id")
                }
            } catch (e: Exception) {
                Log.e("IngredientSync", "Delete failed", e)
                _uiState.update { it.copy(error = "Failed to delete. Try again.") }
            }
        }
    }

    fun togglePublish(id: Long, ing: Ingredient, targetPublish: Boolean? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val uid = currentUserId() ?: return@launch
                val existing = dao.getById(id) ?: return@launch
                if (!existing.userId.isNullOrBlank() && !existing.userId.trim().equals(uid, ignoreCase = true)) {
                    return@launch
                }

                val currentPublish = existing.toModel().isPublish ?: false
                val newState = targetPublish ?: !currentPublish
                val updated = existing.toModel().copy(
                    isPublish = newState,
                    userId = uid,
                    updateAt = System.currentTimeMillis()
                )

                if (id < 0L) {
                    dao.insert(updated.copy(ingredientId = id).toEntity().copy(syncState = "pending_create"))
                    return@launch
                }

                dao.insert(updated.toEntity().copy(syncState = "pending_update"))

                if (isDeviceOnline(getApplication())) {
                    try {
                        com.example.smartpantry.storage.remote.updateIngredient(id, updated)
                        dao.insert(updated.toEntity().copy(syncState = "synced"))
                    } catch (e: Exception) {
                        Log.d("IngredientSync", "Offline publish toggle queued: id=$id", e)
                    }
                } else {
                    Log.d("IngredientSync", "Offline publish toggle queued: id=$id")
                }
            } catch (e: Exception) {
                Log.e("IngredientSync", "Toggle publish failed", e)
                _uiState.update { it.copy(error = "Failed to update publish status.") }
            }
        }
    }
}

private fun isDeviceOnline(context: android.content.Context): Boolean {
    val cm = context.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager ?: return true
    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false
    return caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}