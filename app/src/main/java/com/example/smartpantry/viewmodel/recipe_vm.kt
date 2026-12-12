package com.example.smartpantry.viewmodel

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.smartpantry.core.UnitConversionHelper
import com.example.smartpantry.Screen.CommunityScreen.ingredientProblem
import com.example.smartpantry.Screen.CommunityScreen.stepProblem
import com.example.smartpantry.model.DraftIngredient
import com.example.smartpantry.model.Ingredient
import com.example.smartpantry.model.Recipe
import com.example.smartpantry.model.RecipeDraft
import com.example.smartpantry.model.RecipeIngredient
import com.example.smartpantry.storage.local.AppDatabase
import com.example.smartpantry.storage.local.deleteLocalImage
import com.example.smartpantry.storage.local.isPendingShoppingTransfer
import com.example.smartpantry.storage.local.saveImageToInternalStorage
import com.example.smartpantry.storage.local.toEntity
import com.example.smartpantry.storage.local.toModel
import com.example.smartpantry.storage.remote.CommunityRepository
import com.example.smartpantry.storage.remote.createRecipe
import com.example.smartpantry.storage.remote.createRecipeIngredient
import com.example.smartpantry.storage.remote.deleteRecipe as deleteRecipeRemote
import com.example.smartpantry.storage.remote.deleteRecipeIngredient as deleteIngredientRemote
import com.example.smartpantry.storage.remote.deleteRecipeIngredients as deleteIngredientsRemote
import com.example.smartpantry.storage.remote.getRecipeById
import com.example.smartpantry.storage.remote.getRecipeIngredientsFromRemote
import com.example.smartpantry.storage.remote.getRecipes
import com.example.smartpantry.storage.remote.supabase
import com.example.smartpantry.storage.remote.updateIngredientUser
import com.example.smartpantry.storage.remote.updateRecipe as updateRecipeRemote
import com.example.smartpantry.storage.remote.updateRecipeIngredient as updateRecipeIngredientRemote
import com.example.smartpantry.storage.remote.uploadRecipeImage
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.postgrest.from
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
import java.util.UUID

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
                is SessionStatus.Authenticated -> status.session.user?.id?.trim()
                    ?.takeIf { it.isNotBlank() }

                else -> supabase.auth.currentUserOrNull()?.id?.trim()?.takeIf { it.isNotBlank() }
            }
        }
        .distinctUntilChanged()

    private val _recipes = MutableStateFlow<List<Recipe>>(emptyList())
    val recipes: StateFlow<List<Recipe>> = _recipes.asStateFlow()

    private val _recommendedRecipes = MutableStateFlow<List<RecommendedRecipeResult>>(emptyList())
    val recommendedRecipes: StateFlow<List<RecommendedRecipeResult>> =
        _recommendedRecipes.asStateFlow()

    private val _uiState = MutableStateFlow(CreateRecipeUiState())
    val uiState: StateFlow<CreateRecipeUiState> = _uiState.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()
    val isSyncing: StateFlow<Boolean> = _isLoading.asStateFlow()

    private var activePublishRecipeId: Long? = null
    private var activePublishRequestId: String? = null

    private fun currentUserId(): String? =
        supabase.auth.currentUserOrNull()?.id?.trim()?.takeIf { it.isNotBlank() }

    private fun isSameUser(left: String?, right: String?): Boolean {
        val a = left?.trim().orEmpty()
        val b = right?.trim().orEmpty()
        return a.isNotEmpty() && b.isNotEmpty() && a.equals(b, ignoreCase = true)
    }

    private fun isDeviceOnline(): Boolean {
        val ctx = getApplication<Application>()
        val cm = ctx.getSystemService(android.content.Context.CONNECTIVITY_SERVICE)
                as? android.net.ConnectivityManager ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun isBatchValidAndNotExpired(
        expiredDate: Long,
        zone: java.time.ZoneId,
        today: java.time.LocalDate
    ): Boolean {
        if (expiredDate <= 0L) return true
        return java.time.Instant.ofEpochMilli(expiredDate).atZone(zone).toLocalDate() >= today
    }

    init {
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
        it.copy(
            recipeName = com.example.smartpantry.Screen.CommunityScreen.cleanInput(v, 150, 0),
            error = null
        )
    }

    fun onCategoryChange(v: String) = _uiState.update { it.copy(category = v, error = null) }

    fun onDescriptionChange(v: String) = _uiState.update {
        it.copy(
            description = com.example.smartpantry.Screen.CommunityScreen.cleanInput(v, 5000, 8),
            error = null
        )
    }

    fun onStepsChange(steps: List<String>) = _uiState.update {
        it.copy(
            cookingSteps = steps.take(30).map { s ->
                com.example.smartpantry.Screen.CommunityScreen.cleanInput(s, 500, 2)
            },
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

    suspend fun resolveIngredientNameById(
        ingredientId: Long,
        catalogFallbackName: String? = null
    ): String = withContext(Dispatchers.IO) {
        if (ingredientId > 0L && isDeviceOnline()) {
            try {
                val remoteRow = supabase.from("Ingredient")
                    .select { filter { eq("ingredientId", ingredientId) } }
                    .decodeSingleOrNull<Ingredient>()
                val remoteName = remoteRow?.ingredientName?.trim()
                if (!remoteName.isNullOrBlank()) return@withContext remoteName
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }

        val uid = currentUserId().orEmpty()
        val allMasters = runCatching { masterIngredientDao.getAll() }.getOrElse { emptyList() }
        val userMasters = if (uid.isNotBlank()) {
            runCatching { masterIngredientDao.getAllForUser(uid) }.getOrElse { emptyList() }
        } else {
            emptyList()
        }

        (userMasters + allMasters)
            .firstOrNull { it.ingredientId == ingredientId }
            ?.ingredientName
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: catalogFallbackName?.trim()?.takeIf { it.isNotBlank() }
            ?: "Ingredient #$ingredientId"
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
            _isLoading.value = true
            try {
                val result = withContext(Dispatchers.IO) {
                    if (isEditingExisting && draft.recipeId != 0L) {
                        val uid = currentUserId() ?: error("Please sign in again.")
                        if (dao.getById(draft.recipeId) == null && draft.recipeId > 0 && isDeviceOnline()) {
                            val remote = getRecipeById(draft.recipeId)
                            check(remote != null && isSameUser(remote.userId, uid)) {
                                "This recipe is unavailable or does not belong to your account."
                            }
                            dao.insert(remote.toEntity())
                        }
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
                        if (draft.publish != draft.wasPublished) throw e
                        Log.w("RecipeSync", "Community sync deferred: ${e.message}")
                    }
                } else {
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
                _isLoading.value = false
            }
        }
    }

    fun deleteRecipeEverywhere(
        recipeId: Long,
        onComplete: () -> Unit = {},
        onFailure: ((String) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val previousLoading = _isLoading.value
            _isLoading.value = true
            try {
                withContext(Dispatchers.IO) {
                    require(recipeId != 0L) { "This recipe is unavailable." }
                    val uid = currentUserId() ?: error("Please sign in again.")
                    val existing = dao.getById(recipeId)
                    check(existing == null || isSameUser(existing.userId, uid)) {
                        "This recipe does not belong to your account."
                    }

                    check(isDeviceOnline()) { "Go online to delete this recipe." }
                    if (recipeId > 0L) deleteRecipeRemote(recipeId, uid)
                    ingredientDao.deleteByRecipe(recipeId)
                    dao.deleteById(recipeId)
                    existing?.localRecipeImage?.let { deleteLocalImage(it) }
                }
                onComplete()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("RecipeSync", "Recipe deletion failed for $recipeId", e)
                val message = when {
                    !isDeviceOnline() -> "Go online to delete this recipe."
                    else -> "Couldn’t delete this recipe. Try again."
                }
                if (onFailure != null) onFailure(message)
                else _uiState.update { it.copy(error = message) }
            } finally {
                _isLoading.value = previousLoading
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
                cookingVideoUrl = draft.videoUrl.trim().ifBlank { null },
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
                    var remoteUrl: String? = null
                    if (!localPath.isNullOrBlank()) {
                        val file = File(localPath)
                        if (file.exists()) {
                            remoteUrl = uploadRecipeImage(Uri.fromFile(file), getApplication())
                        }
                    }
                    val created = createRecipe(
                        localRecipe.copy(recipeId = null, recipeImage = remoteUrl)
                    )
                    val remoteId = created.recipeId
                    if (remoteId != null) {
                        val localIngRows = ingredientDao.getIngredientsForRecipeOnce(tempId)
                        localIngRows.forEach { local ->
                            try {
                                val createdIng = createRecipeIngredient(
                                    local.toModel().copy(id = null, recipeId = remoteId)
                                )
                                val serverIngId = createdIng?.id
                                if (serverIngId != null) {
                                    ingredientDao.replaceId(
                                        local.id,
                                        local.copy(
                                            id = serverIngId,
                                            recipeId = remoteId,
                                            syncState = "synced"
                                        )
                                    )
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Log.w("RecipeSync", "Ingredient create failed for ${local.id}", e)
                            }
                        }
                        dao.replaceLocalWithRemote(
                            tempId,
                            created.toEntity().copy(syncState = "synced", pendingImagePath = null)
                        )
                    }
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
                cookingVideoUrl = draft.videoUrl.trim().ifBlank { null },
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

                        val localIngRows = ingredientDao.getIngredientsForRecipeOnce(existing.id)
                        val createdServerRowIds = mutableListOf<Long>()
                        var allCreated = true
                        localIngRows.forEach { local ->
                            try {
                                val createdIng = createRecipeIngredient(
                                    local.toModel().copy(id = null, recipeId = existing.id)
                                )
                                val serverIngId = createdIng?.id
                                if (serverIngId != null) {
                                    createdServerRowIds += serverIngId
                                    ingredientDao.replaceId(
                                        local.id,
                                        local.copy(id = serverIngId, syncState = "synced")
                                    )
                                } else {
                                    allCreated = false
                                    ingredientDao.updateSyncState(local.id, "pending_create")
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                allCreated = false
                                Log.w("RecipeSync", "Ingredient sync failed for ${local.id}", e)
                            }
                        }
                        if (allCreated) {
                            val remoteRows = getRecipeIngredientsFromRemote(existing.id)
                            remoteRows.mapNotNull { it.id }
                                .filter { it !in createdServerRowIds }
                                .forEach { staleId -> deleteIngredientRemote(staleId) }
                        }
                        dao.replaceId(
                            existing.id,
                            merged.toEntity().copy(
                                syncState = "synced",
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
        val zone = java.time.ZoneId.of("Asia/Kuala_Lumpur")
        val today = java.time.LocalDate.now(zone)

        val batches = ingredientUserDao.getAllByUser(uid)
            .filter { batch ->
                !batch.isPendingShoppingTransfer && batch.ingredientId == ingredientId &&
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

            val localItems = try {
                ingredientDao.getIngredientsForRecipeOnce(recipeId).map { it.toModel() }
            } catch (_: Exception) {
                emptyList()
            }

            var recipeItems = localItems
            if (recipeId > 0L && isDeviceOnline()) {
                try {
                    val remote = getRecipeIngredientsFromRemote(recipeId)
                    if (remote.isNotEmpty()) {
                        ingredientDao.deleteByRecipe(recipeId)
                        ingredientDao.insertAll(remote.map {
                            it.toEntity().copy(syncState = "synced")
                        })
                        recipeItems =
                            ingredientDao.getIngredientsForRecipeOnce(recipeId).map { it.toModel() }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    recipeItems = localItems
                }
            }

            val allMasters = runCatching { masterIngredientDao.getAll() }.getOrElse { emptyList() }
            val userMasters = if (uid.isNotBlank()) {
                runCatching { masterIngredientDao.getAllForUser(uid) }.getOrElse { emptyList() }
            } else {
                emptyList()
            }
            val masterIngredients = (allMasters + userMasters).associateBy { it.ingredientId }

            val pantryItems = if (uid.isNotBlank()) {
                runCatching { ingredientUserDao.getAllByUser(uid) }.getOrElse { emptyList() }
            } else {
                runCatching { ingredientUserDao.getAll() }.getOrElse { emptyList() }
            }
            val pantryByIngredient = pantryItems.groupBy { it.ingredientId }
            val zone = java.time.ZoneId.of("Asia/Kuala_Lumpur")
            val today = java.time.LocalDate.now(zone)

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
                    recipeItems =
                        ingredientDao.getIngredientsForRecipeOnce(recipeId).map { it.toModel() }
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
        val allBatches =
            ingredientUserDao.getAllByUser(uid).filterNot { it.isPendingShoppingTransfer }
        val zone = java.time.ZoneId.of("Asia/Kuala_Lumpur")
        val today = java.time.LocalDate.now(zone)
        val plannedUpdates = mutableMapOf<Long, Double>()
        val usedRows = mutableListOf<UsedRow>()

        for ((ingredientId, rows) in recipeItems.groupBy { it.ingredientId }) {
            val master = masterMap[ingredientId] ?: return@withContext Result.failure(
                IllegalStateException("Ingredient information is missing for ingredient $ingredientId.")
            )
            val requiredUnit = rows.firstOrNull()?.unit.orEmpty()
            if (requiredUnit.isBlank()) {
                return@withContext Result.failure(
                    IllegalStateException("The recipe has no unit for ${master.ingredientName}.")
                )
            }
            var requiredQty = 0.0
            for (row in rows) {
                val rowQty = row.quantity ?: 1.0
                val rowUnit = row.unit.orEmpty()
                if (!rowQty.isFinite() || rowQty <= 0.0) {
                    return@withContext Result.failure(
                        IllegalArgumentException("Invalid quantity for ${master.ingredientName}.")
                    )
                }
                val normalizedQty = UnitConversionHelper.convert(
                    amount = rowQty,
                    fromUnit = rowUnit,
                    toUnit = requiredUnit,
                    unitWeight = master.weight,
                    unitWeightUnit = master.unit
                ) ?: return@withContext Result.failure(
                    IllegalArgumentException("Cannot combine $rowUnit and $requiredUnit for ${master.ingredientName}.")
                )
                requiredQty += normalizedQty
            }

            val batches = allBatches.filter { batch ->
                batch.ingredientId == ingredientId &&
                        (batch.quantity ?: 0.0) > 0.0 &&
                        isBatchValidAndNotExpired(batch.expiredDate, zone, today)
            }.sortedBy { if (it.expiredDate > 0L) it.expiredDate else Long.MAX_VALUE }

            if (batches.isEmpty()) {
                return@withContext Result.failure(
                    IllegalStateException("No valid stock available for ${master.ingredientName}.")
                )
            }

            var remaining = requiredQty
            for (batch in batches) {
                if (remaining <= 1e-6) break
                val currentQty = batch.quantity ?: 0.0
                val batchUnit = batch.quantityUnit.orEmpty()
                val availableInRequiredUnit = UnitConversionHelper.convert(
                    amount = currentQty,
                    fromUnit = batchUnit,
                    toUnit = requiredUnit,
                    unitWeight = master.weight,
                    unitWeightUnit = master.unit
                ) ?: continue
                if (availableInRequiredUnit <= 0.0) continue

                val deductInRequiredUnit = minOf(availableInRequiredUnit, remaining)
                val deductInBatchUnit = UnitConversionHelper.convert(
                    amount = deductInRequiredUnit,
                    fromUnit = requiredUnit,
                    toUnit = batchUnit,
                    unitWeight = master.weight,
                    unitWeightUnit = master.unit
                ) ?: return@withContext Result.failure(
                    IllegalArgumentException("Cannot convert ${master.ingredientName} from $requiredUnit to $batchUnit.")
                )
                if (deductInBatchUnit > currentQty + 1e-6) {
                    return@withContext Result.failure(
                        IllegalStateException("The stock quantity changed for ${master.ingredientName}. Please refresh and try again.")
                    )
                }
                plannedUpdates[batch.id] = (currentQty - deductInBatchUnit).coerceAtLeast(0.0)
                usedRows += UsedRow(
                    master.ingredientName, master.category ?: "Other",
                    deductInBatchUnit, batchUnit, batch.id
                )
                remaining -= deductInRequiredUnit
            }

            if (remaining > 1e-6) {
                val available = requiredQty - remaining
                return@withContext Result.failure(
                    IllegalStateException(
                        "Not enough ${master.ingredientName}. Need ${"%.2f".format(requiredQty)} $requiredUnit, available ${
                            "%.2f".format(
                                available
                            )
                        } $requiredUnit."
                    )
                )
            }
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
                        Log.d(
                            "RecipeUsage",
                            "Offline whole-recipe stock update queued: ${updated.id}",
                            e
                        )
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

    suspend fun publishPersonalRecipe(recipeId: Long): Result<String> =
        withContext(Dispatchers.IO) {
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
                        ingredientDao.insertAll(remote.map {
                            it.toEntity().copy(syncState = "synced")
                        })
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
                val requestId =
                    if (activePublishRecipeId == recipeId && !activePublishRequestId.isNullOrBlank()) {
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
                    val msg = (response["message"] as? JsonPrimitive)?.contentOrNull
                        ?: "Unable to publish recipe."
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
        val isDuplicate =
            _recipes.value.any { it.recipeName.trim().equals(cleanName, ignoreCase = true) }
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
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        error = com.example.smartpantry.core.userMessage(e)
                    )
                }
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
            val created =
                createRecipeIngredient(local.toModel().copy(id = null, recipeId = serverRecipeId))
            val serverIngredientId = created?.id
            if (serverIngredientId != null) {
                ingredientDao.replaceId(
                    local.id,
                    local.copy(id = serverIngredientId, syncState = "synced")
                )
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
                if (!existing.userId.isNullOrBlank() && !isSameUser(
                        existing.userId,
                        uid
                    )
                ) return@launch

                val finalLocalPath = when {
                    updated.localRecipeImage == null -> existing.localRecipeImage
                    updated.localRecipeImage.startsWith("/data") -> updated.localRecipeImage
                    else -> try {
                        saveImageToInternalStorage(
                            getApplication(),
                            Uri.parse(updated.localRecipeImage)
                        )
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

    fun deleteRecipe(recipeId: Long) = deleteRecipeEverywhere(recipeId)

    fun addIngredientToRecipe(
        recipeId: Long,
        ingredientId: Long,
        quantity: Double?,
        unit: String?
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                dao.getById(recipeId) ?: return@launch
                val tempId =
                    ingredientDao.getMinLocalId()?.let { if (it >= 0L) -1L else it - 1L } ?: -1L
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
                        val created =
                            createRecipeIngredient(newItem.copy(id = null, recipeId = recipeId))
                        val serverIngredientId = created?.id
                        if (serverIngredientId != null) {
                            ingredientDao.replaceId(
                                tempId,
                                newItem.copy(id = serverIngredientId).toEntity()
                                    .copy(syncState = "synced")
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
                ingredientDao.updateSyncState(recipeIngredientId, "pending_delete")
                if (isDeviceOnline()) {
                    try {
                        deleteIngredientRemote(recipeIngredientId)
                        ingredientDao.deleteById(recipeIngredientId)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(
                            "RecipeSync",
                            "Offline/remote ingredient-delete queued: $recipeIngredientId",
                            e
                        )
                    }
                } else {
                    Log.d(
                        "RecipeSync",
                        "Offline ingredient-delete queued immediately: $recipeIngredientId"
                    )
                }
            } catch (e: Exception) {
                Log.e("RecipeSync", "Delete ingredient failed for $recipeIngredientId", e)
            }
        }
    }

    fun syncPendingItems() {
        if (!isDeviceOnline()) return
        refreshRecipes(force = true)
    }

    fun refreshRecipes(force: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            val uid = currentUserId() ?: return@launch
            dao.cancelPendingDeletes(uid)
            if (!isDeviceOnline()) return@launch
            _isLoading.value = true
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
                                Log.w("RecipeSync", "Ingredient update failed for ${local.id}", e)
                            }
                        }
                        dao.replaceId(
                            row.id,
                            row.copy(
                                syncState = "synced",
                                recipeImage = remoteUrl,
                                pendingImagePath = null
                            )
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failedUpdateIds.add(row.id)
                        Log.w("RecipeSync", "Pending update failed for ${row.id}", e)
                    }
                }

                val dirtyRecipeIds = dao.getPendingCreates(uid).map { it.id }.toSet() +
                        dao.getPendingUpdates(uid).map { it.id } + failedUpdateIds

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
                            ingredientDao.deleteByRecipe(rId)
                            if (remoteIngs.isNotEmpty()) {
                                ingredientDao.insertAll(remoteIngs.map {
                                    it.toEntity().copy(syncState = "synced")
                                })
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w("RecipeSync", "Ingredient pull failed for $rId", e)
                        }
                    }
                }

                val keepIds = (remote.mapNotNull { it.recipeId } + dirtyRecipeIds).distinct()
                if (keepIds.isEmpty()) {
                    dao.deleteAllSyncedForUser(uid)
                } else {
                    dao.deleteSyncedNotIn(uid, keepIds)
                }

                remote.forEach { r ->
                    val rId = r.recipeId ?: return@forEach
                    if (rId in dirtyRecipeIds) return@forEach
                    try {
                        val remoteIngIds = getRecipeIngredientsFromRemote(rId).mapNotNull { it.id }
                        if (remoteIngIds.isEmpty()) {
                            ingredientDao.deleteAllSyncedForRecipe(rId)
                        } else {
                            ingredientDao.deleteSyncedNotIn(rId, remoteIngIds)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w("RecipeSync", "Ingredient prune failed for $rId", e)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("RecipeSync", "Refresh failed", e)
            } finally {
                _isLoading.value = false
            }
        }
    }

    suspend fun getIngredientsForRecipeOnce(recipeId: Long): List<RecipeIngredient> =
        withContext(Dispatchers.IO) {
            try {
                ingredientDao.getIngredientsForRecipeOnce(recipeId).map { it.toModel() }
            } catch (_: Exception) {
                emptyList()
            }
        }

    fun loadRecommendedRecipes() {
        viewModelScope.launch(Dispatchers.IO) {
            _isLoading.value = true
            try {
                val uid = currentUserId().orEmpty()
                val userPantry =
                    if (uid.isNotBlank()) ingredientUserDao.getAllByUser(uid) else ingredientUserDao.getAll()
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
                val masterIngredients =
                    (fallbackMasters + userMasters).associateBy { it.ingredientId }
                val zone = java.time.ZoneId.of("Asia/Kuala_Lumpur")
                val startOfTodayMs =
                    java.time.LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()
                val oneDayMs = 24 * 60 * 60 * 1000L
                val allRecipes = _recipes.value
                val ingredientsByRecipe =
                    ingredientDao.getAll().map { it.toModel() }.groupBy { it.recipeId }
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
                        val ingredientName =
                            master?.ingredientName ?: "Ingredient #${item.ingredientId}"

                        val validBatches =
                            pantryGrouped[item.ingredientId].orEmpty().filter { batch ->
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

                        val quantityRatio =
                            if (requiredQty > 0.0) (availableQty / requiredQty).coerceIn(
                                0.0,
                                1.0
                            ) else 1.0
                        if (availableQty + 1e-6 >= requiredQty) matchingCount++ else missingList.add(
                            ingredientName
                        )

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
                _isLoading.value = false
            }
        }
    }
}