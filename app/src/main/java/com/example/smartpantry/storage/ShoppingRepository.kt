package com.example.smartpantry.storage

import android.content.Context
import com.example.smartpantry.storage.remote.supabase
import com.example.smartpantry.storage.remote.ShoppingRemoteDataSource
import com.example.smartpantry.model.RemoteShoppingItem
import com.example.smartpantry.model.ShoppingPending
import com.example.smartpantry.storage.local.ShoppingLocalDataSource
import com.example.smartpantry.storage.local.AppDatabase
import com.example.smartpantry.storage.local.toModel
import com.example.smartpantry.storage.local.toEntity
import kotlinx.coroutines.CancellationException
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.map
import com.example.smartpantry.model.Ingredient
import io.github.jan.supabase.auth.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.smartpantry.core.FeedbackFailure
import com.example.smartpantry.core.feedbackFailure
import com.example.smartpantry.core.isConnectionFailure
import com.example.smartpantry.core.isDeviceOffline
import com.example.smartpantry.model.IngredientUser
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*
import java.util.UUID

/** Coordinates offline edits and sync. Disk state and Supabase requests have separate owners. */
internal class ShoppingRepository(
    context: Context,
    private val account: () -> String = { supabase.auth.currentUserOrNull()?.id ?: error("Sign in to use your shopping list.") },
    private val networkAvailable: (() -> Boolean)? = null
) {
    private val app = context.applicationContext
    private val owner = userId()
    private val cacheStore = ShoppingLocalDataSource(app, owner)
    private val ingredientDao by lazy { AppDatabase.get(app).ingredientDao() }

    val ingredientChoices by lazy {
        ingredientDao.observeForUser(owner).map { rows ->
            checkOwner()
            rows.filter { it.ingredientId > 0L || it.userId == owner }.map { it.toModel() }
        }
    }

    private val batchDao by lazy { AppDatabase.get(app).ingredientUserDao() }

    val shoppingBatches by lazy {
        batchDao.observeByUser(owner).map { rows ->
            rows.filter { it.sourceShoppingItemId != null }.map {
                val source = requireNotNull(it.sourceShoppingItemId)
                ShoppingBatchStatus(cacheStore.resolvedId(source), it.id < 0, it.syncState == "shopping_sync_failed")
            }
        }
    }

    private val remote = ShoppingRemoteDataSource(owner, ::checkOwner)
    companion object {
        private val mutex = Mutex()
        private val transferQueueMutex = Mutex()
    }
    var syncStatus: String? = null
        private set
    var feedbackIssue: FeedbackFailure? = null
        private set
    var offline: Boolean = false
        private set
    val pendingCount: Int get() = cacheStore.pending().size
    val hasCache: Boolean get() = cacheStore.hasCache
    val hasPantryCache: Boolean get() = cacheStore.hasPantryCache
    val pantryUpdatedAt: Long get() = cacheStore.pantryUpdatedAt
    fun reviewDecision(id: Long): String? = cacheStore.reviewDecision(id)
    fun rememberReview(id: Long, fingerprint: String) {
        checkOwner()
        cacheStore.rememberReview(id, fingerprint)
    }
    fun beginRefresh() { checkOwner(); offline = false; feedbackIssue = null }
    private fun connected(): Boolean = networkAvailable?.invoke() ?: try {
        val manager=app.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        manager.getNetworkCapabilities(manager.activeNetwork)?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)==true
    } catch(_: SecurityException) { true }
    private fun deviceOffline(): Boolean = networkAvailable?.let { !it() } ?: isDeviceOffline(app)
    private fun checkOwner() { check(userId() == owner) { "Please reopen the shopping list after switching accounts." } }
    private suspend fun upgradeLegacyCache() {
        val result = remote.rpc("legacy_map")["map"] as? JsonObject
            ?: error("Ingredient mapping is unavailable. Retry after the database migration.")
        checkOwner()
        cacheStore.upgradeLegacyCache(result)
    }
    private fun commit(rows: List<RemoteShoppingItem>, queue: List<ShoppingPending>, resolved: Pair<Long,Long>? = null, localCatalog: List<RemoteShoppingItem>? = null) {
        cacheStore.commit(rows, queue, resolved, localCatalog)
        if (queue.isEmpty()) updateSyncNotification(false)
    }
    private suspend inline fun <reified T> read(key: String, fallback: T, cacheOnly: Boolean, crossinline fetch: suspend () -> T): T = withContext(Dispatchers.IO) {
        checkOwner()
        if(!cacheOnly && !connected())offline=true
        if(cacheOnly || offline) return@withContext cacheStore.cached(key,fallback)
        try { fetch().also { checkOwner();cacheStore.store(key,it) } }
        catch(e: Exception) { if(!isConnectionFailure(e)) throw e; offline=true; feedbackIssue=feedbackFailure(e, deviceOffline()); cacheStore.cached(key,fallback) }
    }

    private fun userId() = account()
    suspend fun items(cacheOnly: Boolean = false): List<RemoteShoppingItem> = withContext(Dispatchers.IO) {
        checkOwner()
        if(!cacheOnly && !connected())offline=true
        if(cacheOnly || offline) return@withContext cacheStore.cached("items",emptyList())
        mutex.withLock {
            try {
                var rows = remote.items()
                cacheStore.pending().forEach { op -> rows=rows.filterNot{it.id==op.item.id} + if(op.action=="save") listOf(op.item) else emptyList() }
                checkOwner();cacheStore.store("items",rows.sortedBy{it.id}); rows.sortedBy{it.id}
            } catch(e: Exception) { if(!isConnectionFailure(e))throw e;offline=true;feedbackIssue=feedbackFailure(e, deviceOffline());cacheStore.cached("items",emptyList()) }
        }
    }
    suspend fun localIngredients(): List<RemoteShoppingItem> = withContext(Dispatchers.IO) {
        checkOwner()
        val local=cacheStore.cached<List<RemoteShoppingItem>>("local_catalog",emptyList())
        val mappings=cacheStore.legacyMappings()
        val legacy=cacheStore.legacyNames().map{(id,row)->RemoteShoppingItem(0,mappings[id],if(mappings[id]==null)id else null,1.0,1.0,"",photoPath=row["image_path"]?.jsonPrimitive?.contentOrNull,displayName=row["name"]?.jsonPrimitive?.contentOrNull)}
        (local+legacy).distinctBy{Triple(it.ingredientId,it.legacyCustomIngredientId,it.displayName)}
    }
    suspend fun catalog(cacheOnly: Boolean = false): List<Ingredient> = read("catalog", emptyList(), cacheOnly) { remote.catalog() }
    suspend fun pantry(cacheOnly: Boolean = false): List<IngredientUser> = read("pantry", emptyList(), cacheOnly) { remote.pantry() }
    suspend fun storedIds(cacheOnly: Boolean = false): Set<Long> = read("stored", emptySet(), cacheOnly) { remote.storedIds() }

    /** New offline rows keep a stable negative ID until the server acknowledges them. */
    suspend fun save(item: RemoteShoppingItem, name: String, requestId: String): RemoteShoppingItem = withContext(Dispatchers.IO) {
        checkOwner()
        mutex.withLock {
            if (item.id != 0L) checkNoPendingTransfer(item.id)
            val queue=cacheStore.pending()
            val existing=queue.firstOrNull{it.item.id==item.id && item.id!=0L}
            val localId = if (item.id == 0L) {
                cacheStore.nextLocalItemId(cacheStore.cached("items", emptyList()), queue)
            } else item.id
            val local=item.copy(id=localId,displayName=name)
            // Persist before trying the network: process death cannot lose an accepted edit.
            val ingredientCreatedAt = local.ingredientId?.takeIf { it < 0L }?.let { id ->
                existing?.ingredientCreatedAt?.takeIf { existing.item.ingredientId == id && existing.name == name }
                    ?: ingredientDao.getById(id)?.takeIf {
                        it.userId == owner && it.ingredientName.trim().equals(name.trim(), true)
                    }?.createAt
            }
            val op = ShoppingPending("save", local, name, existing?.requestId ?: requestId, ingredientCreatedAt)
            val localCatalogue=cacheStore.cached<List<RemoteShoppingItem>>("local_catalog",emptyList())
            val catalogue=if(item.ingredientId==null && item.legacyCustomIngredientId==null)
                localCatalogue.filterNot{it.displayName?.trim().equals(name.trim(),true)}+local.copy(id=0,isPurchased=false)
            else localCatalogue
            commit(cacheStore.cached<List<RemoteShoppingItem>>("items",emptyList()).filterNot{it.id==localId}+local,
                queue.filterNot{it.item.id==localId}+op,localCatalog=catalogue)
            try { flushLocked() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch(e: Exception) { if(!isConnectionFailure(e))throw e;offline=true }
            val resolved=cacheStore.resolvedId(localId)
            cacheStore.cached<List<RemoteShoppingItem>>("items",emptyList()).firstOrNull { it.id==localId }
                ?: cacheStore.cached<List<RemoteShoppingItem>>("items",emptyList()).first { it.id==resolved }
        }
    }
    suspend fun syncPending(force: Boolean = false) = withContext(Dispatchers.IO) {
        checkOwner(); mutex.withLock { flushLocked(force=force) }
    }
    private fun updateSyncNotification(hasPending: Boolean) {
        runCatching { com.example.smartpantry.storage.NotificationRepository(app, owner).updateShoppingIssue(hasPending) }
    }
    private suspend fun flushLocked(onlyId: Long? = null, force: Boolean = false) {
        feedbackIssue = null
        if(!force && !connected()) { feedbackIssue=if(deviceOffline()) FeedbackFailure.OFFLINE else FeedbackFailure.CONNECTION;offline=true;syncStatus="Offline. Your changes are saved on this device.";updateSyncNotification(pendingCount > 0);return }
        try { upgradeLegacyCache() }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { feedbackIssue = feedbackFailure(e, deviceOffline()); updateSyncNotification(pendingCount > 0); throw e }
        val attempted=mutableSetOf<Long>()
        val failed=mutableListOf<String>()
        var synced=0
        while(true) {
            checkOwner()
            val op=cacheStore.pending().firstOrNull{it.item.id !in attempted && (onlyId==null || it.item.id==onlyId)} ?: break
            attempted+=op.item.id
            try {
                var row=op.item
                val localIngredientId = row.ingredientId?.takeIf { it < 0L && (op.action == "save" || row.id < 0L) }
                if (localIngredientId != null) {
                    val pendingIngredient = ingredientDao.getById(localIngredientId)
                    if (pendingIngredient != null && pendingIngredient.userId == owner &&
                        pendingIngredient.ingredientName.trim().equals(op.name.trim(), true) &&
                        (op.ingredientCreatedAt == null || pendingIngredient.createAt == op.ingredientCreatedAt)
                    ) {
                        continue
                    }
                    val candidates = ingredientDao.getAllForUser(owner).filter {
                        it.ingredientId > 0L && it.userId == owner &&
                            it.ingredientName.trim().equals(op.name.trim(), true)
                    }
                    val serverIngredient = candidates.singleOrNull { it.createAt == op.ingredientCreatedAt }
                        ?: candidates.singleOrNull().takeIf { op.ingredientCreatedAt == null }
                        ?: error("Couldn’t identify the synced ingredient. Reopen this shopping item and select the ingredient again.")
                    row = row.copy(ingredientId = serverIngredient.ingredientId)
                }
                require(row.legacyCustomIngredientId==null) { "This saved ingredient has not been mapped yet. Your item is kept on this device; reconnect after the database migration." }
                val photo = if (op.action == "remove") null else uploadPhoto(row.photoPath)
                val saved = if (op.action == "save") {
                    remote.save(row.copy(id = row.id.coerceAtLeast(0L), photoPath = photo), op.name, op.requestId)
                        .also { row = it }
                } else {
                    // An interrupted upload can already have created this row.
                    if (row.id < 0L) row = remote.save(row.copy(id = 0L), op.name, op.requestId)
                    remote.remove(row.id)
                    null
                }
                val rows=cacheStore.cached<List<RemoteShoppingItem>>("items",emptyList()).filterNot{it.id==op.item.id || it.id==row.id} + listOfNotNull(saved)
                val localCatalogue=cacheStore.cached<List<RemoteShoppingItem>>("local_catalog",emptyList()).map { entry ->
                    if(entry.displayName?.trim().equals(op.name.trim(),true)) row.copy(id=0,displayName=op.name,photoPath=photo,isPurchased=false) else entry
                }
                commit(rows,cacheStore.pending().filterNot{it.item.id==op.item.id},op.item.id to row.id,localCatalogue)
                offline=false
                synced++
            } catch(e: kotlinx.coroutines.CancellationException) { throw e }
            catch(e: Exception) {
                android.util.Log.e("ShoppingSync","Sync failed for ${op.name}",e)
                val issue = feedbackFailure(e, deviceOffline())
                if (feedbackIssue == null || feedbackIssue == FeedbackFailure.OTHER) feedbackIssue = issue
                val reason=com.example.smartpantry.core.userMessage(e)
                failed+="${op.name}: $reason"
                if(isConnectionFailure(e)) { offline=true;break }
            }
        }
        syncStatus=when {
            failed.isNotEmpty() -> "$synced synced · ${pendingCount} still pending. " + failed.take(3).joinToString("\n")
            pendingCount==0 -> if(synced>0) "$synced change(s) synced successfully." else "Your shopping list is up to date."
            else -> "$synced synced · $pendingCount other change(s) still pending."
        }
        updateSyncNotification(pendingCount > 0)
        if(onlyId!=null && failed.isNotEmpty())throw IllegalStateException(syncStatus)
    }
    suspend fun prepareTransfer(id: Long): Ingredient = withContext(Dispatchers.IO) {
        checkOwner()
        val row = findCachedItem(id)
        val ingredientId = row.ingredientId ?: error("Select an ingredient for this shopping item first.")
        ingredientDao.getById(ingredientId)?.toModel()?.takeIf {
            it.userId == owner || (ingredientId > 0 && (it.userId == null || it.isPublish == true))
        } ?: cacheStore.cached<List<Ingredient>>("catalog", emptyList())
            .firstOrNull { it.ingredientId == ingredientId }
            ?: error("This ingredient isn’t saved on this device. Refresh Shopping List and try again.")
    }

    private fun findCachedItem(id: Long): RemoteShoppingItem {
        val resolved = cacheStore.resolvedId(id)
        val rows = cacheStore.cached<List<RemoteShoppingItem>>("items", emptyList())
        val row = (rows.firstOrNull { it.id == id } ?: rows.firstOrNull { it.id == resolved })
            ?: error("This shopping item is no longer available. Refresh your list.")
        require(row.isPurchased) { "Mark this item Purchased before adding it to Pantry." }
        return row
    }

    suspend fun saveLocalTransfer(
        id: Long,
        quantity: Double,
        unit: String,
        location: String,
        expiryMillis: Long,
        totalCost: Double?
    ) = withContext(Dispatchers.IO) {
        checkOwner()
        transferQueueMutex.withLock {
            val item = findCachedItem(id)
            val price = totalCost?.div(quantity)
            require(quantity in 0.0001..999.0 && price?.isFinite() != false) {
                "Enter a quantity greater than zero and no more than 999, and a valid cost."
            }
            val sourceId = item.id
            if (sourceId in cacheStore.cached<Set<Long>>("stored", emptySet())) return@withLock
            if (batchDao.getPendingShoppingTransfers(owner).any {
                it.sourceShoppingItemId?.let(cacheStore::resolvedId) == cacheStore.resolvedId(sourceId)
            }) return@withLock
            val batch = IngredientUser(
                quantity = quantity, quantityUnit = unit, locationStorage = location,
                expiredDate = expiryMillis, userId = owner, ingredientId = item.ingredientId,
                sourceShoppingItemId = sourceId, batchName = item.displayName,
                ingredientUserUnitPrice = price, ingredientUserPriceUnit = unit.takeIf { price != null }
            )
            // Only one Room transaction creates the visible batch and its pending sync record.
            batchDao.queueShoppingTransfer(batch.toEntity())
        }
    }

    suspend fun syncTransfers() = withContext(Dispatchers.IO) {
        checkOwner()
        if (!connected()) return@withContext
        mutex.withLock {
            for (batch in batchDao.getPendingShoppingTransfers(owner)) {
                val source = batch.sourceShoppingItemId ?: continue
                try {
                    val resolved = cacheStore.resolvedId(source)
                    val queue = cacheStore.pending()
                    if (queue.any { it.item.id == source || it.item.id == resolved }) {
                        flushLocked(onlyId = queue.first { it.item.id == source || it.item.id == resolved }.item.id, force = true)
                    }
                    val serverId = cacheStore.resolvedId(source)
                    if (serverId <= 0 || cacheStore.pending().any { it.item.id == source || it.item.id == serverId }) continue
                    if (source != serverId) {
                        transferQueueMutex.withLock { batchDao.updateShoppingSource(batch.id, owner, serverId) }
                    }
                    val expiry = Instant.ofEpochMilli(batch.expiredDate).atZone(ZoneId.systemDefault()).toLocalDate()
                    val quantity = requireNotNull(batch.quantity)
                    val result = remote.transferBatch(buildJsonObject {
                        put("id", serverId)
                        put("quantity", quantity)
                        put("unit", batch.quantityUnit)
                        put("location", batch.locationStorage)
                        put("expiry_date", expiry.toString())
                        put("total_cost", batch.ingredientUserUnitPrice?.times(quantity)?.let(::JsonPrimitive) ?: JsonNull)
                    })
                    checkOwner()
                    check(result.id != null && result.sourceShoppingItemId == serverId)
                    transferQueueMutex.withLock {
                        batchDao.replaceLocalWithRemote(batch.id, result.toEntity())
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    android.util.Log.w("ShoppingSync", "Pantry batch sync failed", e)
                    if (isConnectionFailure(e)) break
                    batchDao.updateSyncState(batch.id, "shopping_sync_failed")
                }
            }
        }
    }

    private suspend fun checkNoPendingTransfer(id: Long) {
        val resolved = cacheStore.resolvedId(id)
        check(batchDao.getPendingShoppingTransfers(owner).none {
            it.sourceShoppingItemId?.let(cacheStore::resolvedId) == resolved
        }) { "Sync this pantry batch before changing the shopping item." }
    }

    private suspend fun uploadPhoto(path: String?): String? = remote.uploadPhoto(
        app, path, cacheStore.cached<List<Ingredient>>("catalog", emptyList()).mapNotNull { it.image }.toSet()
    )
    suspend fun remove(id: Long) = withContext(Dispatchers.IO) {
        checkOwner(); mutex.withLock {
        checkNoPendingTransfer(id)
        val rows=cacheStore.cached<List<RemoteShoppingItem>>("items",emptyList())
        val row=rows.firstOrNull{it.id==id} ?: return@withLock
        val queue=cacheStore.pending();val existing=queue.firstOrNull{it.item.id==id}
        val op = ShoppingPending("remove", row, row.displayName.orEmpty(),
            existing?.requestId ?: UUID.randomUUID().toString(), existing?.ingredientCreatedAt)
        commit(rows.filterNot{it.id==id},queue.filterNot{it.item.id==id}+op)
        try { flushLocked() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch(e: Exception) { if(!isConnectionFailure(e))throw e;offline=true }
    }
    }
}
internal data class ShoppingBatchStatus(val itemId: Long, val pending: Boolean, val failed: Boolean)
