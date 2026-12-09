package com.example.smartpantry.Screen.CommunityScreen

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.smartpantry.core.FeedbackFailure
import com.example.smartpantry.ui.theme.FeedbackBanner
import com.example.smartpantry.model.*
import com.example.smartpantry.Screen.IngredientUI.spSemanticPalette

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.smartpantry.viewmodel.CommunityViewModel
import com.example.smartpantry.viewmodel.RecommendedRecipeResult
import com.example.smartpantry.viewmodel.recipe_vm
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.serialization.json.*
import java.io.File
import kotlin.math.roundToInt

private fun isHubDeviceOnline(context: Context): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}

@Composable
internal fun SpRecipeToastBanner(
    message: String,
    onDismiss: () -> Unit,
    isError: Boolean = false,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier
) {
    val palette = spSemanticPalette()
    val bgColor = if (isError) palette.dangerBg else palette.successBg
    val fgColor = if (isError) palette.dangerFg else palette.successFg
    val borderColor = fgColor.copy(alpha = 0.35f)
    val resolvedIcon = icon ?: if (isError) Icons.Default.DeleteOutline else Icons.Default.CheckCircle

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = 8.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = resolvedIcon,
                contentDescription = null,
                tint = fgColor,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = message,
                color = fgColor,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Dismiss",
                    tint = fgColor,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun LocalRecommendationRow(
    items: List<RecommendedRecipeResult>,
    onOpenPersonal: (Long) -> Unit,
    onLongPressPersonal: ((Long, String) -> Unit)? = null
) {
    val c = MaterialTheme.colorScheme
    val palette = spSemanticPalette()
    if (items.isEmpty()) return

    Row(
        modifier = Modifier
            .horizontalScroll(rememberScrollState())
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items.take(10).forEach { rec ->
            val recId = rec.recipe.recipeId ?: 0L
            val imgSource = rec.recipe.localRecipeImage?.takeIf { File(it).exists() }
                ?: rec.recipe.recipeImage.orEmpty()
            val totalIng = rec.totalIngredients.coerceAtLeast(1)
            val matchedIng = rec.matchingCount.coerceIn(0, totalIng)
            val badgePct = ((rec.expiredRate * 100.0).roundToInt()).coerceIn(0, 100)
            val missingText = if (rec.missingIngredients.isEmpty()) {
                null
            } else {
                "Missing: " + rec.missingIngredients.take(2).joinToString(", ")
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = c.surface,
                border = BorderStroke(1.dp, c.outlineVariant),
                modifier = Modifier
                    .width(280.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .recipeCardLongPress(
                        onOpen = { if (recId > 0L) onOpenPersonal(recId) },
                        onLongPress = onLongPressPersonal?.let { cb ->
                            { if (recId > 0L) cb(recId, rec.recipe.recipeName) }
                        }
                    )
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    RecipePhoto(
                        url = imgSource,
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = rec.recipe.recipeName,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleSmall,
                            color = c.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Matched $matchedIng/$totalIng ingredients",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (missingText != null) {
                            Text(
                                text = missingText,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.dangerFg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else {
                            Text(
                                text = "All ingredients ready",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.successFg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = palette.accentChipBg
                    ) {
                        Text(
                            text = "$badgePct%",
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = palette.accentChipFg,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CommunityHub(
    vm: CommunityViewModel,
    recipeVm: recipe_vm,
    mode: String,
    search: String,
    onSearch: (String) -> Unit,
    category: String,
    onCategory: (String) -> Unit,
    filters: JsonObject,
    onFilters: (JsonObject) -> Unit,
    onMode: (String) -> Unit,
    onOpenPost: (Long) -> Unit,
    onOpenPersonal: (Long) -> Unit,
    onEditRecipe: (JsonObject) -> Unit,
    onRemovePost: (JsonObject) -> Unit,
    onCreate: () -> Unit,
    onEditPersonal: (Long) -> Unit,
    onPublish: (Long, String) -> Unit,
    onDeletePersonal: (Long) -> Unit,
    listState: LazyListState,
    onLongPressPersonal: ((Long, String) -> Unit)? = null,
    hiddenRecipeIds: Set<Long> = emptySet(),
    toastMessage: String? = null,
    toastIsError: Boolean = false,
    onDismissToast: () -> Unit = {}
) {
    val context = LocalContext.current
    val isOnline = isHubDeviceOnline(context)
    val posts by vm.posts.collectAsState()
    val mine by vm.mine.collectAsState()
    val allLocalRecipes by recipeVm.recipes.collectAsState()
    val recs by vm.recommendations.collectAsState()
    val localRecs by recipeVm.recommendedRecipes.collectAsState()
    val loading by vm.loading.collectAsState()
    val recLoading by vm.recommendationLoading.collectAsState()
    val localRecLoading by recipeVm.isLoading.collectAsState()
    val feedIssue by vm.feedIssue.collectAsState()
    val offlineFeedMessage by vm.offlineFeedMessage.collectAsState()
    val catalogIssue by vm.catalogIssue.collectAsState()
    val recIssue by vm.recommendationIssue.collectAsState()
    val myIssue = if (allLocalRecipes.isEmpty()) (catalogIssue ?: feedIssue?.takeUnless { it == FeedbackFailure.OFFLINE }) else null
    val sharedIssue = feedIssue?.takeIf { mode == "post" && it == recIssue }
    var refreshFeedback by remember(mode, search, category, filters) { mutableStateOf<String?>(null) }
    var showRefreshResult by remember(mode, search, category, filters) { mutableStateOf(false) }
    var localNotice by remember { mutableStateOf<String?>(null) }
    val pantryEmpty by vm.pantryEmpty.collectAsState()
    val busy by vm.busy.collectAsState()
    val more by vm.more.collectAsState()
    val recMore by vm.recommendationMore.collectAsState()
    var publication by rememberSaveable { mutableStateOf("All") }
    var filterOpen by remember { mutableStateOf(false) }
    var showTools by remember { mutableStateOf(true) }

    fun requireOnline(actionLabel: String, block: () -> Unit) {
        if (!isHubDeviceOnline(context)) {
            localNotice = "You’re offline. Connect to the internet to $actionLabel recipes."
            return
        }
        localNotice = null
        block()
    }

    LaunchedEffect(listState) {
        var previousIndex = 0
        var previousOffset = 0
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .distinctUntilChanged()
            .collect { (index, offset) ->
                if (index == 0 && offset < 24) showTools = true
                else if (index != previousIndex || kotlin.math.abs(offset - previousOffset) > 6) {
                    showTools = index < previousIndex || (index == previousIndex && offset < previousOffset)
                }
                previousIndex = index
                previousOffset = offset
            }
    }

    val c = MaterialTheme.colorScheme

    fun open(row: JsonObject) {
        if (row.flag("published")) onOpenPost(row.long("id")) else onOpenPersonal(row.long("recipeId"))
    }

    LaunchedEffect(mode, search, filters) {
        if (mode == "post" || mode == "for_me") {
            vm.loadRecommendations(if (mode == "for_me") search else "", mealTypes = filters.words("mealTypes"))
        } else if (mode == "personal") {
            recipeVm.refreshRecipes()
            recipeVm.loadRecommendedRecipes()
            vm.loadRecommendations("", mealTypes = filters.words("mealTypes"))
        }
    }

    fun retryFeed() {
        vm.feed(if (mode == "saved") "saved" else "feed", search, category, keepVisible = true, filters = filters)
    }

    fun retryRecommendations() {
        vm.loadRecommendations(if (mode == "for_me") search else "", mealTypes = filters.words("mealTypes"))
        if (mode == "personal") {
            recipeVm.loadRecommendedRecipes()
        }
    }

    fun refreshRecipes() {
        recipeVm.refreshRecipes(force = true)
        recipeVm.loadRecommendedRecipes()
        retryFeed()
        retryRecommendations()
        showRefreshResult = true
        refreshFeedback = null
    }

    LaunchedEffect(showRefreshResult, loading, recLoading, localRecLoading, feedIssue, recIssue) {
        if (showRefreshResult && !loading && !recLoading && !localRecLoading) {
            showRefreshResult = false
            val issue = when (mode) {
                "personal" -> myIssue
                "for_me" -> recIssue
                "saved" -> feedIssue
                else -> feedIssue ?: recIssue
            }
            if (issue == null) refreshFeedback = "Recipes updated"
        }
    }
    LaunchedEffect(refreshFeedback) {
        if (refreshFeedback != null) {
            kotlinx.coroutines.delay(3000)
            refreshFeedback = null
        }
    }

    val filteredRecs = remember(recs, search, mode) {
        if (search.isBlank() || mode == "for_me") recs
        else recs.filter { row ->
            row.str("title").contains(search, ignoreCase = true) ||
                    row.str("recipeName").contains(search, ignoreCase = true) ||
                    row.str("description").contains(search, ignoreCase = true) ||
                    row.words("soonNames").any { it.contains(search, ignoreCase = true) }
        }
    }

    val filteredLocalRecs = remember(localRecs, search, hiddenRecipeIds) {
        localRecs.filter { entry ->
            val rid = entry.recipe.recipeId ?: 0L
            if (rid != 0L && rid in hiddenRecipeIds) return@filter false
            search.isBlank() ||
                    entry.recipe.recipeName.contains(search, ignoreCase = true) ||
                    (entry.recipe.description ?: "").contains(search, ignoreCase = true)
        }
    }

    val filteredPosts = posts

    val personalRows: List<JsonObject> = remember(mine, allLocalRecipes, publication, search, hiddenRecipeIds) {
        val seenRecipeIds = mutableSetOf<Long>()
        val merged = mutableListOf<JsonObject>()

        mine.forEach { row ->
            val rid = row.long("recipeId").takeIf { it > 0L } ?: row.long("id")
            if (rid > 0L && rid in hiddenRecipeIds) return@forEach
            if (rid > 0L) seenRecipeIds.add(rid)
            merged.add(row)
        }

        allLocalRecipes.forEach { rec ->
            val rid = rec.recipeId ?: 0L
            if (rid in hiddenRecipeIds) return@forEach
            if (rid != 0L && rid !in seenRecipeIds) {
                val img = rec.localRecipeImage?.takeIf { File(it).exists() } ?: rec.recipeImage.orEmpty()
                merged.add(
                    buildJsonObject {
                        put("id", rid)
                        put("recipeId", rid)
                        put("title", rec.recipeName)
                        put("recipeName", rec.recipeName)
                        put("description", rec.description.orEmpty())
                        put("image", img)
                        put("published", false)
                    }
                )
            }
        }

        merged.filter { row ->
            val isPublished = row.flag("published")
            val matchesPub = when (publication) {
                "Published" -> isPublished
                "Private" -> !isPublished
                else -> true
            }
            val title = row.str("title").ifBlank { row.str("recipeName") }
            val desc = row.str("description")
            val matchesSearch = search.isBlank() ||
                    title.contains(search, ignoreCase = true) ||
                    desc.contains(search, ignoreCase = true)
            matchesPub && matchesSearch
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column {
            AnimatedVisibility(visible = showTools || mode != "post") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = search,
                            onValueChange = { onSearch(it.take(80)) },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            placeholder = {
                                Text(
                                    text = "Search recipes",
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            leadingIcon = { Icon(Icons.Default.Search, null) },
                            trailingIcon = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (search.isNotBlank()) IconButton(onClick = { onSearch("") }) {
                                        Icon(Icons.Default.Close, "Clear search")
                                    }
                                    if (mode in setOf("post", "saved")) IconButton(onClick = { filterOpen = true }) {
                                        Icon(
                                            Icons.Default.Tune,
                                            if (mode == "saved") "Filter favourites" else "Filter recipes",
                                            tint = c.primary
                                        )
                                    }
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            textStyle = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (mode == "post") Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf("All", "Malaysian", "Malay", "Chinese", "Indian").forEach { label ->
                                FilterChip(
                                    selected = category == label && (label != "All" || filters.isEmpty()),
                                    onClick = { onCategory(label) },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }
                    if (mode == "personal") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("All", "Published", "Private").forEach { label ->
                            FilterChip(
                                selected = publication == label,
                                onClick = { publication = label },
                                label = { Text(label) }
                            )
                        }
                    }
                    if (mode in setOf("post", "saved") && filters.isNotEmpty()) Text(
                        "Filters: " + filters.entries.joinToString(" · ") {
                            if (it.value is JsonArray) it.value.jsonArray.map { v -> v.jsonPrimitive.content }.joinToString(", ")
                            else it.value.jsonPrimitive.content
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = c.primary
                    )
                }
            }

            PullToRefreshBox(
                isRefreshing = loading || recLoading || localRecLoading,
                onRefresh = ::refreshRecipes
            ) {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = PaddingValues(18.dp, 4.dp, 18.dp, 196.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    localNotice?.let { noticeText ->
                        item(key = "offline_edit_delete_notice") {
                            FeedbackBanner(
                                title = "You’re offline",
                                detail = noticeText,
                                failure = FeedbackFailure.OFFLINE
                            )
                        }
                    }
                    refreshFeedback?.let { message ->
                        item(key = "refresh_success") { FeedbackBanner(message, success = true) }
                    }
                    if (sharedIssue != null) item(key = "community_refresh_issue") {
                        RecipeLoadFeedback(
                            sharedIssue,
                            filteredPosts.isNotEmpty() || filteredRecs.isNotEmpty(),
                            enabled = !loading && !recLoading,
                            onRetry = ::refreshRecipes,
                            offlineDetail = offlineFeedMessage
                        )
                    }
                    if (mode == "post" || mode == "for_me") {
                        item(key = "remote_rec_header") {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "From your pantry",
                                    Modifier.weight(1f),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                if (mode == "post") TextButton(onClick = { onMode("for_me") }) { Text("See all") }
                            }
                        }
                        when {
                            recLoading && filteredRecs.isEmpty() -> item(key = "rec_loading") {
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                                Text(
                                    "Checking pantry quantities and recipe ingredients…",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }

                            recIssue != null && sharedIssue == null -> item(key = "rec_failed") {
                                recIssue?.let { RecipeLoadFeedback(it, filteredRecs.isNotEmpty(), !recLoading, ::retryRecommendations) }
                            }

                            filteredRecs.isEmpty() && !recLoading && recIssue == null -> item(key = "rec_empty") {
                                HubNotice(
                                    if (search.isNotBlank()) "No pantry recommendations match \"$search\"."
                                    else if (pantryEmpty) "There is no available stock synced to the server. Add or sync stock in Pantry, then pull down to refresh."
                                    else if (filters.words("mealTypes").isNotEmpty()) "No pantry recommendations match the selected meal types. Clear the Meal type filter or add meal types to your recipes."
                                    else "No saved or published recipes match your available stock. Browse the community or add a recipe with ingredients."
                                )
                            }
                        }
                        if (filteredRecs.isNotEmpty()) {
                            if (mode == "post") item(key = "remote_rec_carousel") {
                                Row(
                                    Modifier.horizontalScroll(rememberScrollState()).height(IntrinsicSize.Min),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    pantryCarousel(filteredRecs).forEach { row ->
                                        PantryImageCard(row, Modifier.width(176.dp)) { open(row) }
                                    }
                                }
                            } else {
                                items(filteredRecs, key = { "recommend_${it.long("recipeId")}" }) { row ->
                                    CommunityPostCard(
                                        row = row,
                                        userId = vm.userId,
                                        busy = busy || !isOnline,
                                        onOpen = { open(row) },
                                        onFavourite = {
                                            vm.action(
                                                "favourite",
                                                row.long("id"),
                                                buildJsonObject { put("enabled", !row.flag("favourite")) }) {
                                                vm.loadRecommendations(search)
                                            }
                                        },
                                        onEditRecipe = { requireOnline("edit") { onEditRecipe(row) } },
                                        onRemove = { requireOnline("delete") { onRemovePost(row) } },
                                        compact = mode == "saved"
                                    )
                                }
                                if (recMore) item(key = "remote_rec_more") {
                                    OutlinedButton(
                                        onClick = { vm.loadRecommendations(search, true) },
                                        enabled = !recLoading,
                                        modifier = Modifier.fillMaxWidth()
                                    ) { Text("Load more recommendations") }
                                }
                            }
                        }
                    }

                    if (mode == "post" || mode == "saved") {
                        if (mode == "post") item {
                            Text(
                                "Community posts",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (feedIssue != null && sharedIssue == null) item(key = "posts_failed") {
                            feedIssue?.let { RecipeLoadFeedback(it, filteredPosts.isNotEmpty(), !loading, ::retryFeed, offlineFeedMessage) }
                        }
                        if (filteredPosts.isEmpty() && !loading && feedIssue == null) item {
                            HubNotice(
                                if (mode == "saved") "No favourites match this search. Save a community recipe using its bookmark."
                                else if (search.isNotBlank() || filters.isNotEmpty() || category != "All") "No published recipes match your search and filters. Try Reset in the filter panel."
                                else "No recipes have been published yet. Tap + to create your first recipe."
                            )
                        }
                        items(filteredPosts, key = { "post_${it.long("id")}" }) { row ->
                            CommunityPostCard(
                                row = row,
                                userId = vm.userId,
                                busy = busy || !isOnline,
                                onOpen = { onOpenPost(row.long("id")) },
                                onFavourite = {
                                    vm.action(
                                        "favourite",
                                        row.long("id"),
                                        buildJsonObject { put("enabled", !row.flag("favourite")) }) {
                                        if (mode == "saved") vm.feed(
                                            "saved",
                                            search,
                                            category,
                                            keepVisible = true,
                                            filters = filters
                                        )
                                    }
                                },
                                onEditRecipe = { requireOnline("edit") { onEditRecipe(row) } },
                                onRemove = { requireOnline("delete") { onRemovePost(row) } },
                                compact = mode == "saved"
                            )
                        }
                        if (more) item {
                            OutlinedButton(
                                onClick = {
                                    vm.feed(
                                        if (mode == "saved") "saved" else "feed",
                                        search,
                                        category,
                                        true,
                                        filters = filters
                                    )
                                },
                                enabled = !loading,
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Load more recipes") }
                        }
                    }

                    if (mode == "personal") {
                        if (myIssue != null) item(key = "mine_failed") {
                            RecipeLoadFeedback(myIssue, personalRows.isNotEmpty(), !loading, ::retryFeed)
                        }
                        if (filteredLocalRecs.isNotEmpty()) {
                            item(key = "local_rec_header") {
                                Text(
                                    "Pantry & expiry match",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = c.primary
                                )
                            }
                            item(key = "local_rec_row") {
                                LocalRecommendationRow(
                                    items = filteredLocalRecs,
                                    onOpenPersonal = onOpenPersonal,
                                    onLongPressPersonal = onLongPressPersonal
                                )
                            }
                        }

                        item(key = "my_recipes_header") {
                            Text(
                                "My recipes",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (personalRows.isEmpty() && !loading && !localRecLoading && myIssue == null) {
                            item(key = "my_recipes_empty") {
                                HubNotice(
                                    if (search.isNotBlank() || publication != "All") {
                                        "No personal recipes match your current search or status filter."
                                    } else {
                                        "You haven't created any recipes yet. Tap + to create your first recipe."
                                    }
                                )
                            }
                        } else {
                            items(
                                items = personalRows,
                                key = {
                                    val pid = it.long("id")
                                    val rid = it.long("recipeId")
                                    "mine_${if (pid > 0L) "p_$pid" else "r_$rid"}_${it.hashCode()}"
                                }
                            ) { row ->
                                val personalId = row.long("recipeId").takeIf { it != 0L } ?: row.long("id")
                                val personalTitle = row.str("title").ifBlank { row.str("recipeName") }.ifBlank { "Recipe" }
                                val onOpenPersonalCard = { if (personalId != 0L) onOpenPersonal(personalId) }
                                val onLongPressCard: (() -> Unit)? = if (personalId != 0L && onLongPressPersonal != null) {
                                    { onLongPressPersonal(personalId, personalTitle) }
                                } else null
                                val cardContent: @Composable () -> Unit = {
                                    CommunityPostCard(
                                        row = row,
                                        userId = vm.userId,
                                        busy = busy || !isOnline,
                                        onOpen = onOpenPersonalCard,
                                        onLongPress = onLongPressCard,
                                        onFavourite = {},
                                        onEditRecipe = { requireOnline("edit") { onEditRecipe(row) } },
                                        onRemove = { requireOnline("delete") { onRemovePost(row) } },
                                        compact = true
                                    )
                                }
                                if (isOnline) {
                                    SwipeToDeleteRecipeRow(
                                        key = personalId,
                                        onRequestDelete = { if (personalId != 0L) requireOnline("delete") { onDeletePersonal(personalId) } }
                                    ) {
                                        cardContent()
                                    }
                                } else {
                                    cardContent()
                                }
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = !toastMessage.isNullOrBlank(),
            enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .zIndex(25f)
                .padding(start = 16.dp, end = 88.dp, bottom = 148.dp)
                .navigationBarsPadding()
        ) {
            SpRecipeToastBanner(
                message = toastMessage.orEmpty(),
                isError = toastIsError,
                onDismiss = onDismissToast
            )
        }

        FloatingActionButton(
            onClick = onCreate,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .zIndex(20f)
                .padding(end = 20.dp, bottom = 148.dp)
                .navigationBarsPadding(),
            containerColor = c.primary,
            contentColor = c.onPrimary,
            shape = CircleShape
        ) { Icon(Icons.Default.Add, "Create recipe") }
    }
    if (filterOpen) RecipeFilterSheet(vm, filters, onDismiss = { filterOpen = false }, onApply = { onFilters(it); filterOpen = false })
}

@Composable
private fun HubNotice(message: String) {
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Text(message, Modifier.fillMaxWidth().padding(14.dp), style = MaterialTheme.typography.bodyMedium)
    }
}

internal fun pantryCarousel(rows: List<JsonObject>): List<JsonObject> {
    val urgent = rows.filter { it.flag("useSoon") }
    val normal = rows.filterNot { it.flag("useSoon") }
    val first = urgent.take(5) + normal.take(5)
    return (first + urgent.drop(5) + normal.drop(5)).distinctBy { it.long("recipeId") }.take(10)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecipeFilterSheet(
    vm: CommunityViewModel,
    initial: JsonObject,
    onDismiss: () -> Unit,
    onApply: (JsonObject) -> Unit
) {
    var cuisine by rememberSaveable { mutableStateOf(initial.str("cuisine", "Any")) }
    var dish by rememberSaveable { mutableStateOf(initial.str("dishType", "Any")) }
    var meals by rememberSaveable { mutableStateOf(initial.words("mealTypes")) }
    var diet by rememberSaveable { mutableStateOf(initial.str("dietary", "Any")) }
    var ingredient by rememberSaveable { mutableLongStateOf(initial.long("ingredientId")) }
    var query by rememberSaveable { mutableStateOf("") }
    val catalog by vm.catalog.collectAsState()

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 650.dp).verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Filter recipes", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            FilterGroup("Cuisine", listOf("Any", "Malaysian", "Malay", "Chinese", "Indian", "Asian", "Western"), cuisine) { cuisine = it }
            FilterGroup("Dish type", listOf("Any", "Rice dishes", "Noodles", "Light meals", "Desserts"), dish) { dish = it }
            MealTypeSelector(meals, { meals = it }, label = "Meal type · match any selected", hint = false)
            Text("Unclassified recipes are excluded only while a meal type filter is selected.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FilterGroup("Dietary preference", listOf("Any", "Halal", "Vegetarian", "Vegan"), diet) { diet = it }
            Text("Groups combine. Halal information is provided by the author; it is not certification.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth().padding(bottom = 24.dp).navigationBarsPadding(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { cuisine = "Any"; dish = "Any"; diet = "Any"; meals = emptyList(); ingredient = 0; query = "" },
                    modifier = Modifier.weight(1f)
                ) { Text("Reset") }
                Button(
                    onClick = {
                        onApply(buildJsonObject {
                            if (cuisine != "Any") put("cuisine", cuisine)
                            if (dish != "Any") put("dishType", dish)
                            if (diet != "Any") put("dietary", diet)
                            if (meals.isNotEmpty()) put("mealTypes", JsonArray(meals.map { JsonPrimitive(it) }))
                        })
                    },
                    modifier = Modifier.weight(2f)
                ) { Text("Apply filters") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterGroup(label: String, options: List<String>, selected: String, onSelect: (String) -> Unit) {
    Column {
        Text(label, fontWeight = FontWeight.SemiBold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            options.forEach { value ->
                FilterChip(selected = value == selected, onClick = { onSelect(value) }, label = { Text(value) })
            }
        }
    }
}

@Composable
private fun RecipeLoadFeedback(failure: FeedbackFailure, hasRecipes: Boolean, enabled: Boolean, onRetry: () -> Unit, offlineDetail: String? = null) {
    FeedbackBanner(
        title = failure.title(
            if (hasRecipes) "Couldn’t refresh recipes" else "Couldn’t load recipes",
            "Recipes are unavailable"
        ),
        detail = if (failure == FeedbackFailure.OFFLINE && offlineDetail != null) offlineDetail
        else if (hasRecipes) "Showing previously loaded recipes." else null,
        failure = failure,
        actionLabel = if (failure.canRetry) "Retry" else null,
        enabled = enabled,
        onAction = onRetry
    )
}