package com.example.smartpantry.viewmodel

import com.example.smartpantry.viewmodel.community.CommunityViewModel

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.smartpantry.Screen.CommunityScreen.ingredientProblem
import com.example.smartpantry.Screen.CommunityScreen.stepProblem
import com.example.smartpantry.community.DraftIngredient
import com.example.smartpantry.community.RecipeDraft
import com.example.smartpantry.model.Recipe
import com.example.smartpantry.model.RecipeIngredient
import com.example.smartpantry.data.community.CommunityRepository
import com.example.smartpantry.storage.local.AppDatabase
import com.example.smartpantry.storage.local.deleteLocalImage
import com.example.smartpantry.storage.local.saveImageToInternalStorage
import com.example.smartpantry.storage.local.toEntity
import com.example.smartpantry.storage.local.toModel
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
import com.example.smartpantry.storage.remote.uploadRecipeImage
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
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
                        masterIngredientDao.deleteOtherUsersPrivate(uid)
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
        it.copy(recipeName = com.example.smartpantry.Screen.CommunityScreen.cleanInput(v, 150, 0), error = null)
    }

    fun onCategoryChange(v: String) = _uiState.update { it.copy(category = v, error = null) }

    fun onDescriptionChange(v: String) = _uiState.update {
        it.copy(description = com.example.smartpantry.Screen.CommunityScreen.cleanInput(v, 5000, 8), error = null)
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

    private suspend fun resolvePersistedRecipeId(candidateId: Long, title: String): Long {
        if (candidateId > 0L && dao.getById(candidateId) != null) {
            return candidateId
        }
        val cleanTitle = title.trim()
        if (cleanTitle.isNotBlank()) {
            val matched = _recipes.value.firstOrNull { recipe ->
                recipe.recipeName.trim().equals(cleanTitle, ignoreCase = true)
            }
            val matchedId = matched?.recipeId
            if (matchedId != null && matchedId > 0L) return matchedId
        }
        return candidateId
    }

    /**
     * Primary entry point: saves or updates the personal recipe in Room + Supabase,
     * then syncs the draft to CommunityViewModel if provided.
     */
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
                    val uid = currentUserId()
                    val localExisting = if (isEditingExisting && draft.recipeId > 0L) {
                        dao.getById(draft.recipeId)
                    } else {
                        null
                    }
                    val ownsRecipe = localExisting != null &&
                            uid != null &&
                            !localExisting.userId.isNullOrBlank() &&
                            isSameUser(localExisting.userId, uid)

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

                communityVm?.syncDraftToCommunitySuspend(
                    draft.copy(recipeId = resolvedId)
                )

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

    /**
     * Primary delete entry point: deletes from personal Room + Supabase and also
     * removes the linked community recipe if communityVm is provided.
     */
    fun deleteRecipeEverywhere(
        recipeId: Long,
        communityRecipeId: Long = recipeId,
        communityVm: CommunityViewModel? = null,
        onComplete: () -> Unit = {}
    ) {
        if (_isLoading.value) return
        viewModelScope.launch {
            _isLoading.value = true
            try {
                if (recipeId > 0L) {
                    withContext(Dispatchers.IO) {
                        val uid = currentUserId()
                        val existing = dao.getById(recipeId)
                        if (existing != null && (uid == null || existing.userId.isNullOrBlank() || isSameUser(existing.userId, uid))) {
                            deleteLocalImage(existing.localRecipeImage)
                            ingredientDao.deleteByRecipe(recipeId)
                            dao.deleteById(recipeId)
                            deleteIngredientsRemote(existing.id)
                            deleteRecipeRemote(existing.id, uid)
                        }
                    }
                }
                if (communityVm != null && communityRecipeId > 0L) {
                    communityVm.deleteCommunityRecipeOnly(communityRecipeId)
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
                _isLoading.value = false
            }
        }
    }

    suspend fun saveDraftNow(draft: RecipeDraft): Result<Long> = withContext(Dispatchers.IO) {
        try {
            val uid = currentUserId()
                ?: return@withContext Result.failure(IllegalStateException("Please sign in first."))

            val cleanName = draft.title.trim()
            if (cleanName.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Recipe name is required."))
            }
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

            val existingRecipeId = draft.recipeId.takeIf { it > 0L }
            val existingEntity = existingRecipeId?.let { dao.getById(it) }

            val baseRecipe = Recipe(
                recipeId = existingEntity?.id,
                recipeName = cleanName,
                recipeCategory = draft.category.ifBlank { draft.cuisine.ifBlank { "Other" } },
                isVegan = draft.vegan || draft.dietary.equals("Vegan", ignoreCase = true),
                description = draft.description.trim().ifBlank { null },
                cookingSteps = cleanSteps,
                createAt = existingEntity?.createAt ?: System.currentTimeMillis(),
                localRecipeImage = localPath ?: existingEntity?.localRecipeImage,
                recipeImage = existingEntity?.recipeImage,
                userId = uid
            )

            val savedRecipeId: Long = if (existingEntity != null) {
                dao.update(baseRecipe.toEntity())
                updateRecipeRemote(existingEntity.id, baseRecipe)
                existingEntity.id
            } else {
                val insertedLocalId = dao.insert(baseRecipe.toEntity())
                pushRecipeToSupabase(insertedLocalId)
                resolvePersistedRecipeId(insertedLocalId, cleanName)
            }

            val resolvedIngredients = draft.ingredients
                .filter { it.id > 0L }
                .map { item: DraftIngredient ->
                    val qty = item.quantity.trim().toDoubleOrNull()
                        ?.takeIf { it.isFinite() && it > 0.0 } ?: 1.0
                    RecipeIngredient(
                        id = null,
                        recipeId = savedRecipeId,
                        ingredientId = item.id,
                        quantity = qty,
                        unit = item.unit.trim().ifBlank { "g" }
                    )
                }

            ingredientDao.deleteByRecipe(savedRecipeId)
            deleteIngredientsRemote(savedRecipeId)
            if (resolvedIngredients.isNotEmpty()) {
                ingredientDao.insertAll(resolvedIngredients.map { it.toEntity() })
                resolvedIngredients.forEach { item ->
                    createRecipeIngredient(item.copy(id = null, recipeId = savedRecipeId))
                }
            }

            Result.success(savedRecipeId)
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

            val recipeId = draft.recipeId.takeIf { it > 0L }
                ?: return@withContext Result.failure(IllegalArgumentException("Missing recipe ID to update."))

            val existing = dao.getById(recipeId)
                ?: return@withContext Result.failure(IllegalStateException("Recipe not found."))

            if (!existing.userId.isNullOrBlank() && !isSameUser(existing.userId, uid)) {
                return@withContext Result.failure(IllegalStateException("You cannot edit another user's recipe."))
            }

            val cleanName = draft.title.trim()
            if (cleanName.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Recipe name is required."))
            }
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
            if (imageChanged) deleteLocalImage(existing.localRecipeImage)

            var remoteUrl = if (imageChanged) null else existing.recipeImage
            if (remoteUrl == null && finalLocalPath != null) {
                val file = File(finalLocalPath)
                if (file.exists()) {
                    remoteUrl = uploadRecipeImage(Uri.fromFile(file), getApplication())
                }
            }

            check(isSameUser(currentUserId(), uid)) { "Please reopen this page after switching accounts." }

            val merged = existing.toModel().copy(
                recipeId = existing.id,
                recipeName = cleanName,
                recipeCategory = draft.category.ifBlank { draft.cuisine.ifBlank { "Other" } },
                isVegan = draft.vegan || draft.dietary.equals("Vegan", ignoreCase = true),
                description = draft.description.trim().ifBlank { null },
                cookingSteps = cleanSteps,
                localRecipeImage = finalLocalPath,
                recipeImage = remoteUrl,
                userId = uid
            )

            dao.update(merged.toEntity())
            updateRecipeRemote(existing.id, merged)

            val resolvedIngredients = draft.ingredients
                .filter { it.id > 0L }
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
            deleteIngredientsRemote(existing.id)
            if (resolvedIngredients.isNotEmpty()) {
                ingredientDao.insertAll(resolvedIngredients.map { it.toEntity() })
                resolvedIngredients.forEach { item ->
                    createRecipeIngredient(item.copy(id = null, recipeId = existing.id))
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
        val master = masterIngredientDao.getAllForUser(uid).firstOrNull { it.id == ingredientId }
            ?: return@withContext Result.failure(
                IllegalStateException("Ingredient information could not be found.")
            )
        val referenceWeight = master.weight
        val referenceUnit = master.unit
        val zone = java.time.ZoneId.of("Asia/Kuala_Lumpur")
        val today = java.time.LocalDate.now(zone)

        val batches = ingredientUserDao.getAllByUser(uid)
            .filter { batch ->
                batch.ingredientId == ingredientId &&
                        (batch.quantity ?: 0.0) > 0.0 &&
                        java.time.Instant.ofEpochMilli(batch.expiredDate).atZone(zone).toLocalDate() >= today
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
            val availableInRequestedUnit = com.example.smartpantry.Screen.CommunityScreen
                .UnitConversionHelper.convert(
                    amount = currentQuantity,
                    fromUnit = batchUnit,
                    toUnit = unit,
                    unitWeight = referenceWeight,
                    unitWeightUnit = referenceUnit
                ) ?: continue
            if (availableInRequestedUnit <= 0.0) continue

            val useInRequestedUnit = minOf(availableInRequestedUnit, remainingInRequestedUnit)
            val useInBatchUnit = com.example.smartpantry.Screen.CommunityScreen
                .UnitConversionHelper.convert(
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
            .map { batch -> batch.copy(quantity = plannedUpdates.getValue(batch.id)) }

        try {
            updatedBatches.forEach { updated ->
                ingredientUserDao.insert(updated)
                updateIngredientUser(updated.id, updated.toModel())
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
            if (recipeItems.isEmpty()) {
                val remote = getRecipeIngredientsFromRemote(recipeId)
                if (remote.isNotEmpty()) {
                    ingredientDao.insertAll(remote.map { it.toEntity() })
                    recipeItems = ingredientDao.getIngredientsForRecipeOnce(recipeId).map { it.toModel() }
                }
            }
            val masterIngredients = if (uid.isNotBlank()) {
                masterIngredientDao.getAllForUser(uid).associateBy { it.id }
            } else {
                masterIngredientDao.getAll().associateBy { it.id }
            }
            val pantryItems = if (uid.isNotBlank()) {
                ingredientUserDao.getAllByUser(uid)
            } else {
                ingredientUserDao.getAll()
            }
            val pantryByIngredient = pantryItems.groupBy { it.ingredientId }
            val zone = java.time.ZoneId.of("Asia/Kuala_Lumpur")
            val today = java.time.LocalDate.now(zone)

            recipeItems.map { item ->
                val master = masterIngredients[item.ingredientId]
                val stocks = pantryByIngredient[item.ingredientId].orEmpty().filter { batch ->
                    val quantity = batch.quantity ?: 0.0
                    quantity > 0.0 &&
                            java.time.Instant.ofEpochMilli(batch.expiredDate).atZone(zone).toLocalDate() >= today
                }
                val convertibleStocks = stocks.mapNotNull { batch ->
                    val converted = com.example.smartpantry.Screen.CommunityScreen
                        .UnitConversionHelper.convert(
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
        val recipeItems = ingredientDao.getIngredientsForRecipeOnce(recipeId).map { it.toModel() }
        if (recipeItems.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("This recipe has no ingredients."))
        }
        val masterMap = masterIngredientDao.getAllForUser(uid).associateBy { it.id }
        val allBatches = ingredientUserDao.getAllByUser(uid)
        val zone = java.time.ZoneId.of("Asia/Kuala_Lumpur")
        val today = java.time.LocalDate.now(zone)
        val plannedUpdates = mutableMapOf<Long, Double>()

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
                val normalizedQty = com.example.smartpantry.Screen.CommunityScreen
                    .UnitConversionHelper.convert(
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
                        java.time.Instant.ofEpochMilli(batch.expiredDate).atZone(zone).toLocalDate() >= today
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
                val availableInRequiredUnit = com.example.smartpantry.Screen.CommunityScreen
                    .UnitConversionHelper.convert(
                        amount = currentQty,
                        fromUnit = batchUnit,
                        toUnit = requiredUnit,
                        unitWeight = master.weight,
                        unitWeightUnit = master.unit
                    ) ?: continue
                if (availableInRequiredUnit <= 0.0) continue

                val deductInRequiredUnit = minOf(availableInRequiredUnit, remaining)
                val deductInBatchUnit = com.example.smartpantry.Screen.CommunityScreen
                    .UnitConversionHelper.convert(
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
                remaining -= deductInRequiredUnit
            }

            if (remaining > 1e-6) {
                val available = requiredQty - remaining
                return@withContext Result.failure(
                    IllegalStateException(
                        "Not enough ${master.ingredientName}. Need ${"%.2f".format(requiredQty)} $requiredUnit, available ${"%.2f".format(available)} $requiredUnit."
                    )
                )
            }
        }

        val batchesToUpdate = allBatches.filter { it.id in plannedUpdates }
            .map { batch -> batch.copy(quantity = plannedUpdates.getValue(batch.id)) }

        try {
            batchesToUpdate.forEach { updated ->
                ingredientUserDao.insert(updated)
                updateIngredientUser(updated.id, updated.toModel())
            }
        } catch (e: Exception) {
            Log.e("RecipeUsage", "Whole recipe stock update failed", e)
            return@withContext Result.failure(
                IllegalStateException("Stock was updated locally, but cloud synchronisation failed: ${e.message}")
            )
        }
        Result.success("Recipe ingredients deducted from your pantry.")
    }

    suspend fun publishPersonalRecipe(recipeId: Long): Result<String> = withContext(Dispatchers.IO) {
        try {
            currentUserId()
                ?: return@withContext Result.failure(IllegalStateException("Please sign in again."))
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
                    ingredientDao.insertAll(remote.map { it.toEntity() })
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
                        } catch (_: Exception) { null }
                    }
                }
                val cleanSteps = s.cookingSteps.map { it.trim() }.filter { it.isNotEmpty() }
                val newRecipe = Recipe(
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
                val localRecipeId = dao.insert(newRecipe.toEntity())
                if (ingredients.isNotEmpty()) {
                    val withFk = ingredients.map { it.copy(id = null, recipeId = localRecipeId) }
                    ingredientDao.insertAll(withFk.map { it.toEntity() })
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
                pushRecipeToSupabase(localRecipeId)
            } catch (e: Exception) {
                Log.e("RecipeSync", "Create failed", e)
                _uiState.update { it.copy(isSaving = false, error = com.example.smartpantry.core.userMessage(e)) }
            }
        }
    }

    private suspend fun pushRecipeToSupabase(localRecipeId: Long) = withContext(Dispatchers.IO) {
        val uid = currentUserId() ?: throw IllegalStateException("Please sign in first.")
        val entity = dao.getById(localRecipeId) ?: return@withContext
        val recipeWithUser = entity.toModel().copy(
            recipeId = null,
            userId = entity.userId?.trim()?.takeIf { it.isNotBlank() } ?: uid
        )
        var remoteUrl = entity.recipeImage
        val localPath = entity.localRecipeImage
        if (remoteUrl == null && localPath != null) {
            val file = File(localPath)
            if (file.exists()) {
                remoteUrl = uploadRecipeImage(Uri.fromFile(file), getApplication())
            }
        }
        val savedRemote = try {
            createRecipe(recipeWithUser.copy(recipeImage = remoteUrl))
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
                ingredientDao.replaceId(local.id, local.copy(id = serverIngredientId))
            }
        }
        dao.replaceId(localRecipeId, entity.copy(id = serverRecipeId, userId = uid, recipeImage = remoteUrl))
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
                    } catch (_: Exception) { existing.localRecipeImage }
                }
                val imageChanged = finalLocalPath != existing.localRecipeImage
                if (imageChanged) deleteLocalImage(existing.localRecipeImage)
                var remoteUrl = if (imageChanged) null else existing.recipeImage
                if (remoteUrl == null && finalLocalPath != null) {
                    val f = File(finalLocalPath)
                    if (f.exists()) remoteUrl = uploadRecipeImage(Uri.fromFile(f), getApplication())
                }
                if (!isSameUser(currentUserId(), uid)) return@launch
                val merged = updated.copy(
                    recipeId = existing.id,
                    recipeName = cleanName,
                    userId = uid,
                    createAt = existing.createAt,
                    localRecipeImage = finalLocalPath,
                    recipeImage = remoteUrl
                )
                dao.update(merged.toEntity())
                updateRecipeRemote(existing.id, merged)
            } catch (e: Exception) {
                Log.e("RecipeSync", "Update failed", e)
            }
        }
    }

    fun deleteRecipeById(recipeId: Long) = deleteRecipe(recipeId)

    fun deleteRecipe(recipeId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val uid = currentUserId() ?: return@launch
                val existing = dao.getById(recipeId) ?: return@launch
                if (!existing.userId.isNullOrBlank() && !isSameUser(existing.userId, uid)) return@launch
                deleteLocalImage(existing.localRecipeImage)
                ingredientDao.deleteByRecipe(recipeId)
                dao.deleteById(recipeId)
                deleteIngredientsRemote(existing.id)
                deleteRecipeRemote(existing.id, uid)
            } catch (e: Exception) {
                Log.e("RecipeSync", "Delete failed", e)
            }
        }
    }

    fun addIngredientToRecipe(recipeId: Long, ingredientId: Long, quantity: Double?, unit: String?) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val recipe = dao.getById(recipeId) ?: return@launch
                val serverRecipeId = recipe.id
                val newItem = RecipeIngredient(
                    id = null,
                    recipeId = recipeId,
                    ingredientId = ingredientId,
                    quantity = quantity,
                    unit = unit
                )
                val localId = ingredientDao.insert(newItem.toEntity())
                val created = createRecipeIngredient(newItem.copy(id = null, recipeId = serverRecipeId))
                val serverIngredientId = created?.id
                if (serverIngredientId != null) {
                    ingredientDao.replaceId(localId, newItem.copy(id = serverIngredientId).toEntity())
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
                ingredientDao.update(merged.toEntity())
                com.example.smartpantry.storage.remote.updateRecipeIngredient(recipeIngredientId, merged)
            } catch (e: Exception) {
                Log.e("RecipeSync", "Update ingredient failed", e)
            }
        }
    }

    fun deleteRecipeIngredient(recipeIngredientId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                ingredientDao.deleteById(recipeIngredientId)
                deleteIngredientRemote(recipeIngredientId)
            } catch (e: Exception) {
                Log.e("RecipeSync", "Delete ingredient failed", e)
            }
        }
    }

    fun syncPendingItems() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val uid = currentUserId() ?: return@launch
                val all = dao.observeByUser(uid).first()
                all.filter { it.recipeImage == null }.forEach { pushRecipeToSupabase(it.id) }
            } catch (e: Exception) {
                Log.e("RecipeSync", "sync failed", e)
            }
        }
    }

    fun refreshRecipes(force: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            val uid = currentUserId() ?: return@launch
            _isLoading.value = true
            try {
                dao.deleteOtherUsers(uid)
                val remote = getRecipes().filter { isSameUser(it.userId, uid) }
                if (remote.isNotEmpty()) {
                    dao.insertAll(remote.map { it.toEntity() })
                    remote.forEach { r ->
                        val rId = r.recipeId ?: return@forEach
                        val remoteIngs = getRecipeIngredientsFromRemote(rId)
                        ingredientDao.deleteByRecipe(rId)
                        if (remoteIngs.isNotEmpty()) {
                            ingredientDao.insertAll(remoteIngs.map { it.toEntity() })
                        }
                    }
                }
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
            } catch (_: Exception) { emptyList() }
        }

    fun loadRecommendedRecipes() {
        viewModelScope.launch(Dispatchers.IO) {
            _isLoading.value = true
            try {
                val uid = currentUserId().orEmpty()
                val userPantry = if (uid.isNotBlank()) ingredientUserDao.getAllByUser(uid) else ingredientUserDao.getAll()
                val pantryGrouped = userPantry.groupBy { it.ingredientId }
                val masterIngredients = if (uid.isNotBlank()) {
                    masterIngredientDao.getAllForUser(uid).associateBy { it.id }
                } else {
                    masterIngredientDao.getAll().associateBy { it.id }
                }
                val zone = java.time.ZoneId.of("Asia/Kuala_Lumpur")
                val startOfTodayMs = java.time.LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()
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
                            val convertedQty = com.example.smartpantry.Screen.CommunityScreen
                                .UnitConversionHelper.convert(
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
                _isLoading.value = false
            }
        }
    }
}
