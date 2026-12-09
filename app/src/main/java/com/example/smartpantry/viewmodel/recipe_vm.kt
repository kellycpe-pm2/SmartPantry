package com.example.smartpantry.viewmodel

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.smartpantry.Screen.CommunityScreen.UnitConversionHelper
import com.example.smartpantry.Screen.CommunityScreen.cleanInput
import com.example.smartpantry.Screen.CommunityScreen.ingredientProblem
import com.example.smartpantry.Screen.CommunityScreen.stepProblem
import com.example.smartpantry.model.DraftIngredient
import com.example.smartpantry.model.Recipe
import com.example.smartpantry.model.RecipeDraft
import com.example.smartpantry.model.RecipeIngredient
import com.example.smartpantry.storage.local.AppDatabase
import com.example.smartpantry.storage.local.deleteLocalImage
import com.example.smartpantry.storage.local.saveImageToInternalStorage
import com.example.smartpantry.storage.local.toEntity
import com.example.smartpantry.storage.local.toModel
import com.example.smartpantry.storage.remote.CommunityRepository
import com.example.smartpantry.storage.remote.createRecipe
import com.example.smartpantry.storage.remote.createRecipeIngredient
import com.example.smartpantry.storage.remote.deleteRecipe as deleteRecipeRemote
import com.example.smartpantry.storage.remote.deleteRecipeIngredient as deleteIngredientRemote
import com.example.smartpantry.storage.remote.deleteRecipeIngredients as deleteIngredientsRemote
import com.example.smartpantry.storage.remote.getRecipeIngredientsFromRemote
import com.example.smartpantry.storage.remote.getRecipes
import com.example.smartpantry.storage.remote.supabase
import com.example.smartpantry.storage.remote.updateIngredientUser
import com.example.smartpantry.storage.remote.updateRecipe as updateRecipeRemote
import com.example.smartpantry.storage.remote.updateRecipeIngredient as updateRecipeIngredientRemote
import com.example.smartpantry.storage.remote.uploadRecipeImage
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

data class CreateRecipeUiState(
    val recipeName: String = "",
    val category: String = "",
    val description: String = "",
    val cookingSteps: List<String> = listOf(""),
    val isVegan: Boolean = false,
    val imagePath: String? = null,
    val isSaving: Boolean = false,
    val error: String? = null,
    val saved: Boolean = false,
) {
    val canSubmit: Boolean get() = recipeName.isNotBlank() && !isSaving
}

data class RecipeDetailIngredient(
    val ingredientId: Long,
    val ingredientName: String,
    val category: String?,
    val description: String?,
    val image: String?,
    val requiredQuantity: Double,
    val requiredUnit: String,
    val availableQuantity: Double,
    val availableUnit: String,
    val expiryDate: Long?
) {
    val isAvailable: Boolean
        get() = availableQuantity >= requiredQuantity
}

data class RecommendedRecipeResult(
    val recipe: Recipe,
    val expiredRate: Double,
    val totalScore: Double,
    val totalQuantity: Double,
    val matchingCount: Int,
    val totalIngredients: Int,
    val missingIngredients: List<String> = emptyList()
) {
    val displayPercentage: Int get() = (expiredRate * 100).toInt()
}

private data class UsedRow(
    val name: String,
    val category: String,
    val qty: Double,
    val unit: String,
    val batchId: Long
)

@OptIn(ExperimentalCoroutinesApi::class)
class recipe_vm(app: Application) : AndroidViewModel(app) {

    private val dao by lazy { AppDatabase.get(app).recipeDao() }
    private val ingredientDao by lazy { AppDatabase.get(app).recipeIngredientDao() }
    private val masterIngredientDao by lazy { AppDatabase.get(app).ingredientDao() }
    private val ingredientUserDao by lazy { AppDatabase.get(app).ingredientUserDao() }

    private val activeUserId: Flow<String?> = supabase.auth.sessionStatus
        .map { status ->
            when (status) {
                is SessionStatus.Authenticated -> status.session.user?.id?.trim()?.takeIf { it.isNotBlank() }
                else -> supabase.auth.currentUserOrNull()?.id?.trim()?.takeIf { it.isNotBlank() }
            }
        }
        .distinctUntilChanged()

    private val _recipes = MutableStateFlow<List<Recipe>>(emptyList())
    val recipes: StateFlow<List<Recipe>> = _recipes.asStateFlow()

    private val _recommendedRecipes = MutableStateFlow<List<RecommendedRecipeResult>>(emptyList())
    val recommendedRecipes: StateFlow<List<RecommendedRecipeResult>> = _recommendedRecipes.asStateFlow()

    private val _uiState = MutableStateFlow(CreateRecipeUiState())
    val uiState: StateFlow<CreateRecipeUiState> = _uiState.asStateFlow()

    private val activeLoadingJobs = AtomicInteger(0)
    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()
    val isSyncing: StateFlow<Boolean> = _isLoading.asStateFlow()

    private var activePublishRecipeId: Long? = null
    private var activePublishRequestId: String? = null

    private val connectivityManager =
        app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private val networkCallbackRegistered = AtomicBoolean(false)
    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            viewModelScope.launch {
                if (isDeviceOnline()) {
                    syncPendingItems()
                }
            }
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            if (networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            ) {
                viewModelScope.launch {
                    syncPendingItems()
                }
            }
        }
    }

    private fun registerNetworkObserver() {
        val cm = connectivityManager ?: return
        if (!networkCallbackRegistered.compareAndSet(false, true)) return
        runCatching {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(request, networkCallback)
        }.onFailure { err ->
            networkCallbackRegistered.set(false)
            Log.w("RecipeSync", "Failed to register network callback", err)
        }
    }

    private fun unregisterNetworkObserver() {
        val cm = connectivityManager ?: return
        if (networkCallbackRegistered.compareAndSet(true, false)) {
            runCatching { cm.unregisterNetworkCallback(networkCallback) }
        }
    }

    override fun onCleared() {
        unregisterNetworkObserver()
        super.onCleared()
    }

    private fun beginLoading() {
        if (activeLoadingJobs.incrementAndGet() > 0) {
            _isLoading.value = true
        }
    }

    private fun endLoading() {
        val remaining = activeLoadingJobs.decrementAndGet()
        if (remaining <= 0) {
            activeLoadingJobs.set(0)
            _isLoading.value = false
        }
    }

    private fun currentUserId(): String? =
        supabase.auth.currentUserOrNull()?.id?.trim()?.takeIf { it.isNotBlank() }

    private fun isSameUser(left: String?, right: String?): Boolean {
        val a = left?.trim().orEmpty()
        val b = right?.trim().orEmpty()
        return a.isNotEmpty() && b.isNotEmpty() && a.equals(b, ignoreCase = true)
    }

    private fun isDeviceOnline(): Boolean {
        val cm = connectivityManager ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun isBatchValidAndNotExpired(
        expiredDate: Long,
        zone: ZoneId,
        today: LocalDate
    ): Boolean {
        if (expiredDate <= 0L) return true
        return Instant.ofEpochMilli(expiredDate).atZone(zone).toLocalDate() >= today
    }

    init {
        registerNetworkObserver()

        viewModelScope.launch {
            activeUserId.collect { uid ->
                if (uid.isNullOrBlank()) {
                    _recipes.value = emptyList()
                    _recommendedRecipes.value = emptyList()
                    _uiState.value = CreateRecipeUiState()
                } else {
                    withContext(Dispatchers.IO) {
                        dao.deleteOtherUsers(uid)
                        ingredientUserDao.deleteOtherUsers(uid)
                        if (isDeviceOnline()) {
                            masterIngredientDao.deleteOtherUsersPrivate(uid)
                        }
                    }
                    refreshRecipes()
                }
            }
        }

        viewModelScope.launch {
            activeUserId
                .flatMapLatest { uid ->
                    if (uid.isNullOrBlank()) flowOf(emptyList())
                    else dao.observeByUser(uid)
                }
                .collect { entities ->
                    _recipes.value = entities.map { it.toModel() }
                }
        }
    }

    fun onNameChange(v: String) = _uiState.update {
        it.copy(recipeName = cleanInput(v, 150, 0), error = null)
    }

    fun onCategoryChange(v: String) = _uiState.update { it.copy(category = v, error = null) }

    fun onDescriptionChange(v: String) = _uiState.update {
        it.copy(description = cleanInput(v, 5000, 8), error = null)
    }

    fun onStepsChange(steps: List<String>) = _uiState.update {
        it.copy(
            cookingSteps = steps.take(30).map { s -> cleanInput(s, 500, 2) },
            error = null
        )
    }

    fun onVeganChange(v: Boolean = false) = _uiState.update { it.copy(isVegan = v, error = null) }
    fun onImagePicked(path: String?) = _uiState.update { it.copy(imagePath = path, error = null) }
    fun clearError() = _uiState.update { it.copy(error = null) }
    fun consumeSaved() = _uiState.update { it.copy(saved = false) }

    fun getIngredientsFlow(recipeId: Long): Flow<List<RecipeIngredient>> =
        ingredientDao.getIngredientsForRecipe(recipeId)
            .map { list -> list.map { it.toModel() } }

    suspend fun getIngredientsForRecipeOnce(recipeId: Long): List<RecipeIngredient> =
        withContext(Dispatchers.IO) {
            try {
                ingredientDao.getIngredientsForRecipeOnce(recipeId).map { it.toModel() }
            } catch (_: Exception) {
                emptyList()
            }
        }

    private suspend fun resolvePersistedRecipeId(candidateId: Long, title: String): Long {
        if (candidateId != 0L && dao.getById(candidateId) != null) {
            return candidateId
        }
        val cleanTitle = title.trim()
        if (cleanTitle.isNotBlank()) {
            val matched = _recipes.value.firstOrNull { recipe ->
                recipe.recipeName.trim().equals(cleanTitle, ignoreCase = true)
            }
            val matchedId = matched?.recipeId
            if (matchedId != null && matchedId != 0L) return matchedId
        }
        return candidateId
    }

    fun saveRecipeFromDraft(
        draft: RecipeDraft,
        isEditingExisting: Boolean = true,
        communityVm: CommunityViewModel? = null,
        onSuccess: (personalRecipeId: Long) -> Unit = {}
    ) {
        if (_isLoading.value) return
        viewModelScope.launch {
            beginLoading()
            try {
                val result = withContext(Dispatchers.IO) {
                    val uid = currentUserId()
                    val localExisting = if (isEditingExisting && draft.recipeId != 0L) {
                        dao.getById(draft.recipeId)
                    } else {
                        null
                    }
                    val ownsRecipe = localExisting != null &&
                            (uid == null || localExisting.userId.isNullOrBlank() || isSameUser(localExisting.userId, uid))

                    if (isEditingExisting && ownsRecipe) {
                        updateFromDraft(draft)
                    } else {
                        saveDraftNow(draft.copy(recipeId = 0L))
                    }
                }
                val savedId = result.getOrThrow()
                val resolvedId = withContext(Dispatchers.IO) {
                    resolvePersistedRecipeId(savedId, draft.title)
                }

                if (isDeviceOnline()) {
                    try {
                        communityVm?.syncDraftToCommunitySuspend(
                            draft.copy(recipeId = resolvedId)
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w("RecipeSync", "Community sync deferred: ${e.message}")
                    }
                } else {
                    // TODO: Persist pending Community save_recipe operation in Room so it replays when back online
                    Log.d("RecipeSync", "Offline — community sync deferred for $resolvedId")
                }

                _uiState.update { it.copy(saved = true, error = null) }
                onSuccess(resolvedId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("RecipeSync", "saveRecipeFromDraft failed", e)
                _uiState.update {
                    it.copy(error = com.example.smartpantry.core.userMessage(e))
                }
            } finally {
                endLoading()
            }
        }
    }

    fun deleteRecipeEverywhere(
        recipeId: Long,
        communityRecipeId: Long = 0L,
        communityVm: CommunityViewModel? = null,
        onComplete: () -> Unit = {}
    ) {
        viewModelScope.launch {
            beginLoading()
            try {
                withContext(Dispatchers.IO) {
                    val uid = currentUserId()
                    val existing = dao.getById(recipeId)
                    if (existing != null) {
                        if (uid != null && !existing.userId.isNullOrBlank() && !isSameUser(existing.userId, uid)) {
                            Log.w("RecipeSync", "deleteRecipeEverywhere($recipeId): owner mismatch")
                            return@withContext
                        }

                        if (recipeId < 0L) {
                            existing.localRecipeImage?.let { deleteLocalImage(it) }
                            ingredientDao.deleteByRecipe(recipeId)
                            dao.deleteById(recipeId)
                            return@withContext
                        }

                        dao.updateSyncState(recipeId, "pending_delete")
                        if (isDeviceOnline()) {
                            try {
                                if (communityRecipeId > 0L && communityVm != null) {
                                    runCatching { communityVm.deleteCommunityRecipeOnly(communityRecipeId) }
                                }
                                deleteRecipeRemote(existing.id, uid ?: existing.userId)
                                deleteIngredientsRemote(existing.id)
                                existing.localRecipeImage?.let { deleteLocalImage(it) }
                                ingredientDao.deleteByRecipe(recipeId)
                                dao.deleteById(recipeId)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Log.d("RecipeSync", "Offline delete queued: $recipeId", e)
                            }
                        } else {
                            // TODO: Persist pending Community delete_recipe operation in Room for communityRecipeId
                            Log.d("RecipeSync", "Offline delete queued immediately: $recipeId")
                        }
                    } else if (recipeId != 0L) {
                        if (isDeviceOnline() && communityRecipeId > 0L && communityVm != null) {
                            runCatching { communityVm.deleteCommunityRecipeOnly(communityRecipeId) }
                        }
                        ingredientDao.deleteByRecipe(recipeId)
                        dao.deleteById(recipeId)
                    }
                }
                onComplete()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("RecipeSync", "deleteRecipeEverywhere failed", e)
                _uiState.update {
                    it.copy(error = com.example.smartpantry.core.userMessage(e))
                }
            } finally {
                endLoading()
            }
        }
    }

    fun restoreDeletedRecipe(
        recipe: Recipe,
        ingredients: List<RecipeIngredient> = emptyList(),
        onRestored: () -> Unit = {}
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val uid = currentUserId() ?: return@launch
                val targetId = recipe.recipeId ?: return@launch
                val isLocalOnly = targetId < 0L
                val syncState = if (isLocalOnly) "pending_create" else "pending_update"

                dao.insert(
                    recipe.copy(
                        recipeId = targetId,
                        userId = recipe.userId?.takeIf { it.isNotBlank() } ?: uid
                    ).toEntity().copy(
                        syncState = syncState,
                        pendingImagePath = if (isLocalOnly) recipe.localRecipeImage else null
                    )
                )

                if (ingredients.isNotEmpty()) {
                    ingredientDao.deleteByRecipe(targetId)
                    ingredientDao.insertAll(
                        ingredients.map { ing ->
                            ing.copy(
                                id = if (isLocalOnly) null else ing.id,
                                recipeId = targetId
                            ).toEntity().copy(syncState = syncState)
                        }
                    )
                }

                if (isDeviceOnline()) {
                    if (isLocalOnly) {
                        pushRecipeToSupabase(targetId)
                    } else {
                        refreshRecipes(force = true)
                    }
                }
                withContext(Dispatchers.Main) { onRestored() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("RecipeSync", "restoreDeletedRecipe failed", e)
            }
        }
    }

    suspend fun saveDraftNow(draft: RecipeDraft): Result<Long> = withContext(Dispatchers.IO) {
        try {
            val uid = currentUserId()
                ?: return@withContext Result.failure(IllegalStateException("Please sign in first."))

            val cleanName = draft.title.trim()
            if (cleanName.isBlank())
                return@withContext Result.failure(IllegalArgumentException("Recipe name is required."))
            draft.ingredientProblem()?.let {
                return@withContext Result.failure(IllegalArgumentException(it))
            }
            draft.stepProblem()?.let {
                return@withContext Result.failure(IllegalArgumentException(it))
            }

            val cleanSteps = draft.steps.map { it.trim() }.filter { it.isNotEmpty() }
            val localPath = draft.image.takeIf { it.isNotBlank() }?.let { path ->
                try {
                    if (path.startsWith("/data")) path
                    else saveImageToInternalStorage(getApplication(), Uri.parse(path))
                } catch (_: Exception) {
                    null
                }
            }

            val tempId = dao.getMinLocalId()?.let { if (it >= 0L) -1L else it - 1L } ?: -1L
            val localRecipe = Recipe(
                recipeId = tempId,
                recipeName = cleanName,
                recipeCategory = draft.category.ifBlank { draft.cuisine.ifBlank { "Other" } },
                isVegan = draft.vegan || draft.dietary.equals("Vegan", ignoreCase = true),
                description = draft.description.trim().ifBlank { null },
                cookingSteps = cleanSteps,
                createAt = System.currentTimeMillis(),
                localRecipeImage = localPath,
                recipeImage = null,
                userId = uid
            )

            dao.insert(
                localRecipe.toEntity().copy(
                    syncState = "pending_create",
                    pendingImagePath = localPath
                )
            )

            val draftIngredients = draft.ingredients
                .filter { it.id != 0L }
                .map { item: DraftIngredient ->
                    val qty = item.quantity.trim().toDoubleOrNull()
                        ?.takeIf { it.isFinite() && it > 0.0 } ?: 1.0
                    RecipeIngredient(
                        id = null,
                        recipeId = tempId,
                        ingredientId = item.id,
                        quantity = qty,
                        unit = item.unit.trim().ifBlank { "g" }
                    )
                }
            if (draftIngredients.isNotEmpty()) {
                ingredientDao.insertAll(draftIngredients.map {
                    it.toEntity().copy(syncState = "pending_create")
                })
            }

            if (isDeviceOnline()) {
                try {
                    pushRecipeToSupabase(tempId)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.d("RecipeSync", "Offline create queued: $tempId", e)
                }
            }

            Result.success(tempId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("RecipeSync", "saveDraftNow failed", e)
            Result.failure(e)
        }
    }

    suspend fun updateFromDraft(draft: RecipeDraft): Result<Long> = withContext(Dispatchers.IO) {
        try {
            val uid = currentUserId()
                ?: return@withContext Result.failure(IllegalStateException("Please sign in first."))

            val recipeId = draft.recipeId.takeIf { it != 0L }
                ?: return@withContext Result.failure(IllegalArgumentException("Missing recipe ID to update."))

            val existing = dao.getById(recipeId)
                ?: return@withContext Result.failure(IllegalStateException("Recipe not found."))

            if (!existing.userId.isNullOrBlank() && !isSameUser(existing.userId, uid))
                return@withContext Result.failure(IllegalStateException("You cannot edit another user's recipe."))

            val cleanName = draft.title.trim()
            if (cleanName.isBlank())
                return@withContext Result.failure(IllegalArgumentException("Recipe name is required."))
            draft.ingredientProblem()?.let {
                return@withContext Result.failure(IllegalArgumentException(it))
            }
            draft.stepProblem()?.let {
                return@withContext Result.failure(IllegalArgumentException(it))
            }

            val cleanSteps = draft.steps.map { it.trim() }.filter { it.isNotEmpty() }
            val finalLocalPath = when {
                draft.image.isBlank() -> existing.localRecipeImage
                draft.image.startsWith("/data") -> draft.image
                else -> try {
                    saveImageToInternalStorage(getApplication(), Uri.parse(draft.image))
                } catch (_: Exception) {
                    existing.localRecipeImage
                }
            }

            val imageChanged = finalLocalPath != existing.localRecipeImage
            if (imageChanged) {
                existing.localRecipeImage?.let { deleteLocalImage(it) }
            }

            val merged = existing.toModel().copy(
                recipeId = existing.id,
                recipeName = cleanName,
                recipeCategory = draft.category.ifBlank { draft.cuisine.ifBlank { "Other" } },
                isVegan = draft.vegan || draft.dietary.equals("Vegan", ignoreCase = true),
                description = draft.description.trim().ifBlank { null },
                cookingSteps = cleanSteps,
                localRecipeImage = finalLocalPath,
                recipeImage = if (imageChanged) null else existing.recipeImage,
                userId = uid
            )

            val targetSyncState = if (existing.id < 0L) "pending_create" else "pending_update"
            dao.insert(
                merged.toEntity().copy(
                    syncState = targetSyncState,
                    pendingImagePath = if (imageChanged) finalLocalPath else existing.pendingImagePath
                )
            )

            val draftIngredients = draft.ingredients
                .filter { it.id != 0L }
                .map { item: DraftIngredient ->
                    val qty = item.quantity.trim().toDoubleOrNull()
                        ?.takeIf { it.isFinite() && it > 0.0 } ?: 1.0
                    RecipeIngredient(
                        id = null,
                        recipeId = existing.id,
                        ingredientId = item.id,
                        quantity = qty,
                        unit = item.unit.trim().ifBlank { "g" }
                    )
                }
            ingredientDao.deleteByRecipe(existing.id)
            if (draftIngredients.isNotEmpty()) {
                ingredientDao.insertAll(draftIngredients.map {
                    it.toEntity().copy(syncState = "pending_create")
                })
            }

            if (isDeviceOnline()) {
                if (existing.id > 0L) {
                    try {
                        var remoteUrl = if (imageChanged) null else existing.recipeImage
                        if (remoteUrl.isNullOrBlank() && !finalLocalPath.isNullOrBlank()) {
                            val file = File(finalLocalPath)
                            if (file.exists()) {
                                remoteUrl = uploadRecipeImage(Uri.fromFile(file), getApplication())
                            }
                        }
                        updateRecipeRemote(existing.id, merged.copy(recipeImage = remoteUrl))
                        deleteIngredientsRemote(existing.id)

                        val localIngRows = ingredientDao.getIngredientsForRecipeOnce(existing.id)
                        var allIngredientsSynced = true
                        localIngRows.forEach { local ->
                            try {
                                val createdIng = createRecipeIngredient(
                                    local.toModel().copy(id = null, recipeId = existing.id)
                                )
                                val serverIngId = createdIng?.id
                                if (serverIngId != null) {
                                    ingredientDao.replaceId(
                                        local.id,
                                        local.copy(id = serverIngId, syncState = "synced")
                                    )
                                } else {
                                    ingredientDao.updateSyncState(local.id, "synced")
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                allIngredientsSynced = false
                                Log.w("RecipeSync", "Ingredient sync failed for ${local.id}", e)
                            }
                        }
                        dao.replaceId(
                            existing.id,
                            merged.toEntity().copy(
                                syncState = if (allIngredientsSynced) "synced" else "pending_update",
                                recipeImage = remoteUrl,
                                pendingImagePath = null
                            )
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.d("RecipeSync", "Offline update queued: ${existing.id}", e)
                    }
                } else if (existing.id < 0L) {
                    try {
                        pushRecipeToSupabase(existing.id)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.d("RecipeSync", "Offline draft push deferred: ${existing.id}", e)
                    }
                }
            }

            Result.success(existing.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("RecipeSync", "updateFromDraft failed", e)
            Result.failure(e)
        }
    }

    suspend fun useIngredientStock(
        ingredientId: Long,
        amount: Double,
        unit: String
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!amount.isFinite() || amount <= 0.0) {
            return@withContext Result.failure(
                IllegalArgumentException("Enter an amount greater than 0.")
            )
        }
        val uid = currentUserId().orEmpty()
        if (uid.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("Please sign in before using inventory.")
            )
        }
        val userMasters = masterIngredientDao.getAllForUser(uid)
        val master = userMasters.firstOrNull { it.ingredientId == ingredientId }
            ?: masterIngredientDao.getAll().firstOrNull { it.ingredientId == ingredientId }
            ?: return@withContext Result.failure(
                IllegalStateException("Ingredient information could not be found.")
            )
        val referenceWeight = master.weight
        val referenceUnit = master.unit
        val zone = ZoneId.of("Asia/Kuala_Lumpur")
        val today = LocalDate.now(zone)

        val batches = ingredientUserDao.getAllByUser(uid)
            .filter { batch ->
                batch.ingredientId == ingredientId &&
                        (batch.quantity ?: 0.0) > 0.0 &&
                        isBatchValidAndNotExpired(batch.expiredDate, zone, today)
            }
            .sortedBy { if (it.expiredDate > 0L) it.expiredDate else Long.MAX_VALUE }

        if (batches.isEmpty()) {
            return@withContext Result.failure(
                IllegalStateException("There is no valid stock for this ingredient.")
            )
        }

        var remainingInRequestedUnit = amount
        val plannedUpdates = mutableMapOf<Long, Double>()

        for (batch in batches) {
            if (remainingInRequestedUnit <= 1e-6) break
            val currentQuantity = batch.quantity ?: 0.0
            val batchUnit = batch.quantityUnit.orEmpty()
            val availableInRequestedUnit = UnitConversionHelper.convert(
                amount = currentQuantity,
                fromUnit = batchUnit,
                toUnit = unit,
                unitWeight = referenceWeight,
                unitWeightUnit = referenceUnit
            ) ?: continue
            if (availableInRequestedUnit <= 0.0) continue

            val useInRequestedUnit = minOf(availableInRequestedUnit, remainingInRequestedUnit)
            val useInBatchUnit = UnitConversionHelper.convert(
                amount = useInRequestedUnit,
                fromUnit = unit,
                toUnit = batchUnit,
                unitWeight = referenceWeight,
                unitWeightUnit = referenceUnit
            ) ?: return@withContext Result.failure(
                IllegalArgumentException("Cannot convert $unit to $batchUnit for this ingredient.")
            )

            if (useInBatchUnit > currentQuantity + 1e-6) {
                return@withContext Result.failure(
                    IllegalStateException("The stock quantity changed. Please try again.")
                )
            }
            plannedUpdates[batch.id] = (currentQuantity - useInBatchUnit).coerceAtLeast(0.0)
            remainingInRequestedUnit -= useInRequestedUnit
        }

        if (remainingInRequestedUnit > 1e-6) {
            val available = amount - remainingInRequestedUnit
            return@withContext Result.failure(
                IllegalStateException("Not enough stock. Available: ${"%.2f".format(available)} $unit.")
            )
        }

        val updatedBatches = batches.filter { it.id in plannedUpdates }
            .map { it.copy(quantity = plannedUpdates.getValue(it.id)) }

        try {
            updatedBatches.forEach { updated ->
                val nextSyncState = if (updated.id < 0L) "pending_create" else "pending_update"
                ingredientUserDao.insert(updated.copy(syncState = nextSyncState))

                if (updated.id > 0L && isDeviceOnline()) {
                    try {
                        updateIngredientUser(updated.id, updated.toModel())
                        ingredientUserDao.insert(updated.copy(syncState = "synced"))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.d("RecipeUsage", "Offline stock update queued: ${updated.id}", e)
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("RecipeUsage", "Stock update failed", e)
            return@withContext Result.failure(
                IllegalStateException("Stock was updated locally, but cloud synchronisation failed: ${e.message}")
            )
        }
        Result.success("Used $amount $unit successfully.")
    }

    suspend fun getRecipeDetailIngredients(recipeId: Long): List<RecipeDetailIngredient> =
        withContext(Dispatchers.IO) {
            val uid = currentUserId().orEmpty()
            var recipeItems = ingredientDao.getIngredientsForRecipeOnce(recipeId).map { it.toModel() }
            if (recipeItems.isEmpty() && isDeviceOnline()) {
                try {
                    val remote = getRecipeIngredientsFromRemote(recipeId)
                    if (remote.isNotEmpty()) {
                        ingredientDao.insertAll(remote.map { it.toEntity().copy(syncState = "synced") })
                        recipeItems = ingredientDao.getIngredientsForRecipeOnce(recipeId).map { it.toModel() }
                    }
                } catch (e: Exception) {
                    Log.d("RecipeSync", "Offline: recipe ingredients only from cache", e)
                }
            }
            val userMasters = if (uid.isNotBlank()) {
                masterIngredientDao.getAllForUser(uid)
            } else {
                emptyList()
            }
            val fallbackMasters = if (userMasters.isEmpty()) {
                masterIngredientDao.getAll()
            } else {
                emptyList()
            }
            val masterIngredients = (fallbackMasters + userMasters).associateBy { it.ingredientId }

            val pantryItems = if (uid.isNotBlank()) {
                ingredientUserDao.getAllByUser(uid)
            } else {
                ingredientUserDao.getAll()
            }
            val pantryByIngredient = pantryItems.groupBy { it.ingredientId }
            val zone = ZoneId.of("Asia/Kuala_Lumpur")
            val today = LocalDate.now(zone)

            recipeItems.map { item ->
                val master = masterIngredients[item.ingredientId]
                val stocks = pantryByIngredient[item.ingredientId].orEmpty().filter { batch ->
                    val quantity = batch.quantity ?: 0.0
                    quantity > 0.0 && isBatchValidAndNotExpired(batch.expiredDate, zone, today)
                }
                val convertibleStocks = stocks.mapNotNull { batch ->
                    val converted = UnitConversionHelper.convert(
                        amount = batch.quantity ?: 0.0,
                        fromUnit = batch.quantityUnit.orEmpty(),
                        toUnit = item.unit.orEmpty(),
                        unitWeight = master?.weight,
                        unitWeightUnit = master?.unit
                    )
                    converted?.takeIf { it.isFinite() && it > 0.0 }?.let { batch to it }
                }
                val availableQuantity = convertibleStocks.sumOf { it.second }
                val expiry = convertibleStocks.mapNotNull { (batch, _) ->
                    batch.expiredDate.takeIf { it > 0L }
                }.minOrNull()

                RecipeDetailIngredient(
                    ingredientId = item.ingredientId,
                    ingredientName = master?.ingredientName ?: "Ingredient #${item.ingredientId}",
                    category = master?.category,
                    description = master?.description,
                    image = master?.image,
                    requiredQuantity = item.quantity ?: 1.0,
                    requiredUnit = item.unit.orEmpty(),
                    availableQuantity = availableQuantity,
                    availableUnit = item.unit.orEmpty(),
                    expiryDate = expiry
                )
            }
        }

    suspend fun useWholeRecipe(recipeId: Long): Result<String> = withContext(Dispatchers.IO) {
        val uid = currentUserId().orEmpty()
        if (uid.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Please sign in before using a recipe."))
        }
        var recipeItems = ingredientDao.getIngredientsForRecipeOnce(recipeId).map { it.toModel() }
        if (recipeItems.isEmpty() && recipeId > 0L && isDeviceOnline()) {
            try {
                val remote = getRecipeIngredientsFromRemote(recipeId)
                if (remote.isNotEmpty()) {
                    ingredientDao.insertAll(remote.map { it.toEntity().copy(syncState = "synced") })
                    recipeItems = ingredientDao.getIngredientsForRecipeOnce(recipeId).map { it.toModel() }
                }
            } catch (e: Exception) {
                Log.w("RecipeUsage", "Failed to fetch recipe ingredients before useWholeRecipe", e)
            }
        }
        if (recipeItems.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("This recipe has no ingredients."))
        }
        val userMasters = masterIngredientDao.getAllForUser(uid)
        val masterMap = (masterIngredientDao.getAll() + userMasters).associateBy { it.ingredientId }
        val allBatches = ingredientUserDao.getAllByUser(uid)
        val zone = ZoneId.of("Asia/Kuala_Lumpur")
        val today = LocalDate.now(zone)
        val plannedUpdates = mutableMapOf<Long, Double>()
        val usedRows = mutableListOf<UsedRow>()
        val missingOrUnavailable = mutableListOf<String>()

        for ((ingredientId, rows) in recipeItems.groupBy { it.ingredientId }) {
            val master = masterMap[ingredientId]
            val displayName = master?.ingredientName ?: "Ingredient #$ingredientId"
            val requiredUnit = rows.firstOrNull()?.unit.orEmpty().ifBlank {
                master?.unit.orEmpty().ifBlank { "pcs" }
            }

            var requiredQty = 0.0
            var canConvertRequired = true
            for (row in rows) {
                val rowQty = (row.quantity ?: 1.0).takeIf { it.isFinite() && it > 0.0 } ?: 1.0
                val rowUnit = row.unit.orEmpty().ifBlank { requiredUnit }
                if (rowUnit.equals(requiredUnit, ignoreCase = true)) {
                    requiredQty += rowQty
                } else {
                    val converted = UnitConversionHelper.convert(
                        amount = rowQty,
                        fromUnit = rowUnit,
                        toUnit = requiredUnit,
                        unitWeight = master?.weight,
                        unitWeightUnit = master?.unit
                    )
                    if (converted == null) {
                        canConvertRequired = false
                        break
                    }
                    requiredQty += converted
                }
            }

            if (!canConvertRequired) {
                missingOrUnavailable.add("$displayName (unit conversion unavailable)")
                continue
            }

            val batches = allBatches.filter { batch ->
                batch.ingredientId == ingredientId &&
                        (batch.quantity ?: 0.0) > 0.0 &&
                        isBatchValidAndNotExpired(batch.expiredDate, zone, today)
            }.sortedBy { if (it.expiredDate > 0L) it.expiredDate else Long.MAX_VALUE }

            if (batches.isEmpty()) {
                missingOrUnavailable.add(displayName)
                continue
            }

            var remaining = requiredQty
            val ingredientUpdates = mutableMapOf<Long, Double>()
            val ingredientUsed = mutableListOf<UsedRow>()
            var conversionFailed = false

            for (batch in batches) {
                if (remaining <= 1e-6) break
                val currentQty = batch.quantity ?: 0.0
                val batchUnit = batch.quantityUnit.orEmpty()
                val availableInRequiredUnit = if (batchUnit.equals(requiredUnit, ignoreCase = true)) {
                    currentQty
                } else {
                    UnitConversionHelper.convert(
                        amount = currentQty,
                        fromUnit = batchUnit,
                        toUnit = requiredUnit,
                        unitWeight = master?.weight,
                        unitWeightUnit = master?.unit
                    )
                } ?: continue
                if (availableInRequiredUnit <= 0.0) continue

                val deductInRequiredUnit = minOf(availableInRequiredUnit, remaining)
                val deductInBatchUnit = if (batchUnit.equals(requiredUnit, ignoreCase = true)) {
                    deductInRequiredUnit
                } else {
                    UnitConversionHelper.convert(
                        amount = deductInRequiredUnit,
                        fromUnit = requiredUnit,
                        toUnit = batchUnit,
                        unitWeight = master?.weight,
                        unitWeightUnit = master?.unit
                    )
                }
                if (deductInBatchUnit == null) {
                    conversionFailed = true
                    break
                }
                if (deductInBatchUnit > currentQty + 1e-6) {
                    return@withContext Result.failure(
                        IllegalStateException("The stock quantity changed for $displayName. Please refresh and try again.")
                    )
                }
                ingredientUpdates[batch.id] = (currentQty - deductInBatchUnit).coerceAtLeast(0.0)
                ingredientUsed += UsedRow(
                    name = displayName,
                    category = master?.category ?: "Other",
                    qty = deductInBatchUnit,
                    unit = batchUnit.ifBlank { requiredUnit },
                    batchId = batch.id
                )
                remaining -= deductInRequiredUnit
            }

            if (conversionFailed) {
                missingOrUnavailable.add("$displayName (unit conversion unavailable)")
            } else if (remaining > 1e-6) {
                val available = requiredQty - remaining
                missingOrUnavailable.add(
                    "$displayName (need ${"%.2f".format(requiredQty)} $requiredUnit, have ${"%.2f".format(available)} $requiredUnit)"
                )
            } else {
                plannedUpdates.putAll(ingredientUpdates)
                usedRows.addAll(ingredientUsed)
            }
        }

        if (missingOrUnavailable.isNotEmpty()) {
            return@withContext Result.failure(
                IllegalStateException("Missing or unavailable ingredients: ${missingOrUnavailable.joinToString(", ")}")
            )
        }

        val batchesToUpdate = allBatches.filter { it.id in plannedUpdates }
            .map { it.copy(quantity = plannedUpdates.getValue(it.id)) }

        try {
            batchesToUpdate.forEach { updated ->
                val nextSyncState = if (updated.id < 0L) "pending_create" else "pending_update"
                ingredientUserDao.insert(updated.copy(syncState = nextSyncState))

                if (updated.id > 0L && isDeviceOnline()) {
                    try {
                        updateIngredientUser(updated.id, updated.toModel())
                        ingredientUserDao.insert(updated.copy(syncState = "synced"))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.d("RecipeUsage", "Offline whole-recipe stock update queued: ${updated.id}", e)
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("RecipeUsage", "Whole recipe stock update failed", e)
            return@withContext Result.failure(
                IllegalStateException("Stock was updated locally, but cloud synchronisation failed: ${e.message}")
            )
        }

        if (isDeviceOnline()) {
            usedRows.forEach { u ->
                try {
                    supabase.postgrest.rpc("log_consumption", buildJsonObject {
                        put("p_name", u.name)
                        put("p_category", u.category)
                        put("p_qty", u.qty)
                        put("p_unit", u.unit)
                        put("p_batch", u.batchId)
                    })
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("FoodLog", "log_consumption failed for ${u.name}", e)
                }
            }
        }

        Result.success("Recipe ingredients deducted from your pantry.")
    }

    suspend fun publishPersonalRecipe(recipeId: Long): Result<String> = withContext(Dispatchers.IO) {
        try {
            currentUserId()
                ?: return@withContext Result.failure(IllegalStateException("Please sign in again."))
            if (!isDeviceOnline()) {
                return@withContext Result.failure(IllegalStateException("You need to be online to publish to Community."))
            }
            val entity = dao.getById(recipeId)
                ?: return@withContext Result.failure(IllegalStateException("Recipe not found."))
            val recipe = entity.toModel()
            val stepsToPublish = recipe.cookingSteps.ifEmpty {
                listOfNotNull(recipe.description?.takeIf { it.isNotBlank() })
            }
            if (stepsToPublish.isEmpty()) {
                return@withContext Result.failure(
                    IllegalStateException("Add at least one cooking step or description before publishing to Community.")
                )
            }
            var ings = ingredientDao.getIngredientsForRecipeOnce(recipeId)
            if (ings.isEmpty()) {
                val remote = getRecipeIngredientsFromRemote(recipeId)
                if (remote.isNotEmpty()) {
                    ingredientDao.insertAll(remote.map { it.toEntity().copy(syncState = "synced") })
                    ings = ingredientDao.getIngredientsForRecipeOnce(recipeId)
                }
            }
            if (ings.isEmpty()) {
                return@withContext Result.failure(
                    IllegalStateException("Add at least one ingredient before publishing to Community.")
                )
            }

            val repo = CommunityRepository()
            val uploadedUrl = when {
                !recipe.recipeImage.isNullOrBlank() && recipe.recipeImage.startsWith("https://") -> recipe.recipeImage
                !recipe.localRecipeImage.isNullOrBlank() -> repo.uploadImage(recipe.localRecipeImage)
                else -> ""
            }
            val requestId = if (activePublishRecipeId == recipeId && !activePublishRequestId.isNullOrBlank()) {
                activePublishRequestId!!
            } else {
                UUID.randomUUID().toString().also {
                    activePublishRecipeId = recipeId
                    activePublishRequestId = it
                }
            }
            val payload = buildJsonObject {
                put("recipe_id", recipeId)
                put("title", recipe.recipeName)
                put("category", recipe.recipeCategory ?: "Malaysian")
                put("description", recipe.description.orEmpty())
                put("image", uploadedUrl)
                put("vegan", recipe.isVegan)
                put("request_id", requestId)
                put("ingredients", buildJsonArray {
                    ings.forEach { row ->
                        add(buildJsonObject {
                            put("ingredient_id", row.ingredientId)
                            put("quantity", row.quantity ?: 1.0)
                            put("unit", row.unit ?: "pcs")
                        })
                    }
                })
                put("steps", buildJsonArray {
                    stepsToPublish.forEach { step -> add(JsonPrimitive(step)) }
                })
            }
            val response = repo.call("publish", payload)
            val ok = (response["ok"] as? JsonPrimitive)?.booleanOrNull ?: true
            if (!ok) {
                val msg = (response["message"] as? JsonPrimitive)?.contentOrNull ?: "Unable to publish recipe."
                return@withContext Result.failure(IllegalStateException(msg))
            }
            if (activePublishRecipeId == recipeId) {
                activePublishRecipeId = null
                activePublishRequestId = null
            }
            Result.success("Published \"${recipe.recipeName}\" to Community!")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun createFullRecipe(ingredients: List<RecipeIngredient> = emptyList()) {
        val s = _uiState.value
        if (s.isSaving) return
        val cleanName = s.recipeName.trim()
        if (cleanName.isBlank()) {
            _uiState.update { it.copy(error = "Recipe name is required.") }
            return
        }
        val isDuplicate = _recipes.value.any { it.recipeName.trim().equals(cleanName, ignoreCase = true) }
        if (isDuplicate) {
            _uiState.update { it.copy(error = "A recipe named \"$cleanName\" already exists.") }
            return
        }

        _uiState.update { it.copy(isSaving = true, error = null) }
        viewModelScope.launch {
            try {
                val currentUserId = currentUserId()
                if (currentUserId.isNullOrBlank()) {
                    _uiState.update { it.copy(isSaving = false, error = "Please sign in first.") }
                    return@launch
                }
                val localPath = s.imagePath?.let { path ->
                    withContext(Dispatchers.IO) {
                        try {
                            if (path.startsWith("/data")) path
                            else saveImageToInternalStorage(getApplication(), Uri.parse(path))
                        } catch (_: Exception) {
                            null
                        }
                    }
                }
                val cleanSteps = s.cookingSteps.map { it.trim() }.filter { it.isNotEmpty() }

                val localRecipeId = withContext(Dispatchers.IO) {
                    val tempId = dao.getMinLocalId()?.let { if (it >= 0L) -1L else it - 1L } ?: -1L
                    val newRecipe = Recipe(
                        recipeId = tempId,
                        recipeName = cleanName,
                        recipeCategory = s.category.takeIf { it.isNotEmpty() },
                        isVegan = s.isVegan,
                        description = s.description.takeIf { it.isNotEmpty() },
                        cookingSteps = cleanSteps,
                        createAt = System.currentTimeMillis(),
                        localRecipeImage = localPath,
                        recipeImage = null,
                        userId = currentUserId
                    )
                    dao.insert(
                        newRecipe.toEntity().copy(
                            syncState = "pending_create",
                            pendingImagePath = localPath
                        )
                    )

                    if (ingredients.isNotEmpty()) {
                        val withFk = ingredients.map { it.copy(id = null, recipeId = tempId) }
                        ingredientDao.insertAll(withFk.map {
                            it.toEntity().copy(syncState = "pending_create")
                        })
                    }
                    tempId
                }

                _uiState.update { it.copy(isSaving = false, saved = true) }
                yield()
                _uiState.update {
                    it.copy(
                        recipeName = "",
                        category = "",
                        description = "",
                        cookingSteps = listOf(""),
                        isVegan = false,
                        imagePath = null
                    )
                }

                if (isDeviceOnline()) {
                    pushRecipeToSupabase(localRecipeId)
                }
            } catch (e: Exception) {
                Log.e("RecipeSync", "Create failed", e)
                _uiState.update { it.copy(isSaving = false, error = com.example.smartpantry.core.userMessage(e)) }
            }
        }
    }

    private suspend fun pushRecipeToSupabase(localRecipeId: Long) = withContext(Dispatchers.IO) {
        val uid = currentUserId() ?: throw IllegalStateException("Please sign in first.")
        val entity = dao.getById(localRecipeId) ?: return@withContext

        var remoteUrl = entity.recipeImage
        val localPath = entity.pendingImagePath ?: entity.localRecipeImage
        if (remoteUrl == null && localPath != null) {
            val file = File(localPath)
            if (file.exists()) {
                remoteUrl = uploadRecipeImage(Uri.fromFile(file), getApplication())
            }
        }

        val recipeWithUser = entity.toModel().copy(
            recipeId = null,
            userId = entity.userId?.trim()?.takeIf { it.isNotBlank() } ?: uid,
            recipeImage = remoteUrl
        )

        val savedRemote = try {
            createRecipe(recipeWithUser)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("RecipeSync", "createRecipe failed", e)
            throw e
        }

        val serverRecipeId = savedRemote.recipeId
            ?: throw IllegalStateException("Recipe was created without a server ID.")

        val localIngredients = ingredientDao.getIngredientsForRecipeOnce(localRecipeId)
        localIngredients.forEach { local ->
            val created = createRecipeIngredient(local.toModel().copy(id = null, recipeId = serverRecipeId))
            val serverIngredientId = created?.id
            if (serverIngredientId != null) {
                ingredientDao.replaceId(local.id, local.copy(id = serverIngredientId, syncState = "synced"))
            }
        }

        dao.replaceLocalWithRemote(
            localRecipeId,
            savedRemote.toEntity().copy(syncState = "synced", pendingImagePath = null)
        )
    }

    fun updateRecipe(recipeId: Long, updated: Recipe) {
        val cleanName = updated.recipeName.trim()
        if (cleanName.isBlank()) {
            _uiState.update { it.copy(error = "Recipe name is required.") }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val uid = currentUserId() ?: return@launch
                val existing = dao.getById(recipeId) ?: return@launch
                if (!existing.userId.isNullOrBlank() && !isSameUser(existing.userId, uid)) return@launch

                val finalLocalPath = when {
                    updated.localRecipeImage == null -> existing.localRecipeImage
                    updated.localRecipeImage.startsWith("/data") -> updated.localRecipeImage
                    else -> try {
                        saveImageToInternalStorage(getApplication(), Uri.parse(updated.localRecipeImage))
                    } catch (_: Exception) {
                        existing.localRecipeImage
                    }
                }
                val imageChanged = finalLocalPath != existing.localRecipeImage
                if (imageChanged) existing.localRecipeImage?.let { deleteLocalImage(it) }

                val merged = updated.copy(
                    recipeId = existing.id,
                    recipeName = cleanName,
                    userId = uid,
                    createAt = existing.createAt,
                    localRecipeImage = finalLocalPath,
                    recipeImage = if (imageChanged) null else existing.recipeImage
                )

                if (recipeId < 0L) {
                    dao.insert(
                        merged.toEntity().copy(
                            syncState = "pending_create",
                            pendingImagePath = finalLocalPath
                        )
                    )
                } else {
                    dao.insert(
                        merged.toEntity().copy(
                            syncState = "pending_update",
                            pendingImagePath = if (imageChanged) finalLocalPath else existing.pendingImagePath
                        )
                    )
                }

                if (isDeviceOnline()) {
                    refreshRecipes(force = true)
                }
            } catch (e: Exception) {
                Log.e("RecipeSync", "Update failed", e)
            }
        }
    }

    fun deleteRecipeById(recipeId: Long) = deleteRecipe(recipeId)

    fun deleteRecipe(recipeId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val uid = currentUserId()
                val existing = dao.getById(recipeId)
                if (existing == null) {
                    Log.w("RecipeSync", "deleteRecipe($recipeId): recipe not found in Room")
                    return@launch
                }
                if (uid != null && !existing.userId.isNullOrBlank() && !isSameUser(existing.userId, uid)) {
                    Log.w("RecipeSync", "deleteRecipe($recipeId): owner mismatch")
                    return@launch
                }

                if (recipeId < 0L) {
                    existing.localRecipeImage?.let { deleteLocalImage(it) }
                    ingredientDao.deleteByRecipe(recipeId)
                    dao.deleteById(recipeId)
                    return@launch
                }

                dao.updateSyncState(recipeId, "pending_delete")
                if (isDeviceOnline()) {
                    try {
                        deleteRecipeRemote(existing.id, uid ?: existing.userId)
                        deleteIngredientsRemote(existing.id)
                        existing.localRecipeImage?.let { deleteLocalImage(it) }
                        ingredientDao.deleteByRecipe(recipeId)
                        dao.deleteById(recipeId)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.d("RecipeSync", "Offline delete queued: $recipeId", e)
                    }
                } else {
                    Log.d("RecipeSync", "Offline delete queued immediately: $recipeId")
                }
            } catch (e: Exception) {
                Log.e("RecipeSync", "Delete failed for $recipeId", e)
            }
        }
    }

    fun addIngredientToRecipe(recipeId: Long, ingredientId: Long, quantity: Double?, unit: String?) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                dao.getById(recipeId) ?: return@launch
                val tempId = ingredientDao.getMinLocalId()?.let { if (it >= 0L) -1L else it - 1L } ?: -1L
                val newItem = RecipeIngredient(
                    id = tempId,
                    recipeId = recipeId,
                    ingredientId = ingredientId,
                    quantity = quantity,
                    unit = unit
                )
                ingredientDao.insert(newItem.toEntity().copy(syncState = "pending_create"))

                if (recipeId > 0L && isDeviceOnline()) {
                    try {
                        val created = createRecipeIngredient(newItem.copy(id = null, recipeId = recipeId))
                        val serverIngredientId = created?.id
                        if (serverIngredientId != null) {
                            ingredientDao.replaceId(
                                tempId,
                                newItem.copy(id = serverIngredientId).toEntity().copy(syncState = "synced")
                            )
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.d("RecipeSync", "Offline ingredient-add queued", e)
                    }
                }
            } catch (e: Exception) {
                Log.e("RecipeSync", "addIngredient failed", e)
            }
        }
    }

    fun updateRecipeIngredient(recipeIngredientId: Long, quantity: Double?, unit: String?) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val existing = ingredientDao.getById(recipeIngredientId) ?: return@launch
                val merged = existing.toModel().copy(quantity = quantity, unit = unit)

                if (recipeIngredientId < 0L) {
                    ingredientDao.insert(merged.toEntity().copy(syncState = "pending_create"))
                    return@launch
                }

                ingredientDao.insert(merged.toEntity().copy(syncState = "pending_update"))
                if (isDeviceOnline()) {
                    try {
                        updateRecipeIngredientRemote(recipeIngredientId, merged)
                        ingredientDao.insert(merged.toEntity().copy(syncState = "synced"))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.d("RecipeSync", "Offline ingredient-update queued", e)
                    }
                }
            } catch (e: Exception) {
                Log.e("RecipeSync", "Update ingredient failed", e)
            }
        }
    }

    fun deleteRecipeIngredient(recipeIngredientId: Long) {
        if (recipeIngredientId == 0L) {
            Log.w("RecipeSync", "deleteRecipeIngredient skipped: id is 0")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (recipeIngredientId < 0L) {
                    ingredientDao.deleteById(recipeIngredientId)
                    return@launch
                }
                if (isDeviceOnline()) {
                    try {
                        deleteIngredientRemote(recipeIngredientId)
                        ingredientDao.deleteById(recipeIngredientId)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w("RecipeSync", "Remote ingredient-delete failed, queuing pending_delete: $recipeIngredientId", e)
                        ingredientDao.updateSyncState(recipeIngredientId, "pending_delete")
                        _uiState.update {
                            it.copy(error = "Could not delete ingredient online; queued for retry.")
                        }
                    }
                } else {
                    // Keep the record in Room so refreshRecipes() can delete it on Supabase once online
                    ingredientDao.updateSyncState(recipeIngredientId, "pending_delete")
                    Log.d("RecipeSync", "Offline ingredient-delete queued: $recipeIngredientId")
                }
            } catch (e: Exception) {
                Log.e("RecipeSync", "Delete ingredient failed for $recipeIngredientId", e)
                _uiState.update {
                    it.copy(error = com.example.smartpantry.core.userMessage(e))
                }
            }
        }
    }

    fun syncPendingItems() {
        if (!isDeviceOnline()) return
        refreshRecipes(force = true)
    }

    fun refreshRecipes(@Suppress("UNUSED_PARAMETER") force: Boolean = false) {
        if (!isDeviceOnline()) {
            Log.d("RecipeSync", "Offline, skipping refreshRecipes.")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val uid = currentUserId() ?: return@launch
            beginLoading()
            try {
                dao.deleteOtherUsers(uid)
                masterIngredientDao.deleteOtherUsersPrivate(uid)

                for (row in dao.getPendingCreates(uid)) {
                    try {
                        pushRecipeToSupabase(row.id)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w("RecipeSync", "Pending create failed for ${row.id}", e)
                    }
                }

                val failedUpdateIds = mutableSetOf<Long>()
                for (row in dao.getPendingUpdates(uid)) {
                    try {
                        var remoteUrl = row.recipeImage
                        val localPath = row.pendingImagePath ?: row.localRecipeImage
                        if (remoteUrl.isNullOrBlank() && !localPath.isNullOrBlank()) {
                            val file = File(localPath)
                            if (file.exists()) {
                                remoteUrl = uploadRecipeImage(Uri.fromFile(file), getApplication())
                            }
                        }
                        updateRecipeRemote(row.id, row.toModel().copy(recipeImage = remoteUrl))
                        deleteIngredientsRemote(row.id)

                        var allIngredientsSynced = true
                        for (local in ingredientDao.getIngredientsForRecipeOnce(row.id)) {
                            try {
                                val createdIng = createRecipeIngredient(
                                    local.toModel().copy(id = null, recipeId = row.id)
                                )
                                val serverIngId = createdIng?.id
                                if (serverIngId != null) {
                                    ingredientDao.replaceId(
                                        local.id,
                                        local.copy(id = serverIngId, syncState = "synced")
                                    )
                                } else {
                                    ingredientDao.updateSyncState(local.id, "synced")
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                allIngredientsSynced = false
                                Log.w("RecipeSync", "Ingredient update failed for ${local.id}", e)
                            }
                        }
                        if (allIngredientsSynced) {
                            dao.replaceId(
                                row.id,
                                row.copy(syncState = "synced", recipeImage = remoteUrl, pendingImagePath = null)
                            )
                        } else {
                            failedUpdateIds.add(row.id)
                            dao.insert(
                                row.copy(syncState = "pending_update", recipeImage = remoteUrl)
                            )
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failedUpdateIds.add(row.id)
                        Log.w("RecipeSync", "Pending update failed for ${row.id}", e)
                    }
                }

                val pendingDeletes = dao.getPendingDeletes(uid)
                val failedDeleteIds = mutableSetOf<Long>()
                for (row in pendingDeletes) {
                    try {
                        deleteRecipeRemote(row.id, uid)
                        deleteIngredientsRemote(row.id)
                        ingredientDao.deleteByRecipe(row.id)
                        dao.deleteById(row.id)
                        row.localRecipeImage?.let { deleteLocalImage(it) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failedDeleteIds.add(row.id)
                        Log.w("RecipeSync", "Pending delete failed for ${row.id}", e)
                    }
                }

                val pendingDeletedIngredients = runCatching {
                    ingredientDao.getAll().filter { it.syncState == "pending_delete" }
                }.getOrDefault(emptyList())
                for (ingRow in pendingDeletedIngredients) {
                    try {
                        if (ingRow.id > 0L) {
                            deleteIngredientRemote(ingRow.id)
                        }
                        ingredientDao.deleteById(ingRow.id)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w("RecipeSync", "Pending ingredient delete failed for ${ingRow.id}", e)
                    }
                }

                val remainingPendingCreateIds = dao.getPendingCreates(uid).map { it.id }.toSet()
                val remainingPendingUpdateIds = dao.getPendingUpdates(uid).map { it.id }.toSet()
                val remainingPendingDeleteIds = dao.getPendingDeletes(uid).map { it.id }.toSet()
                val dirtyRecipeIds = remainingPendingCreateIds +
                        remainingPendingUpdateIds +
                        remainingPendingDeleteIds +
                        failedUpdateIds +
                        failedDeleteIds

                val remote = getRecipes()
                    .filter { isSameUser(it.userId, uid) }
                    .filterNot { (it.recipeId ?: 0L) in dirtyRecipeIds }

                if (remote.isNotEmpty()) {
                    dao.insertAll(remote.map { it.toEntity().copy(syncState = "synced") })
                    remote.forEach { r ->
                        val rId = r.recipeId ?: return@forEach
                        if (rId in dirtyRecipeIds) return@forEach
                        try {
                            val remoteIngs = getRecipeIngredientsFromRemote(rId)
                            val pendingLocalIngIds = ingredientDao.getIngredientsForRecipeOnce(rId)
                                .filter { it.syncState == "pending_create" || it.syncState == "pending_delete" }
                                .map { it.id }
                                .toSet()
                            if (remoteIngs.isNotEmpty()) {
                                ingredientDao.insertAll(
                                    remoteIngs
                                        .filterNot { (it.id ?: 0L) in pendingLocalIngIds }
                                        .map { it.toEntity().copy(syncState = "synced") }
                                )
                            }
                            val keepIngIds = remoteIngs.mapNotNull { it.id } + pendingLocalIngIds
                            if (keepIngIds.isEmpty()) {
                                ingredientDao.deleteAllSyncedForRecipe(rId)
                            } else {
                                ingredientDao.deleteSyncedNotIn(rId, keepIngIds)
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w("RecipeSync", "Ingredient sync/prune failed for $rId", e)
                        }
                    }
                }

                val keepIds = (remote.mapNotNull { it.recipeId } + dirtyRecipeIds).distinct()
                if (keepIds.isEmpty()) {
                    dao.deleteAllSyncedForUser(uid)
                } else {
                    dao.deleteSyncedNotIn(uid, keepIds)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("RecipeSync", "Refresh failed", e)
            } finally {
                endLoading()
            }
        }
    }

    fun loadRecommendedRecipes() {
        viewModelScope.launch(Dispatchers.IO) {
            beginLoading()
            try {
                val uid = currentUserId().orEmpty()
                val userPantry = if (uid.isNotBlank()) ingredientUserDao.getAllByUser(uid) else ingredientUserDao.getAll()
                val pantryGrouped = userPantry.groupBy { it.ingredientId }
                val userMasters = if (uid.isNotBlank()) {
                    masterIngredientDao.getAllForUser(uid)
                } else {
                    emptyList()
                }
                val fallbackMasters = if (userMasters.isEmpty()) {
                    masterIngredientDao.getAll()
                } else {
                    emptyList()
                }
                val masterIngredients = (fallbackMasters + userMasters).associateBy { it.ingredientId }
                val zone = ZoneId.of("Asia/Kuala_Lumpur")
                val startOfTodayMs = LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()
                val oneDayMs = 24 * 60 * 60 * 1000L
                val allRecipes = _recipes.value
                val ingredientsByRecipe = ingredientDao.getAll().map { it.toModel() }.groupBy { it.recipeId }
                val results = mutableListOf<RecommendedRecipeResult>()

                for (recipe in allRecipes) {
                    val recipeId = recipe.recipeId ?: continue
                    val ingredients = ingredientsByRecipe[recipeId] ?: emptyList()
                    if (ingredients.isEmpty()) continue

                    var totalScore = 0.0
                    var totalQuantityIngredients = 0.0
                    var matchingCount = 0
                    val missingList = mutableListOf<String>()

                    for (item in ingredients) {
                        val requiredQty = item.quantity ?: 1.0
                        val requiredUnit = item.unit.orEmpty()
                        totalQuantityIngredients += requiredQty
                        val master = masterIngredients[item.ingredientId]
                        val ingredientName = master?.ingredientName ?: "Ingredient #${item.ingredientId}"

                        val validBatches = pantryGrouped[item.ingredientId].orEmpty().filter { batch ->
                            (batch.quantity ?: 0.0) > 0.0 &&
                                    (batch.expiredDate <= 0L || batch.expiredDate >= startOfTodayMs)
                        }
                        val convertedBatches = validBatches.mapNotNull { batch ->
                            val convertedQty = UnitConversionHelper.convert(
                                amount = batch.quantity ?: 0.0,
                                fromUnit = batch.quantityUnit.orEmpty(),
                                toUnit = requiredUnit,
                                unitWeight = master?.weight,
                                unitWeightUnit = master?.unit
                            )
                            convertedQty?.takeIf { it.isFinite() && it > 0.0 }?.let { batch to it }
                        }
                        if (convertedBatches.isEmpty()) {
                            missingList.add(ingredientName)
                            continue
                        }
                        val availableQty = convertedBatches.sumOf { it.second }
                        val earliestExpiry = convertedBatches.mapNotNull { (batch, _) ->
                            batch.expiredDate.takeIf { it > 0L }
                        }.minOrNull() ?: Long.MAX_VALUE

                        val quantityRatio = if (requiredQty > 0.0) (availableQty / requiredQty).coerceIn(0.0, 1.0) else 1.0
                        if (availableQty + 1e-6 >= requiredQty) matchingCount++ else missingList.add(ingredientName)

                        val leftDay = if (earliestExpiry == Long.MAX_VALUE) 7L
                        else ((earliestExpiry - startOfTodayMs) / oneDayMs).coerceAtLeast(0L)
                        val baseScore = when {
                            leftDay == 0L -> 5
                            leftDay < 4 -> 4
                            leftDay < 7 -> 2
                            else -> 1
                        }
                        totalScore += requiredQty * (baseScore * quantityRatio)
                    }

                    val maxScore = totalQuantityIngredients * 5.0
                    val expiredRate = if (maxScore > 0.0) totalScore / maxScore else 0.0
                    results.add(
                        RecommendedRecipeResult(
                            recipe = recipe,
                            expiredRate = expiredRate,
                            totalScore = totalScore,
                            totalQuantity = totalQuantityIngredients,
                            matchingCount = matchingCount,
                            totalIngredients = ingredients.size,
                            missingIngredients = missingList.distinct()
                        )
                    )
                }
                _recommendedRecipes.value = results.sortedByDescending { it.expiredRate }
            } catch (e: Exception) {
                Log.e("RecipeSync", "Failed to calculate recommended recipes", e)
            } finally {
                endLoading()
            }
        }
    }
}