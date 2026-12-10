package com.example.smartpantry.Screen.Shopping



import com.example.smartpantry.core.userMessage
import com.example.smartpantry.core.FeedbackFailure
import com.example.smartpantry.core.feedbackFailure
import com.example.smartpantry.core.isDeviceOffline
import com.example.smartpantry.ui.theme.FeedbackBanner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import com.example.smartpantry.R
import com.example.smartpantry.Screen.CommunityScreen.SmartPantrySectionHeader
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import com.example.smartpantry.Screen.InventoryUI.PantryAddBatchSheet
import com.example.smartpantry.model.Ingredient
import com.example.smartpantry.storage.remote.supabase
import io.github.jan.supabase.auth.auth
import com.example.smartpantry.model.RemoteShoppingItem
import com.example.smartpantry.storage.ShoppingRepository
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class ShoppingPage { LIST, REVIEW }

private val shopShape = RoundedCornerShape(20.dp)

private val catalogImages = mapOf(
    96L to R.drawable.home_eggs,
    9L to R.drawable.home_tomatoes,
    86L to R.drawable.ingredient_milk,
    100L to R.drawable.ingredient_rice,
    42L to R.drawable.ingredient_orange,
    13L to R.drawable.ingredient_onion
)

// Names provide stable fallbacks even when catalogue IDs change or remote URLs fail.
private fun ingredientImage(name: String, id: Long?): Int? = when(name.trim().lowercase(Locale.ROOT)) {
    "milk", "fresh milk", "whole milk", "full cream milk", "low fat milk" -> R.drawable.ingredient_milk
    "onion", "onions", "red onion", "yellow onion" -> R.drawable.ingredient_onion
    "egg", "eggs" -> R.drawable.home_eggs
    "tomato", "tomatoes" -> R.drawable.home_tomatoes
    "rice", "white rice" -> R.drawable.ingredient_rice
    "orange", "oranges" -> R.drawable.ingredient_orange
    else -> catalogImages[id]
}

private fun normalizedUnit(unit: String?): String? = when (unit?.trim()?.lowercase(Locale.ROOT)) {
    "piece", "pieces", "pc", "pcs" -> "pcs"
    "ml" -> "mL"
    "l" -> "L"
    "bags" -> "bag"
    "cartons" -> "carton"
    else -> unit?.trim()?.lowercase(Locale.ROOT)
}


@RequiresApi(Build.VERSION_CODES.O)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShoppingListScreen(
    onBack: () -> Unit,
    onInventoryChanged: () -> Unit = {},
    onCreateIngredient: (String) -> Unit,
    ingredientPickerReturned: Boolean = false,
    onIngredientPickerReopened: () -> Unit = {}
) {
    val context = LocalContext.current
    val repository = remember(context) { ShoppingRepository(context) }
    var storedIds by remember { mutableStateOf(emptySet<Long>()) }
    val localShoppingBatches by repository.shoppingBatches.collectAsState(initial = emptyList())
    val batchStatusByItem = localShoppingBatches.associateBy { it.itemId }
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf(emptyList<ListItem>()) }
    var catalog by remember { mutableStateOf(emptyList<ListItem>()) }
    val localIngredients by repository.ingredientChoices.collectAsState(initial = emptyList())
    val pickerCatalog = remember(catalog, localIngredients) {
        val local = localIngredients.mapNotNull { ingredient ->
            val id = ingredient.ingredientId ?: return@mapNotNull null
            ListItem(
                id = 0, name = ingredient.ingredientName, quantity = 1.0,
                unit = normalizedUnit(ingredient.unit).orEmpty(),
                ingredientId = id, imageRes = ingredientImage(ingredient.ingredientName, id),
                photoUri = ingredient.localImagePath?.takeIf { java.io.File(it).exists() } ?: ingredient.image
            )
        }
        val localIds = local.mapNotNull { it.ingredientId }.toSet()
        val cached = catalog.filterNot { row ->
            row.ingredientId in localIds || (row.ingredientId == null && local.any { it.name.equals(row.name, true) })
        }
        (local + cached).sortedBy { it.name.lowercase(Locale.ROOT) }
    }
    var batches by remember { mutableStateOf(emptyList<PantryBatch>()) }
    var offline by remember { mutableStateOf(false) }
    var issue by remember { mutableStateOf<FeedbackFailure?>(null) }
    var issueTitle by remember { mutableStateOf<String?>(null) }
    var updated by remember { mutableStateOf(false) }
    var pendingCount by remember { mutableStateOf(0) }
    var pantryReadFailed by remember { mutableStateOf(false) }
    var pantryKnown by remember { mutableStateOf(false) }
    var reviewVersion by remember { mutableIntStateOf(0) }
    var ready by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    fun mutate(
        actionFailure: String? = "Couldn’t update your shopping list",
        showSuccess: Boolean = false,
        block: suspend () -> Unit
    ) {
        if (busy) return
        busy = true
        message = null
        issue = null
        issueTitle = null
        updated = false
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("ShoppingList", "Supabase operation failed", e)
                val failure = feedbackFailure(e, isDeviceOffline(context))
                issue = if (failure == FeedbackFailure.OTHER) repository.feedbackIssue ?: failure else failure
                issueTitle = actionFailure
                message = if (issue == FeedbackFailure.OTHER) userMessage(e)
                    else issue?.title("Couldn’t save item", "Shopping is unavailable")
            } finally {
                offline = repository.offline
                pendingCount = repository.pendingCount
                issue = issue ?: repository.feedbackIssue
                updated = showSuccess && issue == null && !offline && pendingCount == 0
                busy = false
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    suspend fun load(cacheOnly: Boolean = false, forceSync: Boolean = false) {
        if(!cacheOnly) pantryReadFailed=false
        try {
            if(!cacheOnly) { repository.beginRefresh(); repository.syncPending(force=forceSync) }
            val ingredients = (repository.catalog(cacheOnly) + localIngredients).associateBy { it.ingredientId }
            val system = ingredients.values.mapNotNull { ingredient ->
                val id = ingredient.ingredientId ?: return@mapNotNull null
                val unit = normalizedUnit(ingredient.unit)
                ListItem(0, ingredient.ingredientName, 1.0, unit.orEmpty(),
                    imageRes = ingredientImage(ingredient.ingredientName,id), ingredientId = id, photoUri=ingredient.localImagePath?.takeIf { java.io.File(it).exists() } ?: ingredient.image?.takeIf { it.isNotBlank() })
            }
            val localCustom=repository.localIngredients().map { row -> ListItem(0,row.displayName.orEmpty(),1.0,row.unit,
                ingredientId=row.ingredientId,legacyCustomIngredientId=row.legacyCustomIngredientId,
                imageRes=ingredientImage(row.displayName.orEmpty(),row.ingredientId)) }
            val bySystemId = system.associateBy { it.ingredientId }
            val remoteItems = repository.items(cacheOnly).map { row ->
                val entry = bySystemId[row.ingredientId]
                (entry ?: ListItem(0, "Unavailable ingredient", 1.0, row.unit)).copy(
                    id = row.id, name=row.displayName ?: entry?.name ?: "Unavailable ingredient", quantity = row.purchaseQuantity, unit = row.unit,
                    purchased = row.isPurchased, ingredientId = row.ingredientId, legacyCustomIngredientId=row.legacyCustomIngredientId,
                    plannedQuantity = row.plannedQuantity,
                    unitPrice=row.unitPrice,handled=row.reviewHandled,photoUri=entry?.photoUri,
                    imageRes=ingredientImage(row.displayName ?: entry?.name.orEmpty(),row.ingredientId)
                )
            }
            catalog = system.sortedWith(compareBy({ it.ingredientId !in catalogImages.keys }, { it.name })) +
                    remoteItems.filter { row -> system.none { it.name.trim().equals(row.name.trim(),true) } }.distinctBy { it.name.trim().lowercase() }.map { it.copy(id=0) }
            catalog=(catalog+localCustom.filter { local -> catalog.none{it.name.trim().equals(local.name.trim(),true)} }).sortedBy{it.name.lowercase()}
            // Read everything first. Never publish an empty interim stock snapshot.
            val nextStored = repository.storedIds(cacheOnly)
            val nextBatches = repository.pantry(cacheOnly).mapNotNull { row ->
                val id = row.ingredientId ?: return@mapNotNull null
                val quantity = row.quantity?.takeIf { it.isFinite() && it > 0 } ?: return@mapNotNull null
                val unit = normalizedUnit(row.quantityUnit) ?: return@mapNotNull null
                val expiry = Instant.ofEpochMilli(row.expiredDate)
                    .atZone(ZoneId.of("Asia/Kuala_Lumpur")).toLocalDate()
                PantryBatch(bySystemId[id]?.name ?: "Ingredient #$id", quantity, unit, expiry,
                    batchId=row.id ?: 0L, ingredientId=id)
            }
            items = remoteItems
            storedIds = nextStored
            batches = nextBatches
            pantryKnown = repository.hasPantryCache
            offline = repository.offline
            pendingCount = repository.pendingCount
            ready = true
            reviewVersion++
        } catch(t: Exception) {
            if(!cacheOnly && t !is CancellationException) pantryReadFailed=true
            throw t
        }
    }

    LaunchedEffect(repository) { mutate(actionFailure = null) { if(repository.hasCache)load(true);load() } }
    LaunchedEffect(updated) {
        if (updated) { delay(3000); updated = false }
    }
    fun refreshShopping() {
        if (busy) return
        refreshing = true
        mutate(actionFailure = null, showSuccess = true) {
            try { load(forceSync = true) } finally { refreshing = false }
        }
    }
    val lifecycleOwner=LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner,repository) {
        val observer=LifecycleEventObserver { _,event -> if(event==Lifecycle.Event.ON_RESUME && ready && !busy) mutate(actionFailure = null) { load() } }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // Reconcile when the connection returns while this screen stays open.
    LaunchedEffect(offline,pendingCount) {
        if(offline || pendingCount>0) while(true) { delay(20000); if(!busy)mutate(actionFailure = null) { load() } }
    }

    var page by rememberSaveable { mutableStateOf(ShoppingPage.LIST) }
    val itemSaver = Saver<ListItem?, String>(save={Json.encodeToString(it)},restore={Json.decodeFromString<ListItem?>(it)})
    var editingItem by rememberSaveable(stateSaver=itemSaver) { mutableStateOf<ListItem?>(null) }
    var batchTransferItem by remember { mutableStateOf<ListItem?>(null) }
    var batchTransferIngredient by remember { mutableStateOf<Ingredient?>(null) }
    var transferError by remember { mutableStateOf<String?>(null) }
    var batchBusy by remember { mutableStateOf(false) }
    var batchStatusMessage by remember { mutableStateOf<String?>(null) }
    var batchStatusIsError by remember { mutableStateOf(false) }
    LaunchedEffect(batchStatusMessage) {
        if (batchStatusMessage != null) {
            delay(3500)
            batchStatusMessage = null
        }
    }

    val visibleItems = items.map { item ->
        val ingredient = pickerCatalog.firstOrNull { it.ingredientId == item.ingredientId && it.ingredientId != null }
        if (ingredient == null) item else item.copy(photoUri = ingredient.photoUri, imageRes = ingredient.imageRes)
    }
    val toBuy = visibleItems.filterNot { it.purchased }
    val purchased = visibleItems.filter { it.purchased }

    val suggestions = buildReviewSuggestions(toBuy, batches)
    val reviewedIds = remember(suggestions,reviewVersion) {
        suggestions.filter { repository.reviewDecision(it.item.id)==it.fingerprint }.map { it.item.id }.toSet()
    }
    val reviewCount = suggestions.count { it.needsReview && it.item.id !in reviewedIds }

    fun goBack() {
        page = when (page) {
            ShoppingPage.LIST -> {
                onBack()
                ShoppingPage.LIST
            }
            ShoppingPage.REVIEW -> ShoppingPage.LIST
        }
    }

    suspend fun saveItem(item: ListItem) {
        val photo = item.photoUri
        val saved = repository.save(RemoteShoppingItem(
            item.id,item.ingredientId,item.legacyCustomIngredientId,item.plannedQuantity,
            item.quantity,item.unit,item.purchased,item.unitPrice,null,item.handled
        ),item.name,item.requestId)
        val updated=item.copy(id=saved.id,ingredientId=saved.ingredientId,legacyCustomIngredientId=saved.legacyCustomIngredientId,
            name=saved.displayName ?: item.name,quantity=saved.purchaseQuantity,plannedQuantity=saved.plannedQuantity,
            unit=saved.unit,purchased=saved.isPurchased,unitPrice=saved.unitPrice,handled=saved.reviewHandled,
            photoUri=pickerCatalog.firstOrNull { it.ingredientId == saved.ingredientId && it.ingredientId != null }?.photoUri ?: photo)
        items=(items.filterNot{it.id==item.id || it.id==updated.id}+updated).sortedBy{it.id}
        offline=repository.offline;pendingCount=repository.pendingCount
        // New private ingredients are immediately searchable next time.
        if(catalog.none{it.ingredientId==saved.ingredientId && saved.ingredientId!=null}) { catalog=catalog+updated.copy(id=0);if(saved.id>0)onInventoryChanged() }
        load(true)
    }

    fun removeItem(item: ListItem, after: () -> Unit = {}) = mutate {
        repository.remove(item.id)
        items = items.filterNot { it.id == item.id }
        after()
    }

    // LIST 的返回由 SmartPantryApp 处理，子页面则先回到上一层。
    BackHandler { if(!busy)goBack() }

    val title = when (page) {
        ShoppingPage.LIST -> "Shopping list"
        ShoppingPage.REVIEW -> "Purchase Review"
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            SmartPantrySectionHeader(title=title,showBack=true,onBack={if(!busy)goBack()})
            // Shared header, spacing and theme with Community.
            com.example.smartpantry.ui.theme.DirectionalPage(targetState=page.name){visiblePage->
                val visibleShoppingPage=ShoppingPage.valueOf(visiblePage)
                PullToRefreshBox(isRefreshing=refreshing,onRefresh=::refreshShopping,modifier=Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize().imePadding()) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(20.dp).padding(bottom=if(page==ShoppingPage.LIST)110.dp else 0.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                            if (editingItem == null) {
                                val failure = issue ?: if (offline) {
                                    if (isDeviceOffline(context)) FeedbackFailure.OFFLINE else FeedbackFailure.CONNECTION
                                } else null
                                val hasPending = pendingCount > 0
                                val changes = if (pendingCount == 1) "1 change" else "$pendingCount changes"
                                val canRetry = (hasPending || issueTitle == null) && (failure?.canRetry ?: hasPending)
                                val fallback = when {
                                    issueTitle != null -> issueTitle.orEmpty()
                                    hasPending -> "Couldn’t sync your changes"
                                    repository.hasCache -> "Couldn’t refresh your shopping list"
                                    else -> "Couldn’t load your shopping list"
                                }
                                val unavailable = if (hasPending) "Shopping sync is unavailable" else "Shopping list is unavailable"
                                if (failure != null || hasPending) {
                                    FeedbackBanner(
                                        title = issueTitle ?: failure?.title(fallback, unavailable) ?: "Changes waiting to sync",
                                        detail = when {
                                            issueTitle == "Couldn’t open Add Batch" -> message
                                            hasPending && failure == FeedbackFailure.OFFLINE -> "Reconnect to sync $changes."
                                            hasPending -> if (pendingCount == 1) "1 change saved on this device." else "$changes saved on this device."
                                            issueTitle == null && repository.hasCache -> "Showing your saved shopping list."
                                            failure == FeedbackFailure.OFFLINE -> "Connect to load your shopping list."
                                            else -> null
                                        },
                                        failure = failure,
                                        actionFailed = issueTitle != null,
                                        actionLabel = if (canRetry) if (hasPending) "Sync" else "Retry" else null,
                                        enabled = !busy,
                                        onAction = ::refreshShopping
                                    )
                                } else if (updated) {
                                    FeedbackBanner("Shopping list updated", success = true)
                                }
                            }
                            when (visibleShoppingPage) {
                                ShoppingPage.LIST -> {
                                    val priced=toBuy.filter{it.unitPrice!=null}
                                    Surface(shape=RoundedCornerShape(16.dp),color=MaterialTheme.colorScheme.surfaceContainerLow,border=BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant)){
                                        Column(Modifier.fillMaxWidth().padding(14.dp),verticalArrangement=Arrangement.spacedBy(9.dp)){
                                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                                                Text("${toBuy.size} to buy · ${purchased.size} purchased",style=MaterialTheme.typography.labelLarge,fontWeight=FontWeight.Bold)
                                                Text(String.format(Locale.US,"Est. RM %.2f",priced.sumOf{it.quantity*(it.unitPrice?:0.0)}),style=MaterialTheme.typography.labelLarge,fontWeight=FontWeight.Bold,color=MaterialTheme.colorScheme.primary)
                                            }
                                            LinearProgressIndicator(progress={if(toBuy.size+purchased.size==0)0f else purchased.size.toFloat()/(toBuy.size+purchased.size)},modifier=Modifier.fillMaxWidth().height(8.dp),color=MaterialTheme.colorScheme.primary,trackColor=MaterialTheme.colorScheme.surface)
                                            Text("Estimate covers items still to buy.",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                                            if(priced.size<toBuy.size)Text("${toBuy.size-priced.size} unpriced item(s) excluded from estimate",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    val reviewHighlighted = pantryKnown && reviewCount > 0
                                    val reviewDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
                                    val reviewTone = when {
                                        !reviewHighlighted -> MaterialTheme.colorScheme.surfaceContainerLow
                                        reviewDark -> Color(0xFF3B321C)
                                        else -> Color(0xFFFFF6CF)
                                    }
                                    val reviewContent = when {
                                        !reviewHighlighted -> MaterialTheme.colorScheme.onSurfaceVariant
                                        reviewDark -> Color(0xFFFFE49A)
                                        else -> Color(0xFF594800)
                                    }
                                    Surface(modifier=Modifier.fillMaxWidth().clickable(enabled=!busy){page=ShoppingPage.REVIEW;mutate{load()}},shape=RoundedCornerShape(16.dp),color=reviewTone,contentColor=reviewContent) {
                                        Row(Modifier.padding(horizontal=14.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                                            Icon(Icons.Default.Visibility,null,tint=reviewContent,modifier=Modifier.size(26.dp))
                                            Text(when {busy->"Checking pantry stock…";!pantryKnown->"Unable to check pantry stock";reviewCount>0->reviewCountLabel(reviewCount);else->"No purchase review"},Modifier.weight(1f),style=MaterialTheme.typography.titleSmall,fontWeight=FontWeight.Bold,color=reviewContent)
                                            Icon(Icons.Default.ChevronRight,"Open purchase review",Modifier.size(24.dp),tint=reviewContent)
                                        }
                                    }
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("To buy", style = MaterialTheme.typography.titleLarge)

                                    }
                                    ShoppingPanel {
                                        if (ready && toBuy.isEmpty()) Text("Nothing to buy yet.")
                                        toBuy.forEachIndexed { index, item ->
                                            if (index > 0) HorizontalDivider()
                                            ShoppingRow(
                                                item = item,
                                                addedToPantry = item.id in storedIds || batchStatusByItem[item.id]?.pending == false,
                                                pendingPantry = batchStatusByItem[item.id]?.takeIf { it.pending },
                                                onRetryPantrySync = {
                                                    scope.launch {
                                                        try {
                                                            repository.syncTransfers()
                                                        } catch (e: CancellationException) {
                                                            throw e
                                                        } catch (e: Exception) {
                                                            android.util.Log.w("ShoppingSync", "Manual batch retry failed", e)
                                                            batchStatusIsError = true
                                                            batchStatusMessage = "Couldn’t sync this batch. Try again."
                                                        }
                                                    }
                                                },
                                                onToggle = {
                                                    mutate { saveItem(item.copy(purchased = it)) }
                                                },
                                                onEdit = { editingItem = item },
                                                onRemove = { removeItem(item) },
                                                onAddToPantry = {}
                                            )
                                        }
                                    }

                                    Text("Purchased", style = MaterialTheme.typography.titleLarge)
                                    ShoppingPanel {
                                        if (ready && purchased.isEmpty()) Text("No purchased items yet.")
                                        purchased.forEachIndexed { index, item ->
                                            if (index > 0) HorizontalDivider()
                                            ShoppingRow(
                                                item = item,
                                                addedToPantry = item.id in storedIds || batchStatusByItem[item.id]?.pending == false,
                                                pendingPantry = batchStatusByItem[item.id]?.takeIf { it.pending },
                                                onRetryPantrySync = {
                                                    scope.launch {
                                                        try {
                                                            repository.syncTransfers()
                                                        } catch (e: CancellationException) {
                                                            throw e
                                                        } catch (e: Exception) {
                                                            android.util.Log.w("ShoppingSync", "Manual batch retry failed", e)
                                                            batchStatusIsError = true
                                                            batchStatusMessage = "Couldn’t sync this batch. Try again."
                                                        }
                                                    }
                                                },
                                                onToggle = {
                                                    mutate { saveItem(item.copy(purchased = it)) }
                                                },
                                                onEdit = { editingItem = item },
                                                onRemove = { removeItem(item) },
                                                onAddToPantry = {
                                                    if (!batchBusy) {
                                                        batchBusy = true
                                                        transferError = null
                                                        scope.launch {
                                                            try {
                                                                batchTransferIngredient = repository.prepareTransfer(item.id)
                                                                batchTransferItem = item
                                                            } catch (e: CancellationException) {
                                                                throw e
                                                            } catch (e: Exception) {
                                                                android.util.Log.w("ShoppingList", "Could not open Add Batch", e)
                                                                batchStatusIsError = true
                                                                batchStatusMessage = "Couldn’t open Add Batch. Refresh and try again."
                                                            } finally {
                                                                batchBusy = false
                                                            }
                                                        }
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }

                                ShoppingPage.REVIEW -> ShoppingReview(
                                    suggestions = suggestions,
                                    handled = reviewedIds,
                                    stockKnown=pantryKnown, checking=busy, stale=offline || pantryReadFailed, lastUpdated=repository.pantryUpdatedAt,
                                    onEdit = { editingItem=it },
                                    onKeep = { id -> suggestions.firstOrNull { it.item.id==id }?.let {
                                        mutate { repository.rememberReview(id,it.fingerprint); reviewVersion++ }
                                    } },
                                    onChange = { item, quantity ->
                                        mutate {
                                            saveItem(item.copy(quantity = quantity,handled=false))
                                            buildReviewSuggestions(items.filterNot { it.purchased },batches).firstOrNull { it.item.id==item.id }?.let {
                                                repository.rememberReview(item.id,it.fingerprint); reviewVersion++
                                            }
                                        }
                                    },
                                    onRemove = { item -> removeItem(item) }
                                )

                            }
                        }
                        if (visibleShoppingPage == ShoppingPage.REVIEW) {
                            Button(
                                onClick = ::goBack,
                                modifier = Modifier.padding(horizontal = 20.dp)
                                    .padding(bottom = 12.dp).fillMaxWidth().heightIn(min = 52.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) { Text("Done") }
                        }
                    }
                }
            }
        }
        if (page == ShoppingPage.LIST) {
            batchStatusMessage?.let { text ->
                BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                    val stack = maxWidth < 340.dp || androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.4f
                    com.example.smartpantry.Screen.CommunityScreen.SpRecipeToastBanner(
                        message = text,
                        isError = batchStatusIsError,
                        onDismiss = { batchStatusMessage = null },
                        modifier = Modifier.navigationBarsPadding().padding(
                            start = 16.dp, end = if (stack) 16.dp else 88.dp,
                            bottom = if (stack) 76.dp else 12.dp
                        )
                    )
                }
            }
        }
        if(page==ShoppingPage.LIST)FloatingActionButton(onClick={if(ready&&!busy)editingItem=ListItem(0,"",1.0,"pcs")},modifier=Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end=20.dp,bottom=12.dp),containerColor=MaterialTheme.colorScheme.primary,contentColor=MaterialTheme.colorScheme.onPrimary,shape=androidx.compose.foundation.shape.CircleShape){Icon(Icons.Default.Add,"Add shopping item")}
        }
    }
    batchTransferIngredient?.let { ingredient ->
        val item = batchTransferItem
        if (item != null) PantryAddBatchSheet(
            ingredient = ingredient,
            currentUserId = supabase.auth.currentUserOrNull()?.id.orEmpty(),
            onCancel = {
                batchTransferItem = null
                batchTransferIngredient = null
                transferError = null
            },
            initialQuantity = item.quantity.takeIf { item.unit in listOf("g", "kg", "mL", "L", "pcs") },
            initialUnit = item.unit.takeIf { it in listOf("g", "kg", "mL", "L", "pcs") },
            initialTotalCost = item.unitPrice?.times(item.quantity)?.takeIf {
                item.unit in listOf("g", "kg", "mL", "L", "pcs")
            },
            confirmLabel = "Save batch",
            busy = batchBusy,
            submitError = transferError,
            showCancel = true,
            onConfirm = { quantity, unit, location, expiry, cost ->
                if (batchBusy) return@PantryAddBatchSheet null
                transferError = null
                batchBusy = true
                scope.launch {
                    try {
                        repository.saveLocalTransfer(item.id, quantity, unit, location, expiry, cost)
                        batchTransferItem = null
                        batchTransferIngredient = null
                        batchStatusIsError = false
                        batchStatusMessage = "Saved to Pantry on this device."
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        android.util.Log.e("ShoppingList", "Pantry transfer failed", e)
                        transferError = "Couldn’t save the batch. ${userMessage(e)}"
                    } finally {
                        batchBusy = false
                    }
                }
                null
            }
        )
    }
    editingItem?.let { item ->
        ModalBottomSheet(
            onDismissRequest = { if(!busy)editingItem = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Column(
                Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    if (item.id == 0L) "Add item" else "Edit item",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                ShoppingEditor(
                    item = item,
                    catalog = pickerCatalog,
                    reopenIngredientPicker = ingredientPickerReturned,
                    onPickerReopened = onIngredientPickerReopened,
                    onCreateIngredient = onCreateIngredient,
                    busy = busy,
                    error = message,
                    onSave = { edited ->
                        mutate {
                            saveItem(edited)
                            reviewVersion++
                            editingItem = null
                        }
                    },
                    onRemove = { removeItem(item) { editingItem = null } }
                )
            }
        }
    }

}

@Composable
private fun ShoppingMetric(count: Int, label: String, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.5f))
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)) {
            Icon(if(label=="To buy")Icons.Default.ShoppingCart else Icons.Default.CheckCircle,null,tint=colors.primary,modifier=Modifier.size(20.dp))
            Text(count.toString(),style=MaterialTheme.typography.titleLarge,color=colors.primary,fontWeight=FontWeight.Bold)
            Text(label,style=MaterialTheme.typography.labelMedium,color=colors.onSurfaceVariant)
        }
    }
}

@Composable
internal fun ShoppingPanel(
    tinted: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shopShape,
        color = if (tinted) colors.secondaryContainer.copy(alpha = 0.48f) else colors.background,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.55f)),
        contentColor = if (tinted) colors.onSecondaryContainer else colors.onSurface
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content
        )
    }
}

@Composable
private fun ShoppingRow(
    item: ListItem,
    addedToPantry: Boolean,
    pendingPantry: com.example.smartpantry.storage.ShoppingBatchStatus?,
    onRetryPantrySync: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
    onAddToPantry: () -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = item.purchased,
                onCheckedChange = onToggle,
                enabled = !addedToPantry && pendingPantry == null,
                modifier = Modifier.semantics {
                    contentDescription = "Purchased status for ${item.name}"
                }
            )
            FoodThumbnail(item,48)
            Column(Modifier.weight(1f).padding(start = 6.dp)) {
                Text(item.name, fontWeight = FontWeight.Bold,style=MaterialTheme.typography.titleMedium,maxLines=2,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(
                    "${formatQuantity(item.quantity)} ${item.unit}",
                    style = MaterialTheme.typography.bodySmall
                )

            }
            if(!item.purchased && item.unitPrice!=null) Text(String.format(Locale.US,"RM %.2f",item.quantity*item.unitPrice),style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
            if (item.purchased) {
                if (pendingPantry != null) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            if (pendingPantry.failed) "Sync failed" else "Pending sync",
                            color = if (pendingPantry.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelMedium
                        )
                        if (pendingPantry.failed) TextButton(onClick = onRetryPantrySync) { Text("Retry") }
                    }
                } else if (addedToPantry) {
                    AssistChip(onClick={},enabled=false,label={Text("Added to Pantry")},leadingIcon={Icon(Icons.Default.CheckCircle,null,Modifier.size(16.dp))})
                } else {
                    FilledTonalIconButton(
                        onClick = onAddToPantry,
                        modifier = Modifier.semantics { contentDescription = "Add ${item.name} to pantry" }
                    ) { ShoppingActionIcon(cart = true) }
                }
            }
            var menu by remember(item.id) { mutableStateOf(false) }
            var confirm by remember(item.id) { mutableStateOf(false) }
            Box {
                IconButton(onClick = { menu = true }, enabled = pendingPantry == null, modifier = Modifier.semantics {
                    contentDescription = "Item options"
                }) { Text("⋮") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if (!addedToPantry) {
                        DropdownMenuItem(text = { Text("Edit item") }, onClick = {
                            menu = false
                            onEdit()
                        })
                    }
                    DropdownMenuItem(text = { Text("Remove from list") }, onClick = {
                        menu = false
                        confirm = true
                    })
                }
            }
            if (confirm) {
                AlertDialog(
                    onDismissRequest = { confirm = false },
                    title = { Text("Remove ${item.name}?") },
                    confirmButton = {
                        TextButton(onClick = { confirm = false; onRemove() }) { Text("Remove") }
                    },
                    dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } }
                )
            }
        }

    }
}
