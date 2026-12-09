package com.example.smartpantry.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.smartpantry.Screen.CommunityScreen.UnitConversionHelper
import com.example.smartpantry.hardware.NotificationHelper
import com.example.smartpantry.model.Ingredient
import com.example.smartpantry.model.IngredientUser
import com.example.smartpantry.storage.local.AppDatabase
import com.example.smartpantry.storage.local.toEntity
import com.example.smartpantry.storage.local.toModel
import com.example.smartpantry.storage.remote.createIngredient
import com.example.smartpantry.storage.remote.createIngredientUser
import com.example.smartpantry.storage.remote.deleteIngredientUser
import com.example.smartpantry.storage.remote.getIngredientUsers
import com.example.smartpantry.storage.remote.getIngredients
import com.example.smartpantry.storage.remote.supabase
import com.example.smartpantry.storage.remote.updateIngredientUser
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
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.Calendar
import java.util.concurrent.TimeUnit
import kotlin.math.abs

private const val BATCH_DONE_EPSILON = 1e-4

@OptIn(ExperimentalCoroutinesApi::class)
class IngredientUserViewModel(app: Application) : AndroidViewModel(app) {

    private val dao by lazy { AppDatabase.get(app).ingredientUserDao() }
    private val ingredientDao by lazy { AppDatabase.get(app).ingredientDao() }

    private val activeUserId: Flow<String?> = supabase.auth.sessionStatus
        .map { status ->
            when (status) {
                is SessionStatus.Authenticated -> status.session.user?.id?.trim()?.takeIf { it.isNotBlank() }
                else -> supabase.auth.currentUserOrNull()?.id?.trim()?.takeIf { it.isNotBlank() }
            }
        }
        .distinctUntilChanged()

    private val _inventory = MutableStateFlow<List<IngredientUser>>(emptyList())
    val inventory: StateFlow<List<IngredientUser>> = _inventory.asStateFlow()

    private val _allIngredients = MutableStateFlow<List<Ingredient>>(emptyList())
    val allIngredients: StateFlow<List<Ingredient>> = _allIngredients.asStateFlow()

    private val _stagedItems = MutableStateFlow<List<IngredientUser>>(emptyList())
    val stagedItems: StateFlow<List<IngredientUser>> = _stagedItems.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    init {
        viewModelScope.launch {
            activeUserId.collect { uid ->
                _stagedItems.value = emptyList()
                if (uid.isNullOrBlank()) {
                    _inventory.value = emptyList()
                    _allIngredients.value = emptyList()
                } else {
                    withContext(Dispatchers.IO) {
                        dao.deleteOtherUsers(uid)
                        ingredientDao.deleteOtherUsersPrivate(uid)
                    }
                    refreshData()
                    refreshInventory(force = true)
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
                    _inventory.value = entities
                        .map { it.toModel() }
                        .filter { (it.quantity ?: 0.0) > BATCH_DONE_EPSILON }
                }
        }

        viewModelScope.launch {
            activeUserId
                .flatMapLatest { uid ->
                    if (uid.isNullOrBlank()) flowOf(emptyList())
                    else ingredientDao.observeForUser(uid)
                }
                .collect { entities -> _allIngredients.value = entities.map { it.toModel() } }
        }
    }

    private fun currentUserId(): String? =
        supabase.auth.currentUserOrNull()?.id?.trim()?.takeIf { it.isNotBlank() }

    private fun isSameUser(left: String?, right: String?): Boolean {
        val a = left?.trim().orEmpty()
        val b = right?.trim().orEmpty()
        return a.isNotEmpty() && b.isNotEmpty() && a.equals(b, ignoreCase = true)
    }

    private fun normalizeQty(value: Double): Double =
        if (!value.isFinite() || abs(value) <= BATCH_DONE_EPSILON) 0.0 else value

    private fun isSamePurchasePrice(
        firstPrice: Double?,
        firstPriceUnit: String?,
        secondPrice: Double?,
        secondPriceUnit: String?
    ): Boolean {

        if (firstPrice == null && secondPrice == null)
            return true

        if (firstPrice == null || secondPrice == null)
            return false

        if (!firstPrice.isFinite() || !secondPrice.isFinite())
            return false

        if (firstPriceUnit.isNullOrBlank() ||
            secondPriceUnit.isNullOrBlank())
            return false

        return firstPrice == secondPrice &&
                firstPriceUnit == secondPriceUnit
    }


    fun refreshData() {
        if (!isDeviceOnline(getApplication())) {
            Log.d("Inventory", "Offline, skipping refreshData.")
            return
        }

        viewModelScope.launch {
            val uid = currentUserId() ?: return@launch
            _isLoading.value = true
            try {
                withContext(Dispatchers.IO) {
                    dao.deleteOtherUsers(uid)
                    ingredientDao.deleteOtherUsersPrivate(uid)
                }
                val remoteIngredients = getIngredients()
                if (remoteIngredients.isNotEmpty()) {
                    withContext(Dispatchers.IO) {
                        ingredientDao.insertAll(remoteIngredients.map { it.toEntity().copy(syncState = "synced") })
                    }
                }
            } catch (e: Exception) {
                Log.e("Inventory", "Failed to sync ingredients", e)
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun refreshAfterShoppingTransfer() {
        if (!isDeviceOnline(getApplication())) return
        viewModelScope.launch(Dispatchers.IO) {
            val uid = currentUserId() ?: return@launch
            try {
                dao.deleteOtherUsers(uid)
                ingredientDao.deleteOtherUsersPrivate(uid)
                val ingredients = getIngredients()
                if (ingredients.isNotEmpty()) {
                    ingredientDao.insertAll(ingredients.map { it.toEntity().copy(syncState = "synced") })
                }
                val batches = getIngredientUsers().filter {
                    isSameUser(it.userId, uid) && (it.quantity ?: 0.0) > BATCH_DONE_EPSILON
                }
                if (batches.isNotEmpty()) {
                    dao.insertAll(batches.map { it.toEntity().copy(syncState = "synced") })
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (problem: Exception) {
                Log.e("Inventory", "Shopping transfer refresh failed", problem)
            }
        }
    }

    fun refreshInventory(force: Boolean = false) {
        if (!isDeviceOnline(getApplication())) {
            Log.d("Inventory", "Offline, skipping refreshInventory.")
            return
        }

        viewModelScope.launch(Dispatchers.IO) {
            val uid = currentUserId() ?: return@launch
            try {
                dao.deleteOtherUsers(uid)

                val pendingCreates = dao.getPendingCreates(uid)
                for (row in pendingCreates) {
                    if ((row.quantity ?: 0.0) <= BATCH_DONE_EPSILON) {
                        dao.deleteById(row.id)
                        continue
                    }
                    try {
                        val created = createIngredientUser(row.toModel().copy(id = null, userId = uid))
                        val remoteId = created.id ?: continue
                        dao.replaceLocalWithRemote(
                            row.id,
                            created.toEntity().copy(syncState = "synced")
                        )
                    } catch (e: Exception) {
                        Log.w("Inventory", "Pending create failed for ${row.id}", e)
                    }
                }

                val pendingUpdates = dao.getPendingUpdates(uid)
                val failedUpdateIds = mutableSetOf<Long>()
                for (row in pendingUpdates) {
                    val cleanQty = normalizeQty(row.quantity ?: 0.0)
                    if (cleanQty <= BATCH_DONE_EPSILON) {
                        try {
                            deleteIngredientUser(row.id)
                            dao.deleteById(row.id)
                        } catch (e: Exception) {
                            dao.updateSyncState(row.id, "pending_delete")
                            failedUpdateIds.add(row.id)
                            Log.w("Inventory", "Finished batch delete failed; queued pending_delete: ${row.id}", e)
                        }
                        continue
                    }
                    try {
                        updateIngredientUser(row.id, row.toModel().copy(quantity = cleanQty, userId = uid))
                        dao.updateSyncState(row.id, "synced")
                    } catch (e: Exception) {
                        failedUpdateIds.add(row.id)
                        Log.w("Inventory", "Pending update failed for ${row.id}", e)
                    }
                }

                val pendingDeletes = dao.getPendingDeletes(uid)
                val failedDeleteIds = mutableSetOf<Long>()
                for (row in pendingDeletes) {
                    try {
                        deleteIngredientUser(row.id)
                        dao.deleteById(row.id)
                    } catch (e: Exception) {
                        failedDeleteIds.add(row.id)
                        Log.w("Inventory", "Pending delete failed for ${row.id}", e)
                    }
                }

                val remote = getIngredientUsers()
                    .filter { isSameUser(it.userId, uid) && (it.quantity ?: 0.0) > BATCH_DONE_EPSILON }
                    .filterNot { (it.id ?: 0L) in failedDeleteIds || (it.id ?: 0L) in failedUpdateIds }
                if (remote.isNotEmpty()) {
                    dao.insertAll(remote.map { it.toEntity().copy(syncState = "synced") })
                }

                val remoteIds = remote.mapNotNull { it.id }.toSet()
                dao.deleteSyncedNotIn(uid, remoteIds)
            } catch (e: Exception) {
                Log.e("Inventory", "Refresh failed", e)
            }
        }
    }


    fun stageItem(
        ingredientId: Long?,
        qty: Double,
        unit: String,
        location: String,
        expiredDate: Long,
        userId: String? = null,
        ingredientUserPurchaseCost: Double? = null,
        durationDays: Int? = null
    ): String? {
        val resolvedId = ingredientId ?: return "Please select an ingredient."
        if (resolvedId == 0L) return "Please select an ingredient."

        if (!qty.isFinite() || qty <= BATCH_DONE_EPSILON)
            return "Quantity must be greater than 0."

        if (unit.isBlank())
            return "Unit is required."

        if (location.isBlank())
            return "Storage location is required."

        if (durationDays != null && (durationDays < 0 || durationDays > 3650))
            return "Duration must be between 0 and 3650 days."

        if (ingredientUserPurchaseCost != null &&
            (!ingredientUserPurchaseCost.isFinite() || ingredientUserPurchaseCost < 0.0)
        ) {
            return "Purchase cost must be a valid non-negative amount."
        }

        val cleanUnit = unit.trim()
        val cleanLocation = location.trim()

        val ingredientUserUnitPrice = ingredientUserPurchaseCost?.div(qty)
        if (ingredientUserUnitPrice != null && !ingredientUserUnitPrice.isFinite())
            return "Invalid unit price."

        val activeUid = currentUserId() ?: userId

        val newItem = IngredientUser(
            ingredientId = resolvedId,
            quantity = qty,
            quantityUnit = cleanUnit,
            locationStorage = cleanLocation,
            expiredDate = expiredDate,
            userId = activeUid,
            ingredientUserUnitPrice = ingredientUserUnitPrice,
            ingredientUserPriceUnit = if (ingredientUserUnitPrice != null) cleanUnit else null
        )

        _stagedItems.update { it + newItem }
        return null
    }


    fun removeStagedItem(item: IngredientUser) {
        _stagedItems.update { it - item }
    }

    fun saveAllToInventory() {
        val itemsToSave = _stagedItems.value
        val uid = currentUserId() ?: return
        if (itemsToSave.isEmpty()) return

        _stagedItems.value = emptyList()

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val scopedItems = itemsToSave
                    .filter { (it.quantity ?: 0.0) > BATCH_DONE_EPSILON }
                    .map { it.copy(userId = uid) }
                NotificationHelper.triggerImmediateCheck(getApplication())

                for (item in scopedItems) {
                    val tempId = dao.getMinLocalId()?.let { if (it >= 0L) -1L else it - 1L } ?: -1L
                    val draft = item.copy(id = tempId)

                    dao.insert(draft.toEntity().copy(syncState = "pending_create"))

                    if (isDeviceOnline(getApplication())) {
                        try {
                            val created = createIngredientUser(draft.copy(id = null))
                            val remoteId = created.id
                            if (remoteId != null) {
                                dao.replaceLocalWithRemote(tempId, created.toEntity().copy(syncState = "synced"))
                            }
                        } catch (e: Exception) {
                            Log.e("Inventory", "Offline batch queued for sync: $tempId", e)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e("Inventory", "Failed to save items", e)
            }
        }
    }

    fun createNewIngredient(
        name: String,
        category: String,
        weight: Double,
        unit: String,
        onError: (String) -> Unit = {},
        callback: (Ingredient) -> Unit
    ) {
        val cleanName = name.trim()
        if (cleanName.isBlank()) {
            onError("Ingredient name is required.")
            return
        }

        viewModelScope.launch(Dispatchers.IO) {
            val uid = currentUserId()
            if (uid.isNullOrBlank()) {
                withContext(Dispatchers.Main) { onError("Please sign in again.") }
                return@launch
            }

            val now = System.currentTimeMillis()
            val tempId = ingredientDao.getMinLocalId()?.let { if (it >= 0L) -1L else it - 1L } ?: -1L
            val localIngredient = Ingredient(
                ingredientId = tempId,
                ingredientName = cleanName,
                category = category.ifBlank { "Other" },
                weight = weight.takeIf { it.isFinite() && it > 0.0 },
                unit = unit.ifBlank { "g" },
                createAt = now,
                updateAt = now,
                isPublish = false,
                userId = uid
            )

            ingredientDao.insert(localIngredient.toEntity().copy(syncState = "pending_create"))

            if (isDeviceOnline(getApplication())) {
                try {
                    val created = createIngredient(localIngredient.copy(ingredientId = null))
                    val remoteId = created.ingredientId
                    if (remoteId != null) {
                        ingredientDao.replaceLocalWithRemote(
                            oldLocalId = tempId,
                            remote = created.toEntity().copy(syncState = "synced")
                        )
                        withContext(Dispatchers.Main) { callback(created) }
                        return@launch
                    }
                } catch (e: Exception) {
                    Log.w("Inventory", "Remote ingredient create queued offline: $tempId", e)
                }
            }

            withContext(Dispatchers.Main) { callback(localIngredient) }
        }
    }

    fun updateInventoryItem(id: Long, item: IngredientUser) {
        viewModelScope.launch(Dispatchers.IO) {
            val uid = currentUserId() ?: return@launch
            try {
                val cleanQty = normalizeQty(item.quantity ?: 0.0)
                if (cleanQty <= BATCH_DONE_EPSILON) {
                    deleteInventoryItem(id)
                    return@launch
                }

                val scopedItem = item.copy(id = id, quantity = cleanQty, userId = uid)

                if (id < 0L) {
                    dao.insert(scopedItem.toEntity().copy(syncState = "pending_create"))
                    return@launch
                }

                dao.insert(scopedItem.toEntity().copy(syncState = "pending_update"))

                if (isDeviceOnline(getApplication())) {
                    try {
                        updateIngredientUser(id, scopedItem)
                        dao.insert(scopedItem.toEntity().copy(syncState = "synced"))
                    } catch (e: Exception) {
                        Log.d("Inventory", "Offline/remote update queued: id=$id", e)
                    }
                }
                NotificationHelper.triggerImmediateCheck(getApplication())
            } catch (e: Exception) {
                Log.e("Inventory", "Failed to update item", e)
            }
        }
    }


    private suspend fun recordFoodConsumption(
        foodName: String,
        category: String,
        quantity: Double,
        unit: String
    ): Boolean {

        return try {

            supabase.postgrest.rpc(
                "log_consumption",
                buildJsonObject {
                    put("p_name", foodName)
                    put("p_category", category)
                    put("p_qty", quantity)
                    put("p_unit", unit)
                    put("p_batch", kotlinx.serialization.json.JsonNull)
                }
            )

            true

        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e

        } catch (e: Exception) {

            Log.e(
                "FoodLog",
                "Failed to record consumption for $foodName",
                e
            )

            false
        }
    }

    fun useInventoryAmount(
        item: IngredientUser,
        amountToUse: Double,
        usedUnit: String? = null,
        onResult: (message: String, success: Boolean) -> Unit = { _, _ -> }
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val uid = currentUserId()
                val itemId = item.id
                if (itemId == null) {
                    withContext(Dispatchers.Main) { onResult("This inventory item has no saved ID.", false) }
                    return@launch
                }

                val latestEntity = dao.getById(itemId)
                val baseItem = latestEntity?.toModel() ?: item
                val currentQuantity = baseItem.quantity ?: 0.0
                val batchUnit = baseItem.quantityUnit.orEmpty().ifBlank { "pcs" }
                val inputUnit = usedUnit?.takeIf { it.isNotBlank() } ?: batchUnit

                val catalogMatch = baseItem.ingredientId?.let { ingId ->
                    _allIngredients.value.find { it.ingredientId == ingId }
                        ?: ingredientDao.getById(ingId)?.toModel()
                }

                val deduction = UnitConversionHelper.deductWithInputUnit(
                    amountToUse = amountToUse,
                    usedUnit = inputUnit,
                    currentBatchQty = currentQuantity,
                    batchUnit = batchUnit,
                    unitWeight = catalogMatch?.weight,
                    unitWeightUnit = catalogMatch?.unit
                )

                if (deduction == null) {
                    withContext(Dispatchers.Main) {
                        onResult(
                            "Cannot convert $amountToUse $inputUnit to $batchUnit or amount exceeds available stock.",
                            false
                        )
                    }
                    return@launch
                }

                val (convertedUsed, rawRemaining) = deduction
                val remaining = normalizeQty(rawRemaining)
                val isFinished = remaining <= BATCH_DONE_EPSILON


                val foodLogName = catalogMatch?.ingredientName
                    ?.takeIf { it.isNotBlank() }

                val foodLogCategory = catalogMatch?.category
                    ?.takeIf { it.isNotBlank() }
                    ?: "Other"

                val foodLogQuantity = if (isFinished) {
                    currentQuantity
                } else {
                    currentQuantity - remaining
                }

                val foodLogUnit = batchUnit

                if (
                    foodLogName == null ||
                    !foodLogQuantity.isFinite() ||
                    foodLogQuantity <= 0.0 ||
                    foodLogUnit !in com.example.smartpantry.model.UNITS
                ) {
                    withContext(Dispatchers.Main) {
                        onResult("Invalid consumption information.", false)
                    }
                    return@launch
                }

                if (isFinished) {
                    if (itemId < 0L) {
                        dao.deleteById(itemId)
                        withContext(Dispatchers.Main) { onResult("Batch finished and removed.", true) }
                        return@launch
                    }

                    dao.updateSyncState(itemId, "pending_delete")
                    dao.insert(baseItem.copy(id = itemId, quantity = 0.0, userId = uid).toEntity().copy(syncState = "pending_delete"))

                    if (isDeviceOnline(getApplication())) {
                        try {

                            deleteIngredientUser(itemId)
                            dao.deleteById(itemId)

                            val foodLogSaved = recordFoodConsumption(
                                foodName = foodLogName,
                                category = foodLogCategory,
                                quantity = foodLogQuantity,
                                unit = foodLogUnit
                            )

                            withContext(Dispatchers.Main) {
                                onResult(
                                    if (foodLogSaved) {
                                        "Batch finished and recorded in Food Log."
                                    } else {
                                        "Batch removed, but Food Log recording failed."
                                    },
                                    foodLogSaved
                                )
                            }

                            NotificationHelper.triggerImmediateCheck(getApplication())
                            return@launch
                        } catch (e: Exception) {
                            Log.d("Inventory", "Offline finished-batch delete queued: id=$itemId", e)
                        }
                    }

                    withContext(Dispatchers.Main) { onResult("Batch finished locally. Will sync when online.", true) }
                    NotificationHelper.triggerImmediateCheck(getApplication())
                    return@launch
                }

                val updatedItem = baseItem.copy(id = itemId, quantity = remaining, userId = uid)

                if (itemId < 0L) {
                    dao.insert(updatedItem.toEntity().copy(syncState = "pending_create"))
                    withContext(Dispatchers.Main) { onResult("Used locally. Will sync when online.", true) }
                    return@launch
                }

                dao.insert(updatedItem.toEntity().copy(syncState = "pending_update"))

                if (isDeviceOnline(getApplication())) {
                    try {
                        updateIngredientUser(itemId, updatedItem)
                        dao.insert(updatedItem.toEntity().copy(syncState = "synced"))

                        val foodLogSaved = recordFoodConsumption(
                            foodName = foodLogName,
                            category = foodLogCategory,
                            quantity = foodLogQuantity,
                            unit = foodLogUnit
                        )

                        val usedLabel = if (!inputUnit.equals(batchUnit, ignoreCase = true)) {
                            "$amountToUse $inputUnit (${UnitConversionHelper.formatQuantity(convertedUsed)} $batchUnit)"
                        } else {
                            "$amountToUse $batchUnit"
                        }

                        withContext(Dispatchers.Main) {
                            onResult(
                                if (foodLogSaved) {
                                    "Used $usedLabel. Remaining: " +
                                            "${UnitConversionHelper.formatQuantity(remaining)} " +
                                            "$batchUnit. Recorded in Food Log."
                                } else {
                                    "Inventory updated, but Food Log recording failed."
                                },
                                foodLogSaved
                            )
                        }

                        NotificationHelper.triggerImmediateCheck(getApplication())
                        return@launch
                    } catch (e: Exception) {
                        Log.d("Inventory", "Offline/remote use update queued: id=$itemId", e)
                    }
                }

                withContext(Dispatchers.Main) {
                    onResult("Used locally. Will sync when online.", true)
                }
                NotificationHelper.triggerImmediateCheck(getApplication())
            } catch (e: Exception) {
                Log.e("Inventory", "Failed to use inventory amount", e)
                withContext(Dispatchers.Main) { onResult(com.example.smartpantry.core.userMessage(e), false) }
            }
        }
    }

    fun deleteInventoryItem(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            val uid = currentUserId()
            if (uid == null) {
                Log.w("Inventory", "deleteInventoryItem($id): skipped because uid is null")
                return@launch
            }
            try {
                val existing = dao.getById(id)
                if (existing == null) {
                    Log.w("Inventory", "deleteInventoryItem($id): row not found in Room")
                    return@launch
                }
                if (!existing.userId.isNullOrBlank() && !isSameUser(existing.userId, uid)) {
                    Log.w("Inventory", "deleteInventoryItem($id): userId mismatch (${existing.userId} != $uid)")
                    return@launch
                }

                if (id < 0L) {
                    dao.deleteById(id)
                    return@launch
                }

                dao.updateSyncState(id, "pending_delete")

                if (isDeviceOnline(getApplication())) {
                    try {
                        deleteIngredientUser(id)
                        dao.deleteById(id)
                    } catch (e: Exception) {
                        Log.e("Inventory", "Remote delete failed; kept pending_delete: id=$id", e)
                    }
                } else {
                    Log.d("Inventory", "Offline delete queued: id=$id")
                }
            } catch (e: Exception) {
                Log.e("Inventory", "Failed to delete item id=$id", e)
            }
        }
    }

    fun addOrMergeInventoryBatch(
        ingredientId: Long,
        quantity: Double,
        unit: String,
        location: String,
        expiredDate: Long,
        onResult: (message: String, success: Boolean) -> Unit
    ) {
        val uid = currentUserId()
        if (uid.isNullOrBlank()) { onResult("Please sign in again.", false); return }
        if (!quantity.isFinite() || quantity <= BATCH_DONE_EPSILON) { onResult("Enter an amount greater than 0.", false); return }

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val existingBatches = dao.getAllByUser(uid)
                    .filter { it.ingredientId == ingredientId && (it.quantity ?: 0.0) > BATCH_DONE_EPSILON }


                val matchingBatch = existingBatches.firstOrNull { batch ->
                    isSameCalendarDay(batch.expiredDate, expiredDate) &&
                            batch.locationStorage.equals(
                                location.trim(),
                                ignoreCase = true
                            ) &&
                            batch.quantityUnit.equals(
                                unit.trim(),
                                ignoreCase = true
                            ) &&
                            batch.syncState != "pending_delete" &&
                            batch.sourceShoppingItemId == null &&
                            isSamePurchasePrice(
                                firstPrice = batch.ingredientUserUnitPrice,
                                firstPriceUnit = batch.ingredientUserPriceUnit,
                                secondPrice = null,
                                secondPriceUnit = null
                            )
                }


                if (matchingBatch != null) {
                    val newQty = normalizeQty((matchingBatch.quantity ?: 0.0) + quantity)
                    val merged = matchingBatch.copy(quantity = newQty)

                    if (matchingBatch.id < 0L) {
                        dao.insert(merged.copy(syncState = "pending_create"))
                        withContext(Dispatchers.Main) { onResult("Combined locally. Will sync.", true) }
                        return@launch
                    }

                    dao.insert(merged.copy(syncState = "pending_update"))

                    if (isDeviceOnline(getApplication())) {
                        try {
                            updateIngredientUser(matchingBatch.id, merged.toModel())
                            dao.insert(merged.copy(syncState = "synced"))
                        } catch (e: Exception) {
                            Log.d("Inventory", "Offline merge queued", e)
                        }
                    }
                    NotificationHelper.triggerImmediateCheck(getApplication())
                    withContext(Dispatchers.Main) { onResult("Combined +$quantity $unit.", true) }
                } else {
                    val tempId = dao.getMinLocalId()?.let { if (it >= 0L) -1L else it - 1L } ?: -1L
                    val newItem = IngredientUser(
                        id = tempId,
                        ingredientId = ingredientId,
                        quantity = quantity,
                        quantityUnit = unit.trim(),
                        locationStorage = location.trim(),
                        expiredDate = expiredDate,
                        userId = uid,
                        ingredientUserUnitPrice = null,
                        ingredientUserPriceUnit = null
                    )


                    dao.insert(newItem.toEntity().copy(syncState = "pending_create"))

                    if (isDeviceOnline(getApplication())) {
                        try {
                            val created = createIngredientUser(newItem.copy(id = null))
                            val remoteId = created.id
                            if (remoteId != null) {
                                dao.replaceLocalWithRemote(tempId, created.toEntity().copy(syncState = "synced"))
                            }
                        } catch (e: Exception) {
                            Log.d("Inventory", "Offline add queued", e)
                        }
                    }

                    NotificationHelper.triggerImmediateCheck(getApplication())
                    withContext(Dispatchers.Main) { onResult("Added locally. Will sync when online.", true) }
                }
            } catch (e: Exception) {
                Log.e("Inventory", "Failed adding/merging stock", e)
                withContext(Dispatchers.Main) { onResult(com.example.smartpantry.core.userMessage(e), false) }
            }
        }
    }

    private fun isSameCalendarDay(ts1: Long, ts2: Long): Boolean {
        if (ts1 <= 0L && ts2 <= 0L) return true
        if (ts1 <= 0L || ts2 <= 0L) return false
        val c1 = Calendar.getInstance().apply { timeInMillis = ts1 }
        val c2 = Calendar.getInstance().apply { timeInMillis = ts2 }
        return c1.get(Calendar.YEAR) == c2.get(Calendar.YEAR) &&
                c1.get(Calendar.DAY_OF_YEAR) == c2.get(Calendar.DAY_OF_YEAR)
    }

    fun updateAndMergeInventoryBatch(
        batch: IngredientUser,
        newQuantity: Double,
        newUnit: String,
        newLocation: String,
        newExpiredDate: Long,
        onResult: (message: String, success: Boolean) -> Unit
    ) {
        val uid = currentUserId()
        if (uid.isNullOrBlank()) { onResult("Please sign in again.", false); return }
        val batchId = batch.id
        if (batchId == null) { onResult("Invalid pantry batch.", false); return }
        if (!newQuantity.isFinite() || newQuantity <= BATCH_DONE_EPSILON) { onResult("Enter an amount greater than 0.", false); return }

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val otherBatches = dao.getAllByUser(uid)
                    .filter { it.id != batchId && it.ingredientId == batch.ingredientId && (it.quantity ?: 0.0) > BATCH_DONE_EPSILON }


                val duplicateTarget = otherBatches.firstOrNull { other ->
                    isSameCalendarDay(other.expiredDate, newExpiredDate) &&
                            other.locationStorage.equals(
                                newLocation.trim(),
                                ignoreCase = true
                            ) &&
                            other.quantityUnit.equals(
                                newUnit.trim(),
                                ignoreCase = true
                            ) &&
                            other.syncState != "pending_delete" &&
                            other.sourceShoppingItemId == null &&
                            batch.sourceShoppingItemId == null &&
                            other.id > 0L &&
                            batchId > 0L &&
                            isSamePurchasePrice(
                                firstPrice = other.ingredientUserUnitPrice,
                                firstPriceUnit = other.ingredientUserPriceUnit,
                                secondPrice = batch.ingredientUserUnitPrice,
                                secondPriceUnit = batch.ingredientUserPriceUnit
                            )
                }


                if (duplicateTarget != null) {
                    val combinedQty = normalizeQty((duplicateTarget.quantity ?: 0.0) + newQuantity)
                    val merged = duplicateTarget.copy(quantity = combinedQty)

                    if (duplicateTarget.id < 0L) {
                        dao.insert(merged.copy(syncState = "pending_create"))
                        dao.deleteById(batchId)
                        withContext(Dispatchers.Main) { onResult("Merged locally.", true) }
                        return@launch
                    }

                    dao.insert(merged.copy(syncState = "pending_update"))
                    dao.updateSyncState(batchId, "pending_delete")

                    if (isDeviceOnline(getApplication())) {
                        try {
                            updateIngredientUser(duplicateTarget.id, merged.toModel())
                            deleteIngredientUser(batchId)
                            dao.insert(merged.copy(syncState = "synced"))
                            dao.deleteById(batchId)
                        } catch (e: Exception) {
                            Log.d("Inventory", "Offline merge queued", e)
                        }
                    }
                    NotificationHelper.triggerImmediateCheck(getApplication())
                    withContext(Dispatchers.Main) { onResult("Merged.", true) }
                } else {
                    val updated = batch.copy(
                        quantity = normalizeQty(newQuantity),
                        quantityUnit = newUnit.trim(),
                        locationStorage = newLocation.trim(),
                        expiredDate = newExpiredDate,
                        userId = uid
                    )

                    if (batchId < 0L) {
                        dao.insert(updated.toEntity().copy(syncState = "pending_create"))
                        withContext(Dispatchers.Main) { onResult("Updated locally.", true) }
                        return@launch
                    }

                    dao.insert(updated.toEntity().copy(syncState = "pending_update"))

                    if (isDeviceOnline(getApplication())) {
                        try {
                            updateIngredientUser(batchId, updated)
                            dao.insert(updated.toEntity().copy(syncState = "synced"))
                        } catch (e: Exception) {
                            Log.d("Inventory", "Offline update queued", e)
                        }
                    }

                    NotificationHelper.triggerImmediateCheck(getApplication())
                    withContext(Dispatchers.Main) { onResult("Batch updated locally.", true) }
                }
            } catch (e: Exception) {
                Log.e("Inventory", "Failed updating batch", e)
                withContext(Dispatchers.Main) { onResult(com.example.smartpantry.core.userMessage(e), false) }
            }
        }
    }
}
private fun validateExpiryDaysFromMillis(expiredDate: Long): String? {
    if (expiredDate <= 0L) return null
    val startOfToday = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val diffDays = TimeUnit.MILLISECONDS.toDays(expiredDate - startOfToday)
    return when {
        diffDays < 0L -> "Expiry duration cannot be less than 0 days (< 0)."
        diffDays > 3650L -> "Expiry duration cannot be greater than 3650 days (> 3650)."
        else -> null
    }
}
private fun isDeviceOnline(context: android.content.Context): Boolean {
    val cm = context.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager ?: return true
    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false
    return caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}
