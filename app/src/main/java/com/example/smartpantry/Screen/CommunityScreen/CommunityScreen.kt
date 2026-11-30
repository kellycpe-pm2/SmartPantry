package com.example.smartpantry.community

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.example.smartpantry.Screen.CommunityScreen.DietaryCheckHelper
import com.example.smartpantry.Screen.CommunityScreen.DietaryMode
import com.example.smartpantry.Screen.CommunityScreen.UnitConversionHelper
import com.example.smartpantry.Screen.CommunityScreen.cleanDisplay
import com.example.smartpantry.Screen.CommunityScreen.cleanInput
import com.example.smartpantry.Screen.RecipeUI.CommunityExportMenu
import com.example.smartpantry.Screen.RecipeUi.CloudVideoUploader
import com.example.smartpantry.model.Recipe
import com.example.smartpantry.viewmodel.CommunityViewModel
import com.example.smartpantry.viewmodel.RecommendedRecipeResult
import com.example.smartpantry.viewmodel.recipe_vm
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import java.io.File
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds


private data class RecipeActionTarget(
    val recipeId: Long,
    val title: String,
    val isPublished: Boolean,
    val postId: Long,
    val localRecipe: Recipe?,
    val matchInfo: RecommendedRecipeResult?
)

@OptIn(ExperimentalFoundationApi::class)
internal fun Modifier.recipeCardLongPress(
    onOpen: () -> Unit,
    onLongPress: (() -> Unit)?
): Modifier {
    return if (onLongPress != null) {
        this.combinedClickable(
            onClick = onOpen,
            onLongClick = onLongPress
        )
    } else {
        this.clickable(onClick = onOpen)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun CommunityScreen(
    initialPostId: Long = 0L,
    initialSearch: String = "",
    initialComments: Boolean = false,
    initialCommentId: Long = 0,
    initialSaved: Boolean = false,
    initialMine: Boolean = false,
    startCreate: Boolean = false,
    onRootChanged: (Boolean) -> Unit = {},
    onPersonalRecipes: () -> Unit = {},
    onShoppingList: () -> Unit,
    onBack: (() -> Unit)? = null,
    recipeVm: recipe_vm = viewModel()
) {
    val vm: CommunityViewModel = viewModel()
    val mine by vm.mine.collectAsState()
    val loading by vm.loading.collectAsState()
    val busy by vm.busy.collectAsState()
    val error by vm.error.collectAsState()
    val privateNeeds by vm.privateNeeds.collectAsState()
    val notice by vm.notice.collectAsState()
    val draft by vm.draft.collectAsState()

    val localRecipes by recipeVm.recipes.collectAsState()
    val recommendedRecipes by recipeVm.recommendedRecipes.collectAsState()
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current

    var activeFilter by rememberSaveable {
        mutableStateOf(
            when {
                initialSaved -> "saved"
                initialMine -> "personal"
                else -> "post"
            }
        )
    }

    var screen by rememberSaveable {
        mutableStateOf(
            when {
                startCreate -> "editor"
                initialPostId > 0L -> if (initialComments) "reviews" else "detail"
                initialPostId < 0L -> "personal_detail"
                else -> "home"
            }
        )
    }
    var postId by rememberSaveable { mutableLongStateOf(initialPostId) }
    LaunchedEffect(initialPostId) { if (initialPostId < 0L) vm.openDraft(-initialPostId) { screen = "personal_detail" } }
    var selectedLocalRecipeId by rememberSaveable { mutableLongStateOf(0L) }

    var search by rememberSaveable { mutableStateOf(initialSearch) }
    var category by rememberSaveable { mutableStateOf("All") }
    var filterSettings by rememberSaveable { mutableStateOf("{}") }

    var deleteConfirmRecipe by remember { mutableStateOf<Recipe?>(null) }
    var longPressedRecipe by remember { mutableStateOf<RecipeActionTarget?>(null) }

    var useRecipeTargetId by remember { mutableStateOf<Long?>(null) }
    var usingWholeRecipe by remember { mutableStateOf(false) }
    var useRecipeFeedback by remember { mutableStateOf<String?>(null) }
    var useRecipeFeedbackIsError by remember { mutableStateOf(false) }
    var successMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var errorMessage by rememberSaveable { mutableStateOf<String?>(null) }

    var dialog by rememberSaveable { mutableStateOf("") }
    var dialogId by rememberSaveable { mutableLongStateOf(0L) }
    var dialogTitle by rememberSaveable { mutableStateOf("") }
    var exportDetails by remember { mutableStateOf(false) }
    var exportPrivate by remember { mutableStateOf(false) }
    var addIngredientOnOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(screen) { if (screen != "editor") addIngredientOnOpen = false }
    var caption by rememberSaveable { mutableStateOf("") }
    var editingCaption by rememberSaveable { mutableStateOf(false) }
    var requestId by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
    val detail by vm.detail.collectAsState()
    val postScroll = rememberLazyListState()
    val favouriteScroll = rememberLazyListState()
    val myScroll = rememberLazyListState()
    val recommendationScroll = rememberLazyListState()
    val root = screen == "home"

    val matchByRecipeId = remember(recommendedRecipes) {
        recommendedRecipes.associateBy { it.recipe.recipeId ?: -1L }
    }
    val syncedMap = remember(mine) {
        mine.associateBy { it.long("id") }
    }
    val selectedLocalRecipe = remember(localRecipes, selectedLocalRecipeId) {
        localRecipes.find { (it.recipeId ?: 0L) == selectedLocalRecipeId }
    }

    LaunchedEffect(root) { onRootChanged(root) }
    val back: () -> Unit = {
        if (!busy && !usingWholeRecipe) {
            when (screen) {
                "reviews" -> screen = "detail"
                "detail", "editor", "personal_detail" -> {
                    if ((initialPostId != 0L && screen in setOf("detail", "personal_detail")) || (startCreate && screen == "editor")) {
                        onBack?.invoke()
                    } else {
                        postId = 0L
                        selectedLocalRecipeId = 0L
                        useRecipeFeedback = null
                        screen = "home"
                    }
                }
                else -> if (initialSaved || initialMine) onBack?.invoke()
                else if (activeFilter != "post") { activeFilter = "post"; search = "" }
                else onBack?.invoke()
            }
        }
    }
    BackHandler { back() }

    LaunchedEffect(Unit) {
        vm.bindUser()
        recipeVm.refreshRecipes()
        recipeVm.loadRecommendedRecipes()
        vm.loadRecommendations()
        vm.feed("feed", "", "All")
    }
    LaunchedEffect(activeFilter, search, category, screen, filterSettings) {
        if (screen == "home" && activeFilter in listOf("post", "saved")) {
            if (search.isNotBlank()) delay(250.milliseconds)
            vm.feed(if (activeFilter == "saved") "saved" else "feed", search, category, filters = Json.parseToJsonElement(filterSettings).jsonObject)
        }
    }
    LaunchedEffect(screen, activeFilter, localRecipes.size) {
        if (screen == "home" && activeFilter in listOf("post", "for_me")) {
            recipeVm.loadRecommendedRecipes()
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, screen, activeFilter, search, category, filterSettings) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && screen == "home") {
                recipeVm.loadRecommendedRecipes()
                vm.loadRecommendations()
                vm.feed(if (activeFilter == "saved") "saved" else "feed", search, category, keepVisible = true, filters = Json.parseToJsonElement(filterSettings).jsonObject)
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(screen, postId) {
        if (screen in listOf("detail", "reviews") && postId > 0L) {
            vm.loadDetail(postId)
        }
    }

    LaunchedEffect(screen, draft.recipeId) {
        if (screen == "personal_detail" && draft.recipeId > 0) vm.loadPrivateNeeds(draft.recipeId)
    }

    val openPost: (Long) -> Unit = { id ->
        selectedLocalRecipeId = 0L
        useRecipeFeedback = null
        postId = id
        screen = "detail"
    }
    val openLocalDetail: (Long) -> Unit = { recipeId ->
        val communityRow = syncedMap[recipeId]
        val publishedId = communityRow?.long("postId") ?: 0L
        if (communityRow?.flag("published") == true && publishedId > 0L) {
            openPost(publishedId)
        } else {
            useRecipeFeedback = null
            postId = 0L
            selectedLocalRecipeId = recipeId
            screen = "detail"
        }
    }
    val refreshAllRecipes: () -> Unit = {
        recipeVm.refreshRecipes()
        recipeVm.loadRecommendedRecipes()
        vm.loadRecommendations()
        vm.feed(
            if (activeFilter == "saved") "saved" else "feed",
            search,
            category,
            keepVisible = true,
            filters = Json.parseToJsonElement(filterSettings).jsonObject
        )
    }

    val deletePersonalWithFeedback: (Long, () -> Unit) -> Unit = { targetId, onDone ->
        if (targetId <= 0L) {
            errorMessage = "Invalid recipe ID."
        } else {
            successMessage = null
            errorMessage = null
            vm.deletePersonal(targetId) {
                if (vm.error.value != null) {
                    errorMessage = vm.error.value ?: "Failed to delete recipe."
                } else {
                    successMessage = "Recipe deleted."
                }
                refreshAllRecipes()
                onDone()
            }
        }
    }

    val publish: (Long, String) -> Unit = { id, title ->
        dialogId = id
        dialogTitle = title
        caption = ""
        editingCaption = false
        dialog = "publish"
    }

    fun triggerUseWholeRecipe(targetRecipeId: Long) {
        if (targetRecipeId <= 0L || usingWholeRecipe) return
        usingWholeRecipe = true
        useRecipeFeedback = null
        scope.launch {
            try {
                val result = recipeVm.useWholeRecipe(targetRecipeId)
                result.fold(
                    onSuccess = { msg ->
                        useRecipeFeedback = msg.ifBlank { "Recipe ingredients deducted from pantry." }
                        useRecipeFeedbackIsError = false
                        recipeVm.refreshRecipes()
                        recipeVm.loadRecommendedRecipes()
                        vm.loadRecommendations()
                        if (postId > 0L) vm.loadDetail(postId)
                        if (draft.recipeId > 0L) vm.loadPrivateNeeds(draft.recipeId)
                    },
                    onFailure = { err ->
                        useRecipeFeedback = err.message ?: "Unable to deduct ingredients for this recipe."
                        useRecipeFeedbackIsError = true
                    }
                )
            } catch (e: Exception) {
                useRecipeFeedback = e.message ?: "Unable to deduct ingredients for this recipe."
                useRecipeFeedbackIsError = true
            } finally {
                usingWholeRecipe = false
                useRecipeTargetId = null
            }
        }
    }

    val scheme = MaterialTheme.colorScheme

    Box(Modifier.fillMaxSize().background(scheme.background)) {
        Column(Modifier.fillMaxSize()) {
            SmartPantrySectionHeader(
                title = when (screen) {
                    "detail", "personal_detail" -> "Recipe details"
                    "reviews" -> "Reviews"
                    "editor" -> if (draft.recipeId > 0) "Edit recipe" else "Create recipe"
                    else -> when (activeFilter) {
                        "for_me" -> "For you"
                        "saved" -> "Favourites"
                        "personal" -> "My recipes"
                        else -> "Community recipes"
                    }
                },
                showBack = activeFilter != "post" || screen != "home" || initialSaved || initialMine || initialPostId != 0L || startCreate,
                onBack = back,
                action = {
                    if (screen == "home" && activeFilter == "post") {
                        IconButton(onClick = { activeFilter = "saved"; search = ""; category = "All"; filterSettings = "{}" }) {
                            Icon(Icons.Default.BookmarkBorder, "Favourites")
                        }
                        IconButton(onClick = { activeFilter = "personal"; search = ""; category = "All"; filterSettings = "{}" }) {
                            Icon(Icons.Default.FolderOpen, "My recipes")
                        }
                    }
                    if (screen == "detail" && detail != null) {
                        val p = detail!!.get("post")!!.jsonObject
                        IconButton(onClick = { vm.action("favourite", postId, buildJsonObject { put("enabled", !p.flag("favourite")) }) }, enabled = !busy) {
                            Icon(if (p.flag("favourite")) Icons.Default.Bookmark else Icons.Default.BookmarkBorder, "Favourite")
                        }
                        val onSharePost: () -> Unit = { exportDetails = true }
                        IconButton(onClick = onSharePost) {
                            Icon(Icons.Default.Share, "Share recipe")
                        }
                        if (p.str("owner") == vm.userId) {
                            IconButton(onClick = { vm.openDraft(p.long("recipeId")) { screen = "editor" } }, enabled = !busy) {
                                Icon(Icons.Default.Edit, "Edit recipe")
                            }
                        }
                    }
                    if (screen == "personal_detail") {
                        val onSharePersonal: () -> Unit = { exportPrivate = true }
                        IconButton(onClick = onSharePersonal) {
                            Icon(Icons.Default.Share, "Share recipe")
                        }
                        IconButton(onClick = { screen = "editor" }) {
                            Icon(Icons.Default.Edit, "Edit recipe")
                        }
                    }
                }
            )
            if (loading && !root) LinearProgressIndicator(Modifier.fillMaxWidth())
            com.example.smartpantry.ui.theme.DirectionalPage(
                targetState = screen,
                modifier = Modifier.weight(1f),
            ) { visibleScreen ->
                when (visibleScreen) {
                    "home" -> CommunityHub(
                        vm = vm,
                        recipeVm = recipeVm,
                        mode = activeFilter,
                        search = search,
                        onSearch = { search = it },
                        category = category,
                        onCategory = { category = it; filterSettings = "{}" },
                        filters = Json.parseToJsonElement(filterSettings).jsonObject,
                        onFilters = { filterSettings = it.toString(); category = "All" },
                        onMode = { activeFilter = it; search = ""; category = "All"; filterSettings = "{}" },
                        onOpenPost = openPost,
                        onOpenPersonal = { id -> vm.openDraft(id) { screen = "personal_detail" } },
                        onEditPost = { row -> dialogId = row.long("id"); dialogTitle = row.str("title"); caption = row.str("caption"); editingCaption = true; dialog = "publish" },
                        onEditRecipe = { row -> vm.openDraft(row.long("recipeId")) { screen = "editor" } },
                        onRemovePost = { row -> dialogId = row.long("id"); dialogTitle = row.str("title"); dialog = "unpublish" },
                        onCreate = { if (vm.startNew()) dialog = "resume" else { vm.resetDraft(); screen = "editor" } },
                        onEditPersonal = { id -> vm.openDraft(id) { screen = "editor" } },
                        onPublish = publish,
                        onDeletePersonal = { id -> deletePersonalWithFeedback(id) {} },
                        listState = when (activeFilter) {
                            "saved" -> favouriteScroll
                            "personal" -> myScroll
                            "for_me" -> recommendationScroll
                            else -> postScroll
                        },
                        onLongPressPost = { row ->
                            val targetRecId = row.long("recipeId").takeIf { it > 0L } ?: row.long("id")
                            val localMatch = localRecipes.find { (it.recipeId ?: -1L) == targetRecId }
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            longPressedRecipe = RecipeActionTarget(
                                recipeId = targetRecId,
                                title = row.str("title"),
                                isPublished = true,
                                postId = row.long("id"),
                                localRecipe = localMatch,
                                matchInfo = matchByRecipeId[targetRecId]
                            )
                        },
                        onLongPressPersonal = { id, title ->
                            val synced = syncedMap[id]
                            val isPub = synced?.flag("published") == true
                            val pubPostId = synced?.long("postId") ?: 0L
                            val localMatch = localRecipes.find { (it.recipeId ?: -1L) == id }
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            longPressedRecipe = RecipeActionTarget(
                                recipeId = id,
                                title = title,
                                isPublished = isPub,
                                postId = pubPostId,
                                localRecipe = localMatch,
                                matchInfo = matchByRecipeId[id]
                            )
                        }
                    )

                    "personal_detail" -> {
                        val canUse = privateNeeds.isNotEmpty() &&
                                privateNeeds.none { row ->
                                    val stockUnit = row.str("stockUnit").ifBlank { row.str("pantryUnit") }
                                    if (stockUnit.isNotBlank()) {
                                        val eval = UnitConversionHelper.evaluateAgainstInventory(
                                            requiredQty = row.number("quantity"),
                                            requiredUnit = row.str("unit"),
                                            inventoryQty = row.number("stock"),
                                            inventoryUnit = stockUnit,
                                            defaultUnitQuantity = row["defaultUnitQuantity"]?.jsonPrimitive?.doubleOrNull
                                        )
                                        !eval.comparable || !eval.sufficient
                                    } else {
                                        val missing = row["missing"]?.jsonPrimitive?.doubleOrNull ?: 0.0
                                        val comparable = row["comparable"]?.jsonPrimitive?.booleanOrNull ?: true
                                        !comparable || missing > 1e-6
                                    }
                                }
                        LocalRecipeDetails(
                            recipe = Recipe(
                                recipeId = draft.recipeId,
                                recipeName = draft.title,
                                recipeCategory = draft.category,
                                isVegan = draft.vegan,
                                description = draft.description,
                                cookingSteps = draft.steps,
                                recipeImage = draft.image,
                                userId = vm.userId
                            ),
                            matchInfo = null,
                            busy = busy || usingWholeRecipe,
                            modifier = Modifier.fillMaxSize(),
                            ingredients = draft.ingredients,
                            onEdit = { screen = "editor" },
                            onAddIngredient = { addIngredientOnOpen = true; screen = "editor" },
                            onPublish = { publish(draft.recipeId, draft.title) },
                            onShoppingList = onShoppingList,
                            videoUrl = draft.videoUrl,
                            stepTimers = draft.stepTimers,
                            mealTypes = draft.mealTypes,
                            needs = privateNeeds,
                            onMissing = {
                                dialogId = draft.recipeId
                                dialog = "missing"
                            },
                            canUseRecipe = canUse,
                            onUseRecipe = { useRecipeTargetId = draft.recipeId },
                            useRecipeMessage = useRecipeFeedback,
                            useRecipeMessageIsError = useRecipeFeedbackIsError
                        )
                    }

                    "editor" -> {
                        val wasCreatingNew = draft.recipeId <= 0L
                        RecipeEditor(
                            vm = vm,
                            initialAddIngredient = addIngredientOnOpen,
                            modifier = Modifier.fillMaxSize(),
                            onSaved = { _ ->
                                if (vm.error.value != null) {
                                    errorMessage = vm.error.value ?: "Unable to save recipe."
                                } else {
                                    errorMessage = null
                                    if (wasCreatingNew) {
                                        successMessage = "success0"
                                    } else {
                                        successMessage = "Recipe saved."
                                    }
                                }
                                activeFilter = "personal"
                                search = ""
                                screen = "home"
                                refreshAllRecipes()
                            }
                        )
                    }

                    "detail" -> {
                        val current = detail
                        val localRec = selectedLocalRecipe
                        when {
                            postId > 0L && current != null -> {
                                val postObj = current["post"]!!.jsonObject
                                val targetRecId = postObj.long("recipeId")
                                val ingRows = current.rows("ingredients")
                                val canUse = ingRows.isNotEmpty() && ingRows.all { row ->
                                    val stockUnit = row.str("stockUnit").ifBlank { row.str("pantryUnit") }
                                    if (stockUnit.isNotBlank()) {
                                        val eval = UnitConversionHelper.evaluateAgainstInventory(
                                            requiredQty = row.number("quantity"),
                                            requiredUnit = row.str("unit"),
                                            inventoryQty = row.number("stock"),
                                            inventoryUnit = stockUnit,
                                            defaultUnitQuantity = row["defaultUnitQuantity"]?.jsonPrimitive?.doubleOrNull
                                        )
                                        eval.comparable && eval.sufficient
                                    } else {
                                        row.flag("comparable") && row.number("missing") <= 1e-6
                                    }
                                }
                                RecipeDetails(
                                    data = current,
                                    userId = vm.userId,
                                    busy = busy || usingWholeRecipe,
                                    modifier = Modifier.fillMaxSize(),
                                    onFavourite = { row ->
                                        vm.action("favourite", postId, buildJsonObject { put("enabled", !row.flag("favourite")) })
                                    },
                                    onReviews = { screen = "reviews" },
                                    onMissing = { dialogId = 0; dialog = "missing" },
                                    onShoppingList = onShoppingList,
                                    onCaption = { row ->
                                        dialogId = postId
                                        caption = cleanInput(row.str("caption"), 500)
                                        editingCaption = true
                                        dialogTitle = row.str("title")
                                        dialog = "publish"
                                    },
                                    onEdit = { row ->
                                        vm.openDraft(row.long("recipeId")) { screen = "editor" }
                                    },
                                    onUnpublish = { row ->
                                        dialogId = postId
                                        dialogTitle = row.str("title")
                                        dialog = "unpublish"
                                    },
                                    canUseRecipe = canUse && targetRecId > 0L,
                                    onUseRecipe = { if (targetRecId > 0L) useRecipeTargetId = targetRecId },
                                    useRecipeMessage = useRecipeFeedback,
                                    useRecipeMessageIsError = useRecipeFeedbackIsError
                                )
                            }

                            localRec != null -> {
                                val match = matchByRecipeId[localRec.recipeId ?: -1L]
                                val canUse = (match != null && match.totalIngredients > 0 && match.missingIngredients.isEmpty())
                                LocalRecipeDetails(
                                    recipe = localRec,
                                    matchInfo = match,
                                    busy = busy || usingWholeRecipe,
                                    modifier = Modifier.fillMaxSize(),
                                    onEdit = {
                                        localRec.recipeId?.let { id ->
                                            vm.openDraft(id) { screen = "editor" }
                                        }
                                    },
                                    onPublish = {
                                        localRec.recipeId?.let { id ->
                                            publish(id, localRec.recipeName)
                                        }
                                    },
                                    onShoppingList = onShoppingList,
                                    canUseRecipe = canUse && (localRec.recipeId ?: 0L) > 0L,
                                    onUseRecipe = { localRec.recipeId?.let { id -> useRecipeTargetId = id } },
                                    useRecipeMessage = useRecipeFeedback,
                                    useRecipeMessageIsError = useRecipeFeedbackIsError
                                )
                            }

                            !loading -> EmptyCommunity(
                                "Recipe unavailable",
                                "Refresh to check whether this recipe is still available.",
                                Icons.Default.Info
                            )
                        }
                    }

                    "reviews" -> detail?.let { RecipeReviews(it, vm, Modifier.fillMaxSize(), initialCommentId) }
                }
            }
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (errorMessage != null) Surface(
                shape = RoundedCornerShape(16.dp),
                color = scheme.errorContainer,
                shadowElevation = 5.dp
            ) {
                Row(
                    Modifier.padding(start = 16.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        errorMessage.orEmpty(),
                        Modifier.weight(1f),
                        color = scheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    IconButton(onClick = { errorMessage = null; vm.clearError() }) {
                        Icon(Icons.Default.Close, "Dismiss error message", tint = scheme.onErrorContainer)
                    }
                }
            }
            if (successMessage != null) Surface(
                shape = RoundedCornerShape(16.dp),
                color = scheme.primaryContainer,
                shadowElevation = 5.dp
            ) {
                Row(
                    Modifier.padding(start = 16.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        successMessage.orEmpty(),
                        Modifier.weight(1f),
                        color = scheme.onPrimaryContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    IconButton(onClick = { successMessage = null }) {
                        Icon(Icons.Default.Close, "Dismiss success message", tint = scheme.onPrimaryContainer)
                    }
                }
            }
            if (notice != null) Surface(
                shape = RoundedCornerShape(16.dp),
                color = scheme.inverseSurface,
                shadowElevation = 5.dp
            ) {
                Row(
                    Modifier.padding(start = 16.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        notice.orEmpty(),
                        Modifier.weight(1f),
                        color = scheme.inverseOnSurface,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    IconButton(onClick = vm::clearNotice) {
                        Icon(Icons.Default.Close, "Dismiss message", tint = scheme.inverseOnSurface)
                    }
                }
            }
        }
        if (busy || usingWholeRecipe) Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = .08f))
                .clickable(enabled = true, onClick = {}),
            contentAlignment = Alignment.Center
        ) { CircularProgressIndicator() }
    }

    useRecipeTargetId?.let { targetId ->
        AlertDialog(
            onDismissRequest = { if (!usingWholeRecipe) useRecipeTargetId = null },
            title = { Text("Use this recipe?") },
            text = {
                Text("SmartPantry will convert each ingredient to your inventory unit and deduct the required quantity from your pantry.")
            },
            confirmButton = {
                Button(
                    enabled = !usingWholeRecipe,
                    onClick = { triggerUseWholeRecipe(targetId) }
                ) {
                    Text(if (usingWholeRecipe) "Updating..." else "Confirm")
                }
            },
            dismissButton = {
                TextButton(enabled = !usingWholeRecipe, onClick = { useRecipeTargetId = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    longPressedRecipe?.let { target ->
        ModalBottomSheet(
            onDismissRequest = { longPressedRecipe = null },
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    target.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    if (target.isPublished) "Published to Community" else "Personal Recipe",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )

                target.matchInfo?.takeIf { it.missingIngredients.isNotEmpty() }?.let { match ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = scheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Missing: ${match.missingIngredients.joinToString(", ")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                Spacer(Modifier.height(4.dp))

                Button(
                    onClick = {
                        longPressedRecipe = null
                        if (target.isPublished && target.postId > 0L) openPost(target.postId)
                        else if (target.recipeId > 0L) openLocalDetail(target.recipeId)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(50)
                ) {
                    Icon(Icons.Default.Visibility, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("View Recipe Details")
                }

                if (!target.isPublished) {
                    FilledTonalButton(
                        onClick = {
                            longPressedRecipe = null
                            if (target.recipeId > 0L) publish(target.recipeId, target.title)
                        },
                        enabled = !busy && target.recipeId > 0L,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(50)
                    ) {
                        Icon(Icons.Default.Public, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Publish to Community")
                    }
                }

                OutlinedButton(
                    onClick = {
                        longPressedRecipe = null
                        if (target.recipeId > 0L) {
                            vm.openDraft(target.recipeId) { screen = "editor" }
                        }
                    },
                    enabled = !busy && target.recipeId > 0L,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(50)
                ) {
                    Icon(Icons.Default.Edit, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Edit Recipe")
                }

                if (target.isPublished && target.postId > 0L) {
                    OutlinedButton(
                        onClick = {
                            longPressedRecipe = null
                            dialogId = target.postId
                            dialogTitle = target.title
                            dialog = "unpublish"
                        },
                        enabled = !busy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(50)
                    ) {
                        Icon(Icons.Default.PublicOff, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Remove from Community")
                    }
                }

                target.localRecipe?.let { localRec ->
                    OutlinedButton(
                        onClick = {
                            longPressedRecipe = null
                            deleteConfirmRecipe = localRec
                        },
                        enabled = !busy,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = scheme.error),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(50)
                    ) {
                        Icon(Icons.Default.DeleteOutline, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Delete Recipe")
                    }
                }

                Spacer(Modifier.height(8.dp))
            }
        }
    }

    if (error != null && screen != "editor") AlertDialog(
        onDismissRequest = vm::clearError,
        icon = { Icon(Icons.Default.Info, null) },
        title = { Text("Unable to finish") },
        text = { Text(error.orEmpty()) },
        confirmButton = { TextButton(onClick = vm::clearError) { Text("OK") } }
    )

    deleteConfirmRecipe?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteConfirmRecipe = null },
            title = { Text("Delete recipe?") },
            text = { Text("Delete \"${target.recipeName}\" permanently from your personal recipes?") },
            confirmButton = {
                TextButton(onClick = {
                    val recId = target.recipeId
                    deleteConfirmRecipe = null
                    if (recId != null && recId > 0L) {
                        deletePersonalWithFeedback(recId) {}
                    } else {
                        errorMessage = "Unable to delete recipe."
                    }
                }) { Text("Delete", color = scheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmRecipe = null }) { Text("Cancel") }
            }
        )
    }

    if (exportPrivate) CommunityExportMenu(buildJsonObject {
        put("post", buildJsonObject { put("id", 0); put("recipeId", draft.recipeId); put("title", draft.title); put("category", draft.category); put("description", draft.description); put("image", draft.image); put("author", "You"); put("published", false) })
        put("steps", JsonArray(draft.steps.map { JsonPrimitive(it) }))
        put("ingredients", JsonArray(draft.ingredients.map { row -> buildJsonObject { put("id", row.id); put("name", row.name); put("quantity", row.quantity.toDoubleOrNull() ?: 0.0); put("unit", UnitConversionHelper.canonicalUnitName(row.unit)); put("image", row.image) } }))
    }) { exportPrivate = false }
    if (exportDetails && detail != null) CommunityExportMenu(detail!!) { exportDetails = false }

    when (dialog) {
        "resume" -> AlertDialog(
            onDismissRequest = { dialog = "" },
            title = { Text("Continue your draft?") },
            text = { Text("Your unsaved recipe is still here.") },
            confirmButton = { TextButton(onClick = { dialog = ""; screen = "editor" }) { Text("Continue draft") } },
            dismissButton = {
                TextButton(onClick = { vm.resetDraft(); dialog = ""; screen = "editor" }) { Text("Start new") }
            }
        )
        "publish" -> AlertDialog(
            onDismissRequest = { if (!busy) dialog = "" },
            title = { Text(if (editingCaption) "Edit post" else "Publish recipe?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(dialogTitle, fontWeight = FontWeight.Bold)
                    Text(
                        if (editingCaption) "Update the caption shown with your recipe."
                        else "Your saved recipe will be visible to other members."
                    )
                    OutlinedTextField(
                        value = caption,
                        onValueChange = { caption = cleanInput(it, 500, 4) },
                        label = { Text("Caption (optional)") },
                        supportingText = { Text("${caption.length}/500") },
                        minLines = 2,
                        maxLines = 4
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        if (editingCaption) {
                            vm.caption(dialogId, caption) { dialog = ""; vm.loadDetail(postId) }
                        } else {
                            vm.publish(dialogId, caption) { id ->
                                dialog = ""
                                selectedLocalRecipeId = 0L
                                postId = id
                                screen = "detail"
                            }
                        }
                    }
                ) { Text(if (editingCaption) "Save" else "Publish") }
            },
            dismissButton = {
                TextButton(onClick = { dialog = "" }, enabled = !busy) { Text("Not now") }
            }
        )
        "unpublish" -> AlertDialog(
            onDismissRequest = { if (!busy) dialog = "" },
            title = { Text("Remove this post?") },
            text = {
                Text("Remove “$dialogTitle” from the community? Your personal recipe is kept, and you can publish it again.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.unpublish(dialogId) {
                            dialog = ""
                            postId = 0L
                            screen = "home"
                            activeFilter = "post"
                            vm.feed("feed", search, category, filters = Json.parseToJsonElement(filterSettings).jsonObject)
                            vm.loadRecommendations()
                        }
                    },
                    enabled = !busy
                ) { Text("Remove post") }
            },
            dismissButton = {
                TextButton(onClick = { dialog = "" }, enabled = !busy) { Text("Cancel") }
            }
        )
        "missing" -> AlertDialog(
            onDismissRequest = { if (!busy) dialog = "" },
            title = { Text("Add missing ingredients?") },
            text = {
                Text("Add only the shortfall after available pantry stock and ingredients already on your shopping list are counted. Existing compatible entries will be combined.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.action("add_missing", if (dialogId > 0) 0L else postId, buildJsonObject {
                            put("requestId", requestId)
                            if (dialogId > 0) put("recipeId", dialogId)
                        }) {
                            requestId = UUID.randomUUID().toString()
                            dialog = ""
                        }
                    },
                    enabled = !busy
                ) { Text("Add to list") }
            },
            dismissButton = {
                TextButton(onClick = { dialog = "" }, enabled = !busy) { Text("Cancel") }
            }
        )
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
    onEditPost: (JsonObject) -> Unit,
    onEditRecipe: (JsonObject) -> Unit,
    onRemovePost: (JsonObject) -> Unit,
    onCreate: () -> Unit,
    onEditPersonal: (Long) -> Unit,
    onPublish: (Long, String) -> Unit,
    onDeletePersonal: (Long) -> Unit,
    listState: LazyListState,
    onLongPressPost: ((JsonObject) -> Unit)? = null,
    onLongPressPersonal: ((Long, String) -> Unit)? = null
) {
    val posts by vm.posts.collectAsState()
    val mine by vm.mine.collectAsState()
    val recs by vm.recommendations.collectAsState()
    val localRecs by recipeVm.recommendedRecipes.collectAsState()
    val loading by vm.loading.collectAsState()
    val recLoading by vm.recommendationLoading.collectAsState()
    val localRecLoading by recipeVm.isLoading.collectAsState()
    val failed by vm.feedFailed.collectAsState()
    val recFailed by vm.recommendationFailed.collectAsState()
    val pantryEmpty by vm.pantryEmpty.collectAsState()
    val busy by vm.busy.collectAsState()
    val more by vm.more.collectAsState()
    val recMore by vm.recommendationMore.collectAsState()
    var publication by rememberSaveable { mutableStateOf("All") }
    var filterOpen by remember { mutableStateOf(false) }
    var showTools by remember { mutableStateOf(true) }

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

    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val c = MaterialTheme.colorScheme

    fun open(row: JsonObject) {
        if (row.flag("published")) onOpenPost(row.long("id")) else onOpenPersonal(row.long("recipeId"))
    }

    LaunchedEffect(mode, search, filters) {
        if (mode == "post" || mode == "for_me") {
            recipeVm.loadRecommendedRecipes()
            vm.loadRecommendations(if (mode == "for_me") search else "", mealTypes = filters.words("mealTypes"))
        }
    }

    val filteredLocalRecs = remember(localRecs, search, mode) {
        if (mode == "for_me" && search.isNotBlank()) {
            localRecs.filter { it.recipe.recipeName.contains(search, ignoreCase = true) }
        } else {
            localRecs
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column {
            AnimatedVisibility(visible = showTools || mode != "post") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            search,
                            { onSearch(it.take(80)) },
                            Modifier.weight(1f),
                            singleLine = true,
                            placeholder = { Text("Search recipes & ingredients") },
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
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(selected = mode == "post", onClick = { onMode("post") }, label = { Text("Community") })
                        FilterChip(selected = mode == "for_me", onClick = { onMode("for_me") }, label = { Text("For Me") })
                        FilterChip(selected = mode == "saved", onClick = { onMode("saved") }, label = { Text("Saved") })
                        FilterChip(selected = mode == "personal", onClick = { onMode("personal") }, label = { Text("Personal") })
                        AssistChip(
                            onClick = onCreate,
                            leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Post") }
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
                onRefresh = {
                    recipeVm.refreshRecipes()
                    recipeVm.loadRecommendedRecipes()
                    vm.feed(if (mode == "saved") "saved" else "feed", search, category, keepVisible = true, filters = filters)
                    vm.loadRecommendations(if (mode == "for_me") search else "", mealTypes = filters.words("mealTypes"))
                }
            ) {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = PaddingValues(18.dp, 4.dp, 18.dp, 154.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (mode == "post" || mode == "for_me") {
                        item {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    if (mode == "for_me") "For Me · From your pantry" else "From your pantry",
                                    Modifier.weight(1f),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                if (mode == "post") TextButton(onClick = { onMode("for_me") }) { Text("View more") }
                            }
                        }
                        if (filteredLocalRecs.isNotEmpty()) {
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        "Pantry & expiry match",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = c.primary
                                    )
                                    val visibleLocalRecs = if (mode == "post") filteredLocalRecs.take(3) else filteredLocalRecs
                                    visibleLocalRecs.forEach { rec ->
                                        val recId = rec.recipe.recipeId ?: 0L
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = c.surface,
                                            border = BorderStroke(1.dp, c.outlineVariant),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { if (recId > 0L) onOpenPersonal(recId) }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    Text(
                                                        text = rec.recipe.recipeName,
                                                        fontWeight = FontWeight.Bold,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "Matched ${rec.matchingCount}/${rec.totalIngredients} ingredients",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = c.onSurfaceVariant
                                                    )
                                                    if (rec.missingIngredients.isNotEmpty()) {
                                                        Text(
                                                            text = "Missing: ${rec.missingIngredients.joinToString(", ")}",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = c.error,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                                Surface(
                                                    shape = RoundedCornerShape(50),
                                                    color = c.primaryContainer
                                                ) {
                                                    Text(
                                                        text = "${rec.displayPercentage}%",
                                                        style = MaterialTheme.typography.labelLarge,
                                                        fontWeight = FontWeight.Bold,
                                                        color = c.onPrimaryContainer,
                                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        when {
                            (recLoading || localRecLoading) && recs.isEmpty() && filteredLocalRecs.isEmpty() -> item {
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                                Text("Checking pantry quantities and recipe ingredients…", style = MaterialTheme.typography.bodySmall)
                            }
                            recFailed && filteredLocalRecs.isEmpty() -> item {
                                HubNotice("Recommendations could not be refreshed. Check your connection and pull down to retry. Previously loaded results may be out of date.")
                            }
                            recs.isEmpty() && filteredLocalRecs.isEmpty() -> item {
                                HubNotice(
                                    if (pantryEmpty) "There is no available stock synced to the server. Add or sync stock in Pantry, then pull down to refresh."
                                    else if (filters.words("mealTypes").isNotEmpty()) "No pantry recommendations match the selected meal types. Clear the Meal type filter or add meal types to your recipes."
                                    else if (search.isNotBlank() && mode == "for_me") "No pantry recommendations match this search. Try another recipe name."
                                    else "No saved or published recipes match your available stock. Browse the community or add a recipe with ingredients."
                                )
                            }
                        }
                        if (recs.isNotEmpty()) {
                            if (mode == "post") item {
                                Row(
                                    Modifier.horizontalScroll(rememberScrollState()).height(IntrinsicSize.Min),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    pantryCarousel(recs).forEach { row ->
                                        PantryImageCard(row, Modifier.width(176.dp)) { open(row) }
                                    }
                                }
                            } else {
                                items(recs, key = { "recommend_${it.long("recipeId")}" }) { row ->
                                    HubPost(
                                        row = row,
                                        userId = vm.userId,
                                        busy = busy,
                                        onOpen = { open(row) },
                                        onFavourite = {
                                            vm.action("favourite", row.long("id"), buildJsonObject { put("enabled", !row.flag("favourite")) }) {
                                                vm.loadRecommendations(search)
                                            }
                                        },
                                        onEditPost = { onEditPost(row) },
                                        onEditRecipe = { onEditRecipe(row) },
                                        onRemove = { onRemovePost(row) },
                                        compact = mode == "saved",
                                        onLongPress = onLongPressPost?.let { cb -> { cb(row) } }
                                    )
                                }
                                if (recMore) item {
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
                            Text("Community posts", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        if (failed) item {
                            HubNotice("Recipes could not be refreshed. Check your connection and pull down to retry. Your saved forms are unchanged.")
                        }
                        if (posts.isEmpty() && !loading && !failed) item {
                            HubNotice(
                                if (mode == "saved") "No favourites match this search. Save a community recipe using its bookmark."
                                else if (search.isNotBlank() || filters.isNotEmpty() || category != "All") "No published recipes match your search and filters. Try Reset in the filter panel."
                                else "No recipes have been published yet. Tap + to create your first recipe."
                            )
                        }
                        items(posts, key = { "post_${it.long("id")}" }) { row ->
                            HubPost(
                                row = row,
                                userId = vm.userId,
                                busy = busy,
                                onOpen = { onOpenPost(row.long("id")) },
                                onFavourite = {
                                    vm.action("favourite", row.long("id"), buildJsonObject { put("enabled", !row.flag("favourite")) }) {
                                        if (mode == "saved") vm.feed("saved", search, category, keepVisible = true, filters = filters)
                                        if (row.flag("favourite")) scope.launch {
                                            if (snackbar.showSnackbar("Removed from favourites", "Undo") == SnackbarResult.ActionPerformed) {
                                                vm.action("favourite", row.long("id"), buildJsonObject { put("enabled", true) }) {
                                                    if (mode == "saved") vm.feed("saved", search, category, keepVisible = true, filters = filters)
                                                }
                                            }
                                        }
                                    }
                                },
                                onEditPost = { onEditPost(row) },
                                onEditRecipe = { onEditRecipe(row) },
                                onRemove = { onRemovePost(row) },
                                compact = mode == "saved",
                                onLongPress = onLongPressPost?.let { cb -> { cb(row) } }
                            )
                        }
                        if (more) item {
                            OutlinedButton(
                                onClick = { vm.feed(if (mode == "saved") "saved" else "feed", search, category, true, filters = filters) },
                                enabled = !loading,
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Load more recipes") }
                        }
                    }

                    if (mode == "personal") {
                        val rows = mine
                            .filter { publication == "All" || (publication == "Published" && it.flag("published")) || (publication == "Private" && !it.flag("published")) }
                            .filter {
                                search.isBlank() ||
                                        it.str("title").contains(search, true) ||
                                        it.words("ingredientNames").any { name -> name.contains(search, true) }
                            }
                        if (rows.isEmpty() && !loading) item {
                            HubNotice("No personal recipes match. Tap + to create a recipe, then publish it when you are ready.")
                        }
                        items(rows, key = { "mine_${it.long("id")}" }) { row ->
                            val personalId = row.long("id")
                            val titleText = row.str("title")
                            val card = buildJsonObject {
                                row.forEach { (k, v) -> put(k, v) }
                                put("id", row.long("postId"))
                                put("recipeId", personalId)
                                put("author", "You")
                                put("owner", vm.userId)
                                put("showFavourite", false)
                            }
                            val dismissState = rememberSwipeToDismissBoxState(
                                confirmValueChange = { value ->
                                    if (value == SwipeToDismissBoxValue.EndToStart && !busy && personalId > 0L) {
                                        onDeletePersonal(personalId)
                                        true
                                    } else {
                                        false
                                    }
                                }
                            )
                            SwipeToDismissBox(
                                state = dismissState,
                                enableDismissFromStartToEnd = false,
                                enableDismissFromEndToStart = !busy && personalId > 0L,
                                backgroundContent = {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(c.errorContainer)
                                            .padding(horizontal = 20.dp),
                                        contentAlignment = Alignment.CenterEnd
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.DeleteOutline,
                                                contentDescription = "Delete $titleText",
                                                tint = c.onErrorContainer
                                            )
                                            Text(
                                                "Delete",
                                                color = c.onErrorContainer,
                                                fontWeight = FontWeight.Bold,
                                                style = MaterialTheme.typography.labelLarge
                                            )
                                        }
                                    }
                                },
                                content = {
                                    HubPost(
                                        row = card,
                                        userId = vm.userId,
                                        busy = busy,
                                        onOpen = {
                                            if (row.flag("published")) onOpenPost(row.long("postId"))
                                            else onOpenPersonal(personalId)
                                        },
                                        onFavourite = {},
                                        onEditPost = {},
                                        onEditRecipe = {},
                                        onRemove = {},
                                        compact = true,
                                        onLongPress = onLongPressPersonal?.let { cb -> { cb(personalId, titleText) } }
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 110.dp))
        FloatingActionButton(
            onClick = onCreate,
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 20.dp, bottom = 104.dp),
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



@Composable
private fun RecommendationLabel(row: JsonObject) {
    val c = MaterialTheme.colorScheme
    if (row.flag("useSoon")) {
        Surface(shape = RoundedCornerShape(7.dp), color = Color(0xFFFFF1BA)) {
            Text(
                "Use up ${row.long("soonCount").coerceAtLeast(1)} ingredient${if (row.long("soonCount") == 1L) "" else "s"} expiring soon",
                Modifier.padding(6.dp, 3.dp),
                style = MaterialTheme.typography.labelMedium,
                color = Color(0xFF76520C),
                maxLines = 2
            )
        }
        Text(row.words("soonNames").joinToString(" · "), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    } else Text(
        "${if (row.long("required") > 0) row.long("covered") * 100 / row.long("required") else 0}% pantry match",
        style = MaterialTheme.typography.labelMedium,
        color = c.primary
    )
}

@Composable
private fun HubPost(
    row: JsonObject,
    userId: String,
    busy: Boolean,
    onOpen: () -> Unit,
    onFavourite: () -> Unit,
    onEditPost: () -> Unit,
    onEditRecipe: () -> Unit,
    onRemove: () -> Unit,
    compact: Boolean = false,
    onLongPress: (() -> Unit)? = null
) {
    val c = MaterialTheme.colorScheme
    if (compact) {
        Surface(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .recipeCardLongPress(onOpen = onOpen, onLongPress = onLongPress),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, c.outlineVariant),
            color = c.surface
        ) {
            Row(
                Modifier.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                RecipePhoto(row.str("image"), Modifier.size(78.dp).clip(RoundedCornerShape(12.dp)))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(row.str("title"), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(row.str("description").ifBlank { row.str("caption") }, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, color = c.onSurfaceVariant)
                    Text(String.format(java.util.Locale.US, "★ %.1f", row.number("rating")) + " · " + row.str("author", "You"), style = MaterialTheme.typography.labelSmall, color = c.primary)
                }
                if (row["showFavourite"]?.jsonPrimitive?.booleanOrNull != false && row.flag("published")) {
                    IconButton(onClick = onFavourite, enabled = !busy) {
                        Icon(Icons.Default.Bookmark, "Remove favourite", tint = c.primary)
                    }
                } else {
                    Surface(shape = RoundedCornerShape(8.dp), color = c.surfaceContainerLow) {
                        Text(
                            if (row.flag("published")) "Published" else "Private",
                            Modifier.padding(7.dp, 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = c.primary
                        )
                    }
                }
            }
        }
        return
    }

    Surface(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .recipeCardLongPress(onOpen = onOpen, onLongPress = onLongPress),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, c.outlineVariant),
        color = c.surface
    ) {
        Column {
            Box {
                RecipePhoto(row.str("image"), Modifier.fillMaxWidth().height(164.dp))
                if (row.flag("published") && row["showFavourite"]?.jsonPrimitive?.booleanOrNull != false) {
                    Surface(Modifier.align(Alignment.TopEnd).padding(8.dp), shape = CircleShape, color = c.surface) {
                        IconButton(onClick = onFavourite, enabled = !busy) {
                            Icon(
                                if (row.flag("favourite")) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                if (row.flag("favourite")) "Remove favourite" else "Add favourite",
                                tint = c.primary
                            )
                        }
                    }
                }
            }
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(row.str("title"), Modifier.weight(1f), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(String.format(java.util.Locale.US, "★ %.1f", row.number("rating")), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = c.onSurface)
                }
                val description = row.str("description").ifBlank { row.str("caption") }
                if (description.isNotBlank()) Text(cleanDisplay(description), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                if (row.flag("forYou")) RecommendationLabel(row)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(30.dp).clip(CircleShape), contentAlignment = Alignment.Center) {
                        if (row.str("avatar").isNotBlank()) RecipePhoto(row.str("avatar"), Modifier.fillMaxSize(), false)
                        else Surface(shape = CircleShape, color = c.primaryContainer, modifier = Modifier.fillMaxSize()) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(row.str("author", "Member").take(1).uppercase(), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(if (row.str("owner") == userId) "You" else row.str("author", "Member"), style = MaterialTheme.typography.labelMedium)
                        Text(row.str("createdAt").take(10), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
                    }
                    if (row["showFavourite"]?.jsonPrimitive?.booleanOrNull == false) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (row.flag("published")) c.primaryContainer else c.surfaceContainerLow
                        ) {
                            Text(
                                if (row.flag("published")) "Published" else "Private",
                                Modifier.padding(7.dp, 4.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = c.primary
                            )
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onOpen,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("View more", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        Icon(Icons.Default.ChevronRight, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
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
private fun LocalRecipeDetails(
    recipe: Recipe,
    matchInfo: RecommendedRecipeResult?,
    busy: Boolean,
    modifier: Modifier = Modifier,
    ingredients: List<DraftIngredient> = emptyList(),
    onEdit: () -> Unit,
    onPublish: () -> Unit,
    onShoppingList: () -> Unit,
    onAddIngredient: () -> Unit = onEdit,
    needs: List<JsonObject> = emptyList(),
    onMissing: (() -> Unit)? = null,
    videoUrl: String = "",
    stepTimers: List<Int?> = emptyList(),
    mealTypes: List<String> = emptyList(),
    canUseRecipe: Boolean = false,
    onUseRecipe: (() -> Unit)? = null,
    useRecipeMessage: String? = null,
    useRecipeMessageIsError: Boolean = false
) {
    val c = MaterialTheme.colorScheme
    var allSteps by rememberSaveable { mutableStateOf(false) }
    val coverPhoto = recipe.localRecipeImage?.takeIf { File(it).exists() } ?: recipe.recipeImage.orEmpty()

    Column(modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        RecipePhoto(coverPhoto, Modifier.fillMaxWidth().height(215.dp))
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(recipe.recipeName, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("by You", color = c.onSurfaceVariant)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                RatingSummary(0.0, 0)
                Text("Private recipe", style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
            }
            if (!recipe.description.isNullOrBlank()) ReadableText(recipe.description!!)
            MealTypeSummary(mealTypes)
            CookingVideoCard(url = videoUrl, previewImage = coverPhoto)
            Text("Ingredients", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (needs.isNotEmpty()) {
                RecipeIngredientNeeds(needs)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ingredients.forEach { row ->
                        val normUnit = UnitConversionHelper.canonicalUnitName(row.unit)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            RecipePhoto(
                                url = row.image.ifBlank { row.name.lowercase() },
                                modifier = Modifier.size(34.dp).clip(CircleShape),
                                recipeFallback = false
                            )
                            Text(
                                text = row.name,
                                modifier = Modifier.weight(1f),
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${row.quantity} $normUnit",
                                style = MaterialTheme.typography.bodySmall,
                                color = c.onSurfaceVariant,
                                maxLines = 1
                            )
                            Surface(
                                modifier = Modifier.width(126.dp),
                                shape = RoundedCornerShape(10.dp),
                                color = c.surfaceVariant
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Draft item",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = c.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (onMissing != null && needs.isNotEmpty()) {
                FilledTonalButton(onClick = onMissing, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Add missing ingredients") }
            }
            OutlinedButton(onClick = onAddIngredient, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Add, null)
                Spacer(Modifier.width(6.dp))
                Text("Add ingredient to recipe")
            }
            Text("Cooking steps", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            ReaderStepsViewer(
                steps = recipe.cookingSteps,
                stepTimers = stepTimers,
                sessionKey = "private:${recipe.recipeId}",
                visibleCount = if (allSteps) recipe.cookingSteps.size else 3,
                recipeTitle = recipe.recipeName
            )
            if (recipe.cookingSteps.size > 3) {
                TextButton(onClick = { allSteps = !allSteps }) {
                    Text(if (allSteps) "Show fewer steps" else "Show all ${recipe.cookingSteps.size} steps")
                }
            }
            if (onUseRecipe != null) {
                Button(
                    onClick = onUseRecipe,
                    enabled = !busy && canUseRecipe,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.Restaurant, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Use this recipe", fontWeight = FontWeight.Bold)
                }
                if (!canUseRecipe) {
                    Text(
                        "All ingredients must be available in your pantry to use this recipe.",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onSurfaceVariant
                    )
                }
                useRecipeMessage?.let { msg ->
                    Text(
                        msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (useRecipeMessageIsError) c.error else Color(0xFF278653),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
internal fun SmartPantrySectionHeader(
    title: String,
    showBack: Boolean,
    onBack: (() -> Unit)?,
    action: @Composable (() -> Unit)? = null
) {
    Column {
        Box(Modifier.fillMaxWidth().height(46.dp), contentAlignment = Alignment.Center) {
            androidx.compose.foundation.Image(
                androidx.compose.ui.res.painterResource(com.example.smartpantry.R.drawable.smartpantry_logo_horizontal),
                "SmartPantry",
                Modifier.width(190.dp).height(38.dp),
                contentScale = ContentScale.Fit
            )
        }
        if (title.isNotBlank()) Row(Modifier.fillMaxWidth().padding(start = if (showBack) 4.dp else 18.dp, end = 6.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (showBack && onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, maxLines = 2)
            Row(verticalAlignment = Alignment.CenterVertically) { action?.invoke() }
        }
    }
}

@Composable
internal fun RecipePhoto(url: String, modifier: Modifier, recipeFallback: Boolean = true) {
    val c = MaterialTheme.colorScheme
    val drawable = if (url.contains("://") || url.startsWith("/")) null else when (url.substringAfterLast('/').substringBeforeLast('.')) {
        "home_eggs", "eggs" -> com.example.smartpantry.R.drawable.home_eggs
        "home_tomatoes", "tomatoes" -> com.example.smartpantry.R.drawable.home_tomatoes
        "ingredient_milk", "milk", "fresh milk" -> com.example.smartpantry.R.drawable.ingredient_milk
        "ingredient_onion", "onion" -> com.example.smartpantry.R.drawable.ingredient_onion
        "ingredient_rice", "rice", "white rice" -> com.example.smartpantry.R.drawable.ingredient_rice
        "ingredient_orange", "orange" -> com.example.smartpantry.R.drawable.ingredient_orange
        else -> null
    }
    Box(modifier.background(c.surfaceVariant), contentAlignment = Alignment.Center) {
        if (drawable != null) {
            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(drawable), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            return@Box
        }
        Icon(
            if (recipeFallback) Icons.Default.RestaurantMenu else Icons.Default.Eco,
            null,
            tint = c.primary,
            modifier = Modifier.size(36.dp)
        )
        if (url.isNotBlank()) AsyncImage(
            model = if (url.startsWith("/")) File(url) else url,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun EmptyCommunity(title: String, message: String, icon: ImageVector) {
    val c = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 34.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            Modifier
                .size(68.dp)
                .background(c.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, tint = c.primary, modifier = Modifier.size(30.dp)) }
        Text(title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
        Text(message, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
    }
}

@Composable
private fun RatingSummary(rating: Double, count: Long) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(Icons.Default.Star, null, tint = Color(0xFFF5B921), modifier = Modifier.size(18.dp))
        Text(
            String.format(java.util.Locale.US, "%.1f (%d)", if (count == 0L) 0.0 else rating, count),
            style = MaterialTheme.typography.labelLarge
        )
    }
}

@Composable
private fun RecipeDetails(
    data: JsonObject,
    userId: String,
    busy: Boolean,
    modifier: Modifier,
    onFavourite: (JsonObject) -> Unit,
    onReviews: () -> Unit,
    onMissing: () -> Unit,
    onShoppingList: () -> Unit,
    onCaption: (JsonObject) -> Unit,
    onEdit: (JsonObject) -> Unit,
    onUnpublish: (JsonObject) -> Unit,
    canUseRecipe: Boolean = false,
    onUseRecipe: (() -> Unit)? = null,
    useRecipeMessage: String? = null,
    useRecipeMessageIsError: Boolean = false
) {
    val c = MaterialTheme.colorScheme
    val post = data["post"]!!.jsonObject
    var allSteps by rememberSaveable { mutableStateOf(false) }
    val coverPhoto = post.str("image")
    Column(modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        RecipePhoto(coverPhoto, Modifier.fillMaxWidth().height(215.dp))
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(post.str("title"), Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("by ${post.str("author")}", style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onReviews),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                RatingSummary(post.number("rating"), post.long("ratingCount"))
                Text("${post.long("commentCount")} comments ›", color = c.primary, style = MaterialTheme.typography.labelLarge)
            }
            val description = post.str("description").ifBlank { post.str("caption") }
            if (description.isNotBlank()) ReadableText(description)
            MealTypeSummary(data.words("mealTypes"))
            CookingVideoCard(url = data.str("videoUrl").ifBlank { post.str("videoUrl") }, previewImage = coverPhoto)
            HorizontalDivider(color = c.outlineVariant)
            Text("Ingredients", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            RecipeIngredientNeeds(data.rows("ingredients"))
            FilledTonalButton(onClick = onMissing, enabled = !busy, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                Icon(Icons.Default.AddShoppingCart, null)
                Spacer(Modifier.width(8.dp))
                Text("Add missing ingredients")
            }
            Text("Cooking steps", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            val steps = data.words("steps")
            ReaderStepsViewer(
                steps = steps,
                stepTimers = (data["stepTimers"] as? JsonArray)?.map { it.jsonPrimitive.intOrNull }.orEmpty(),
                sessionKey = "post:${post.long("id")}",
                visibleCount = if (allSteps) steps.size else 3,
                recipeTitle = post.str("title")
            )
            if (steps.size > 3) {
                TextButton(onClick = { allSteps = !allSteps }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (allSteps) "Show fewer steps" else "Show all ${steps.size} steps")
                }
            }
            if (onUseRecipe != null) {
                Button(
                    onClick = onUseRecipe,
                    enabled = !busy && canUseRecipe,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.Restaurant, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Use this recipe", fontWeight = FontWeight.Bold)
                }
                if (!canUseRecipe) {
                    Text(
                        "All ingredients must be available in your pantry to use this recipe.",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onSurfaceVariant
                    )
                }
                useRecipeMessage?.let { msg ->
                    Text(
                        msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (useRecipeMessageIsError) c.error else Color(0xFF278653),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun RecipeIngredientNeeds(rows: List<JsonObject>) {
    val c = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { row ->
            val rawUnit = row.str("unit")
            val normUnit = UnitConversionHelper.canonicalUnitName(rawUnit)
            val reqQty = row.number("quantity")
            val stockQty = row.number("stock")
            val stockUnit = row.str("stockUnit").ifBlank { row.str("pantryUnit") }
            val defaultUnitQty = row["defaultUnitQuantity"]?.jsonPrimitive?.doubleOrNull

            val eval = if (stockUnit.isNotBlank()) {
                UnitConversionHelper.evaluateAgainstInventory(
                    requiredQty = reqQty,
                    requiredUnit = rawUnit,
                    inventoryQty = stockQty,
                    inventoryUnit = stockUnit,
                    defaultUnitQuantity = defaultUnitQty
                )
            } else {
                null
            }

            val isComparable = eval?.comparable ?: row.flag("comparable")
            val missing = eval?.missingInReqUnit ?: row.number("missing")
            val isSufficient = eval?.sufficient ?: (stockQty >= reqQty)

            val (badgeText, badgeBg, badgeFg) = when {
                !isComparable -> Triple("Check unit", c.surfaceVariant, c.onSurfaceVariant)
                missing > 1e-6 -> Triple("Missing ${quantityText(missing)} $normUnit", c.errorContainer, c.onErrorContainer)
                isSufficient -> Triple("Available", c.primaryContainer, c.primary)
                else -> Triple("On list", c.secondaryContainer, c.onSecondaryContainer)
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    RecipePhoto(
                        url = row.str("image").ifBlank { row.str("name").lowercase() },
                        modifier = Modifier.size(34.dp).clip(CircleShape),
                        recipeFallback = false
                    )
                    Text(
                        text = row.str("name"),
                        modifier = Modifier.weight(1f),
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${quantityText(reqQty)} $normUnit",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onSurfaceVariant,
                        maxLines = 1
                    )
                    Surface(
                        modifier = Modifier.width(126.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = badgeBg
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = badgeFg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (row.number("inList") > 0) {
                    Text(
                        text = "${quantityText(row.number("inList"))} $normUnit already on your shopping list",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.onSurfaceVariant,
                        modifier = Modifier.padding(start = 44.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecipeEditor(
    vm: CommunityViewModel,
    modifier: Modifier,
    initialAddIngredient: Boolean = false,
    onSaved: (Long) -> Unit
) {
    val draft by vm.draft.collectAsState()
    val busy by vm.busy.collectAsState()
    val catalog by vm.catalog.collectAsState()
    var helperVisible by rememberSaveable { mutableStateOf(false) }
    val draftError by vm.error.collectAsState()
    var resolvingIngredient by rememberSaveable { mutableIntStateOf(-1) }
    var pickingIngredient by rememberSaveable { mutableStateOf(initialAddIngredient) }
    var ingredientQuery by rememberSaveable { mutableStateOf("") }
    var ingredientExpanded by rememberSaveable { mutableStateOf(true) }
    var selectedIngredient by rememberSaveable { mutableLongStateOf(0L) }
    var ingredientName by rememberSaveable { mutableStateOf("") }
    var ingredientQuantity by rememberSaveable { mutableStateOf("1") }
    var ingredientUnit by rememberSaveable { mutableStateOf("pcs") }
    var ingredientImage by rememberSaveable { mutableStateOf("") }
    var creatingIngredient by rememberSaveable { mutableStateOf(false) }
    var newIngredientName by rememberSaveable { mutableStateOf("") }
    var newIngredientCategory by rememberSaveable { mutableStateOf("Other") }
    var newIngredientUnit by rememberSaveable { mutableStateOf("pcs") }
    var newIngredientImage by rememberSaveable { mutableStateOf("") }
    var editingIngredient by rememberSaveable { mutableIntStateOf(-1) }
    var fieldError by rememberSaveable { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmHide by remember { mutableStateOf(false) }
    var photos by rememberSaveable { mutableStateOf(false) }
    var cameraUri by rememberSaveable { mutableStateOf("") }
    var photoError by rememberSaveable { mutableStateOf("") }
    var uploadingVideo by rememberSaveable { mutableStateOf(false) }
    var videoUploadError by rememberSaveable { mutableStateOf("") }
    var pendingLocalVideoUri by remember { mutableStateOf<Uri?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val c = MaterialTheme.colorScheme

    val ingredientGallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.ingredientPhoto(uri) { newIngredientImage = it }
    }
    val ingredientCamera = com.example.smartpantry.hardware.rememberCameraCapture { uri ->
        vm.ingredientPhoto(uri) { newIngredientImage = it }
    }
    val localVideoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            pendingLocalVideoUri = uri
            videoUploadError = ""
            vm.editDraft(draft.copy(videoUrl = uri.toString()))
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.photo(uri)
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        if (success && cameraUri.isNotBlank()) vm.photo(Uri.parse(cameraUri))
        cameraUri = ""
    }

    val dietaryMode = DietaryCheckHelper.resolve(draft.vegan, draft.dietary)
    val selectedCatalogRow = catalog.firstOrNull { it.long("id") == selectedIngredient }
    val conflictNames = remember(dietaryMode, draft.ingredients, catalog) {
        if (dietaryMode == DietaryMode.UNSPECIFIED) emptySet()
        else draft.ingredients.mapNotNull { ing ->
            val catRow = catalog.firstOrNull { it.long("id") == ing.id }
            val candidate = catRow ?: buildJsonObject {
                put("name", ing.name)
                put("category", "")
            }
            if (DietaryCheckHelper.isBlocked(dietaryMode, candidate)) ing.name else null
        }.toSet()
    }

    fun submitRecipeSave() {
        if (busy || uploadingVideo || draft.unresolved.isNotEmpty() || conflictNames.isNotEmpty()) return
        val localUri = pendingLocalVideoUri ?: draft.videoUrl.trim().takeIf {
            it.startsWith("content://", ignoreCase = true) || it.startsWith("file://", ignoreCase = true)
        }?.let(Uri::parse)

        if (localUri != null) {
            uploadingVideo = true
            videoUploadError = ""
            scope.launch {
                CloudVideoUploader.uploadVideo(context, localUri)
                    .onSuccess { cloudUrl ->
                        pendingLocalVideoUri = null
                        vm.editDraft(draft.copy(videoUrl = cloudUrl))
                        uploadingVideo = false
                        if (draft.wasPublished && !draft.publish) confirmHide = true else vm.saveDraft(onSaved)
                    }
                    .onFailure { err ->
                        uploadingVideo = false
                        videoUploadError = err.message ?: "Failed to upload video to Supabase."
                    }
            }
        } else {
            if (draft.wasPublished && !draft.publish) confirmHide = true else vm.saveDraft(onSaved)
        }
    }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (draft.source.isNotBlank()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = c.primaryContainer
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.AutoAwesome, null, tint = c.onPrimaryContainer, modifier = Modifier.size(18.dp))
                    Text(
                        draft.source,
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onPrimaryContainer
                    )
                }
            }
        }

        // 1. Photo & Title Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = c.surface,
            border = BorderStroke(1.dp, c.outlineVariant)
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.size(92.dp)) {
                    RecipePhoto(
                        draft.image,
                        Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(16.dp))
                    )
                    FilledIconButton(
                        onClick = { photos = true },
                        enabled = !busy && !uploadingVideo,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(36.dp)
                    ) {
                        Icon(Icons.Default.PhotoCamera, "Change recipe photo", modifier = Modifier.size(18.dp))
                    }
                }

                OutlinedTextField(
                    value = draft.title,
                    onValueChange = { vm.editDraft(draft.copy(title = it.take(150))) },
                    label = { Text("Recipe title *") },
                    placeholder = { Text("e.g. Spicy Garlic Noodles") },
                    supportingText = { Text("${draft.title.length}/150") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                )
            }
        }

        // 2. Publishing, Recipe Tags & AI Assist Card (AI Assist replaces Description position)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = c.surface,
            border = BorderStroke(1.dp, c.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(c.surfaceVariant.copy(alpha = 0.55f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Publish to community", fontWeight = FontWeight.SemiBold)
                        Text(
                            if (draft.publish) "Visible to other users" else "Only visible in My recipes",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = draft.publish,
                        onCheckedChange = { vm.editDraft(draft.copy(publish = it)) },
                        enabled = !busy && !uploadingVideo
                    )
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.weight(1f)) {
                        UnitDropdown(
                            label = "Cuisine",
                            value = draft.cuisine.ifBlank { "Unspecified" },
                            options = listOf("Unspecified", "Malaysian", "Malay", "Chinese", "Indian", "Asian", "Western"),
                            enabled = !busy && !uploadingVideo
                        ) {
                            vm.editDraft(
                                draft.copy(
                                    cuisine = if (it == "Unspecified") "" else it,
                                    category = if (it == "Unspecified") "Unspecified" else it
                                )
                            )
                        }
                    }
                    Box(Modifier.weight(1f)) {
                        UnitDropdown(
                            label = "Dietary",
                            value = if (draft.vegan) "Vegan" else draft.dietary,
                            options = listOf("Unspecified", "Halal", "Vegetarian", "Vegan"),
                            enabled = !busy && !uploadingVideo
                        ) {
                            vm.editDraft(draft.copy(dietary = it, vegan = it == "Vegan"))
                        }
                    }
                }

                if (conflictNames.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = c.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.WarningAmber, null, tint = c.onErrorContainer, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Remove or replace conflicting ingredients: ${conflictNames.joinToString(", ")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = c.onErrorContainer
                            )
                        }
                    }
                }

                MealTypeSelector(
                    selected = draft.mealTypes,
                    onChange = { vm.editDraft(draft.copy(mealTypes = it)) },
                    enabled = !busy && !uploadingVideo
                )

                UnitDropdown(
                    label = "Dish type",
                    value = draft.dishType.ifBlank { "Unspecified" },
                    options = listOf("Unspecified", "Rice dishes", "Noodles", "Light meals", "Desserts"),
                    enabled = !busy && !uploadingVideo
                ) {
                    vm.editDraft(draft.copy(dishType = if (it == "Unspecified") "" else it))
                }

                FilledTonalButton(
                    onClick = { vm.clearError(); helperVisible = true },
                    enabled = !busy && !uploadingVideo,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.AutoAwesome, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("AI Assist")
                }
            }
        }

        // 3. Ingredients Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = c.surface,
            border = BorderStroke(1.dp, c.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Ingredients", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = c.surfaceVariant
                    ) {
                        Text(
                            "${draft.ingredients.size}/50",
                            style = MaterialTheme.typography.labelMedium,
                            color = c.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                if (draft.unresolved.isNotEmpty()) {
                    Surface(shape = RoundedCornerShape(14.dp), color = c.errorContainer) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("${draft.unresolved.size} ingredient(s) need a match", fontWeight = FontWeight.Bold, color = c.onErrorContainer)
                            Text(
                                "Match each row to an existing ingredient or create a catalogue entry.",
                                style = MaterialTheme.typography.bodySmall,
                                color = c.onErrorContainer
                            )
                            draft.unresolved.forEachIndexed { index, row ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(row.name, fontWeight = FontWeight.Medium)
                                        Text("${row.quantity} ${UnitConversionHelper.canonicalUnitName(row.unit)}", style = MaterialTheme.typography.labelMedium)
                                    }
                                    TextButton(onClick = {
                                        resolvingIngredient = index
                                        editingIngredient = -1
                                        ingredientQuery = row.name
                                        selectedIngredient = 0
                                        ingredientName = ""
                                        ingredientQuantity = row.quantity
                                        ingredientUnit = UnitConversionHelper.canonicalUnitName(row.unit)
                                        ingredientImage = ""
                                        fieldError = ""
                                        ingredientExpanded = true
                                        pickingIngredient = true
                                    }) { Text("Match") }
                                }
                            }
                        }
                    }
                }

                if (draft.ingredients.isEmpty() && draft.unresolved.isEmpty()) {
                    Text(
                        "No ingredients added yet. Tap below to pick or create one.",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onSurfaceVariant
                    )
                }

                draft.ingredients.forEachIndexed { index, row ->
                    val normUnit = UnitConversionHelper.canonicalUnitName(row.unit)
                    val hasConflict = row.name in conflictNames
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (hasConflict) c.errorContainer.copy(alpha = 0.45f) else c.surfaceVariant.copy(alpha = 0.6f),
                        border = BorderStroke(1.dp, if (hasConflict) c.error else c.outlineVariant)
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(row.name, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(
                                    if (hasConflict) "${row.quantity} $normUnit · Restricted by dietary"
                                    else "${row.quantity} $normUnit",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (hasConflict) c.error else c.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = {
                                resolvingIngredient = -1
                                editingIngredient = index
                                selectedIngredient = row.id
                                ingredientName = row.name
                                ingredientQuantity = row.quantity
                                ingredientUnit = normUnit
                                ingredientImage = row.image
                                fieldError = ""
                                ingredientExpanded = true
                                pickingIngredient = true
                            }) { Icon(Icons.Default.Edit, "Edit ${row.name}", Modifier.size(19.dp)) }
                            IconButton(onClick = {
                                vm.editDraft(draft.copy(ingredients = draft.ingredients.filterIndexed { i, _ -> i != index }))
                            }) { Icon(Icons.Default.DeleteOutline, "Remove ${row.name}", Modifier.size(19.dp)) }
                        }
                    }
                }

                OutlinedButton(
                    onClick = {
                        resolvingIngredient = -1
                        editingIngredient = -1
                        selectedIngredient = 0
                        ingredientQuery = ""
                        ingredientName = ""
                        ingredientQuantity = "1"
                        ingredientUnit = "pcs"
                        fieldError = ""
                        ingredientExpanded = true
                        pickingIngredient = true
                    },
                    enabled = draft.ingredients.size + draft.unresolved.size < 50 && !busy && !uploadingVideo,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Add, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Add ingredient")
                }
            }
        }

        // 4. Cooking Video Card (icon beside text field; uploads to Supabase when saving)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = c.surface,
            border = BorderStroke(1.dp, c.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Cooking video", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = draft.videoUrl,
                        onValueChange = {
                            videoUploadError = ""
                            pendingLocalVideoUri = null
                            vm.editDraft(draft.copy(videoUrl = it.trim().take(2048)))
                        },
                        modifier = Modifier.weight(1f),
                        label = { Text("Video URL or picked file (optional)") },
                        placeholder = { Text("https://youtu.be/… or tap icon to pick") },
                        leadingIcon = { Icon(Icons.Default.VideoLibrary, null) },
                        supportingText = {
                            Text(
                                videoUploadError.ifBlank {
                                    "Paste a link or tap the video icon to select a video (uploaded on save)."
                                }
                            )
                        },
                        singleLine = true,
                        isError = videoUploadError.isNotBlank() ||
                                (draft.videoUrl.isNotBlank() && !isPlayableRecipeVideo(draft.videoUrl)),
                        shape = RoundedCornerShape(12.dp)
                    )
                    FilledTonalIconButton(
                        onClick = { localVideoPicker.launch("video/*") },
                        enabled = !busy && !uploadingVideo,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.VideoFile,
                            contentDescription = "Select cooking video"
                        )
                    }
                }
            }
        }

        // 5. Description Card (placed below Cooking video)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = c.surface,
            border = BorderStroke(1.dp, c.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = draft.description,
                    onValueChange = { vm.editDraft(draft.copy(description = cleanInput(it, 5000, 8))) },
                    label = { Text("Description (optional)") },
                    placeholder = { Text("Short note about flavor, prep tips, or serving style...") },
                    supportingText = { Text("${draft.description.length}/5000") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 5,
                    shape = RoundedCornerShape(12.dp)
                )
            }
        }

        // 6. Cooking Steps Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = c.surface,
            border = BorderStroke(1.dp, c.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AuthorStepsEditor(draft.steps, draft.stepTimers, !busy && !uploadingVideo) { newSteps, newTimers ->
                    vm.editDraft(draft.copy(steps = newSteps, stepTimers = newTimers))
                }
                Text(
                    "Timers are optional. For AI drafts, review each step and add a timer only where needed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.onSurfaceVariant
                )
            }
        }

        if (!helperVisible && !creatingIngredient) {
            draftError?.let {
                Surface(shape = RoundedCornerShape(12.dp), color = c.errorContainer) {
                    Text(
                        it,
                        color = c.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        Button(
            onClick = ::submitRecipeSave,
            enabled = !busy && !uploadingVideo && draft.unresolved.isEmpty() && conflictNames.isEmpty(),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp),
            shape = RoundedCornerShape(14.dp)
        ) {
            if (uploadingVideo) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("Uploading video...", fontWeight = FontWeight.Bold)
            } else {
                Text(
                    if (draft.recipeId > 0) "Save changes" else if (draft.publish) "Publish recipe" else "Save recipe",
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (draft.recipeId > 0) {
            OutlinedButton(
                onClick = { confirmDelete = true },
                enabled = !busy && !uploadingVideo,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = c.error),
                border = BorderStroke(1.dp, c.error.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Default.DeleteOutline, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Delete recipe")
            }
        }

        Text(
            if (draft.publish) "Your recipe will be visible in the community." else "Your recipe is private until you publish it.",
            style = MaterialTheme.typography.bodySmall,
            color = c.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp)
        )
    }

    if (confirmHide) AlertDialog(
        onDismissRequest = { confirmHide = false },
        title = { Text("Hide recipe from community?") },
        text = { Text("It will remain in My recipes. Existing comments, ratings and favourites are kept.") },
        confirmButton = { TextButton(onClick = { confirmHide = false; vm.saveDraft(onSaved) }) { Text("Hide recipe") } },
        dismissButton = { TextButton(onClick = { confirmHide = false }) { Text("Cancel") } }
    )
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete recipe permanently?") },
        text = { Text("This also deletes its community post, comments, ratings and favourites. This cannot be undone.") },
        confirmButton = {
            TextButton(onClick = {
                confirmDelete = false
                vm.deletePersonal(draft.recipeId) {
                    onSaved(0)
                }
            }) { Text("Delete", color = c.error) }
        },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
    )
    if (helperVisible) com.example.smartpantry.Ai.RecipeAiAssistantDialog(
        draft = draft,
        catalog = catalog,
        onDismiss = { helperVisible = false; vm.clearError() },
        onApply = { generated -> vm.editDraft(generated.copy(recipeId = draft.recipeId, image = draft.image, videoUrl = draft.videoUrl, publish = draft.publish, wasPublished = draft.wasPublished)); helperVisible = false }
    )
    if (photos) ModalBottomSheet(onDismissRequest = { photos = false }) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Recipe photo", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            FilledTonalButton(
                onClick = {
                    photos = false
                    gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                modifier = Modifier.fillMaxWidth()
            ) { Icon(Icons.Default.PhotoLibrary, null); Spacer(Modifier.width(8.dp)); Text("Choose from gallery") }
            OutlinedButton(
                onClick = {
                    photos = false
                    try {
                        val file = File(context.cacheDir, "community_camera_${UUID.randomUUID()}.jpg")
                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                        cameraUri = uri.toString()
                        camera.launch(uri)
                    } catch (_: Exception) {
                        photoError = "Unable to open camera. Check the FileProvider cache path, or choose from gallery."
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Icon(Icons.Default.PhotoCamera, null); Spacer(Modifier.width(8.dp)); Text("Take photo") }
            if (draft.image.isNotBlank()) TextButton(onClick = { vm.editDraft(draft.copy(image = "")); photos = false }) {
                Icon(Icons.Default.DeleteOutline, null)
                Text("Remove photo")
            }
        }
    }
    if (photoError.isNotBlank()) AlertDialog(
        onDismissRequest = { photoError = "" },
        title = { Text("Photo unavailable") },
        text = { Text(photoError) },
        confirmButton = { TextButton(onClick = { photoError = "" }) { Text("OK") } }
    )
    if (creatingIngredient) com.example.smartpantry.ui.theme.CustomIngredientSheet(
        name = newIngredientName,
        onName = { newIngredientName = it; vm.clearError() },
        unit = newIngredientUnit,
        onUnit = { newIngredientUnit = it; vm.clearError() },
        units = recipeUnits,
        busy = busy,
        error = draftError,
        explanation = "Creates or selects your ingredient catalogue entry. Pantry stock is unchanged.",
        onDismiss = { vm.clearError(); creatingIngredient = false },
        onConfirm = {
            vm.createRecipeIngredient(newIngredientName, newIngredientUnit, newIngredientCategory, newIngredientImage) { created ->
                selectedIngredient = created.id
                ingredientName = created.name
                ingredientQuery = created.name
                ingredientImage = created.image
                if (resolvingIngredient < 0) ingredientUnit = UnitConversionHelper.canonicalUnitName(created.unit)
                ingredientExpanded = false
                creatingIngredient = false
            }
        },
        extra = {
            com.example.smartpantry.ui.theme.IngredientPhotoActions(
                newIngredientImage,
                busy,
                onCamera = { try { ingredientCamera() } catch (_: Exception) { photoError = "Camera could not open. Try Photos or check camera availability." } },
                onPhotos = { ingredientGallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                onRemove = { newIngredientImage = "" }
            )
            UnitDropdown(
                "Category",
                newIngredientCategory,
                listOf(
                    "Vegetable", "Fruit", "Meat", "Poultry", "Seafood",
                    "Dairy & Eggs", "Grains & Noodles", "Legumes & Nuts",
                    "Oils & Fats", "Spices & Herbs", "Condiments & Sauces",
                    "Baking & Sweeteners", "Canned & Jarred", "Frozen Foods",
                    "Beverages", "Other"
                ),
                !busy
            ) { newIngredientCategory = it }
        }
    )
    if (pickingIngredient && !creatingIngredient) {
        ModalBottomSheet(onDismissRequest = { pickingIngredient = false }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    if (editingIngredient >= 0) "Edit ingredient" else "Add ingredient",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                if (dietaryMode != DietaryMode.UNSPECIFIED) {
                    val dietLabel = when (dietaryMode) {
                        DietaryMode.HALAL -> "Halal"
                        DietaryMode.VEGETARIAN -> "Vegetarian"
                        DietaryMode.VEGAN -> "Vegan"
                        DietaryMode.UNSPECIFIED -> ""
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = c.secondaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "$dietLabel dietary is enabled: restricted ingredients cannot be selected.",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.onSecondaryContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
                if (editingIngredient < 0) {
                    com.example.smartpantry.ui.theme.IngredientPickerField(
                        query = ingredientQuery,
                        onQuery = {
                            ingredientQuery = it
                            selectedIngredient = 0
                            fieldError = ""
                            ingredientExpanded = true
                        },
                        expanded = ingredientExpanded,
                        onExpanded = { ingredientExpanded = it },
                        choices = catalog.map {
                            com.example.smartpantry.ui.theme.IngredientChoice(
                                it.long("id").toString(),
                                it.str("name")
                            )
                        },
                        selectedKey = selectedIngredient.takeIf { it > 0 }?.toString(),
                        enabled = !busy,
                        onSelect = { choice ->
                            catalog.firstOrNull { it.long("id").toString() == choice.key }?.let { row ->
                                if (DietaryCheckHelper.isBlocked(dietaryMode, row)) {
                                    selectedIngredient = 0L
                                    ingredientName = ""
                                    ingredientImage = ""
                                    ingredientExpanded = false
                                    fieldError = DietaryCheckHelper.errorText(dietaryMode, row.str("name"))
                                } else {
                                    fieldError = ""
                                    selectedIngredient = row.long("id")
                                    ingredientName = row.str("name")
                                    ingredientQuery = ingredientName
                                    ingredientImage = row.str("image")
                                    if (resolvingIngredient < 0) {
                                        ingredientUnit = UnitConversionHelper.canonicalUnitName(row.str("unit"))
                                            .takeIf { it in recipeUnits } ?: "pcs"
                                    }
                                    ingredientExpanded = false
                                }
                            }
                        },
                        onCustom = {
                            vm.clearError()
                            newIngredientName = ingredientQuery.trim().take(50)
                            newIngredientUnit = UnitConversionHelper.canonicalUnitName(ingredientUnit)
                            newIngredientCategory = "Other"
                            newIngredientImage = ""
                            creatingIngredient = true
                        },
                        thumbnail = { choice ->
                            val row = catalog.first { it.long("id").toString() == choice.key }
                            RecipePhoto(
                                row.str("image").ifBlank { choice.name.lowercase() },
                                Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)),
                                false
                            )
                        }
                    )
                }
                if (selectedIngredient > 0) Text("Selected: $ingredientName", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                    OutlinedTextField(
                        value = ingredientQuantity,
                        onValueChange = { ingredientQuantity = it.take(12) },
                        label = { Text("Quantity") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    )
                    Box(Modifier.weight(1f)) {
                        UnitDropdown("Unit", UnitConversionHelper.canonicalUnitName(ingredientUnit), recipeUnits) {
                            ingredientUnit = UnitConversionHelper.canonicalUnitName(it)
                        }
                    }
                }
                if (fieldError.isNotBlank()) Text(fieldError, color = c.error, style = MaterialTheme.typography.bodySmall)
                Button(
                    onClick = {
                        val rawValue = ingredientQuantity.toDoubleOrNull()
                        val canonicalPickedUnit = UnitConversionHelper.canonicalUnitName(ingredientUnit)

                        val processedValue: Double? = if (rawValue != null && rawValue.isFinite()) {
                            if (canonicalPickedUnit in listOf("pcs", "bag", "carton", "bunch")) {
                                String.format(java.util.Locale.US, "%.3f", rawValue).toDouble()
                            } else {
                                rawValue
                            }
                        } else {
                            null
                        }

                        val duplicate = draft.ingredients.firstOrNull {
                            it.id == selectedIngredient &&
                                    UnitConversionHelper.canonicalUnitName(it.unit) == canonicalPickedUnit
                        } ?: draft.ingredients.firstOrNull { it.id == selectedIngredient }

                        val combined = if (resolvingIngredient >= 0 && duplicate != null && processedValue != null) {
                            UnitConversionHelper.convert(processedValue, canonicalPickedUnit, duplicate.unit)
                                ?.let { duplicate.quantity.toBigDecimalOrNull()?.add(java.math.BigDecimal.valueOf(it)) }
                        } else null

                        val candidateRow = selectedCatalogRow ?: buildJsonObject {
                            put("name", ingredientName)
                            put("category", "")
                        }
                        val blockedByDiet = dietaryMode != DietaryMode.UNSPECIFIED &&
                                DietaryCheckHelper.isBlocked(dietaryMode, candidateRow)

                        fieldError = when {
                            selectedIngredient <= 0L -> "Select an ingredient."
                            blockedByDiet -> DietaryCheckHelper.errorText(dietaryMode, ingredientName)
                            processedValue == null || processedValue <= 0.0 || processedValue > 1_000_000.0 ->
                                "Enter a positive quantity up to 1,000,000."
                            editingIngredient < 0 && duplicate != null && resolvingIngredient < 0 ->
                                "Already in this recipe. Edit its existing quantity."
                            combined != null && combined > java.math.BigDecimal("1000000") ->
                                "The combined quantity exceeds 1,000,000."
                            else -> ""
                        }

                        if (fieldError.isEmpty() && processedValue != null) {
                            val formattedQty = if (canonicalPickedUnit in listOf("pcs", "bag", "carton", "bunch")) {
                                java.math.BigDecimal.valueOf(processedValue).stripTrailingZeros().toPlainString()
                            } else {
                                ingredientQuantity.trim()
                            }
                            val row = DraftIngredient(
                                id = selectedIngredient,
                                name = ingredientName,
                                quantity = formattedQty,
                                unit = canonicalPickedUnit,
                                image = ingredientImage
                            )
                            val ingredients = when {
                                duplicate != null && combined != null -> draft.ingredients.map {
                                    if (it.id == selectedIngredient) {
                                        it.copy(quantity = combined.stripTrailingZeros().toPlainString())
                                    } else {
                                        it
                                    }
                                }
                                editingIngredient >= 0 -> draft.ingredients.mapIndexed { i, old ->
                                    if (i == editingIngredient) row else old
                                }
                                else -> draft.ingredients + row
                            }
                            vm.editDraft(
                                draft.copy(
                                    ingredients = ingredients,
                                    unresolved = draft.unresolved.filterIndexed { i, _ -> i != resolvingIngredient }
                                )
                            )
                            pickingIngredient = false
                            resolvingIngredient = -1
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp),
                    shape = RoundedCornerShape(12.dp)
                ) { Text(if (editingIngredient >= 0) "Save ingredient" else "Add ingredient") }
            }
        }
    }
}

@Composable
internal fun UnitDropdown(label: String, value: String, options: List<String>, enabled: Boolean = true, onSelected: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(
            onClick = { expanded = true },
            enabled = enabled,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp),
            contentPadding = PaddingValues(start = 12.dp, end = 6.dp)
        ) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value, style = MaterialTheme.typography.bodyLarge)
            }
            Icon(Icons.Default.ExpandMore, "Choose $label", Modifier.size(32.dp))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(option) }, onClick = { onSelected(option); expanded = false })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecipeReviews(data: JsonObject, vm: CommunityViewModel, modifier: Modifier, focusCommentId: Long = 0) {
    val post = data["post"]!!.jsonObject
    val busy by vm.busy.collectAsState()
    val c = MaterialTheme.colorScheme
    var editor by rememberSaveable { mutableStateOf(false) }
    var commentId by rememberSaveable { mutableLongStateOf(0) }
    var text by rememberSaveable { mutableStateOf("") }
    var rating by rememberSaveable { mutableIntStateOf(0) }
    var commentRequest by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
    var deleteId by rememberSaveable { mutableLongStateOf(0) }
    val myRating = data.long("myRating").toInt()
    val reviewScroll = rememberLazyListState()
    LaunchedEffect(focusCommentId, data) {
        val index = data.rows("comments").indexOfFirst { it.long("id") == focusCommentId }
        if (focusCommentId > 0 && index >= 0) reviewScroll.animateScrollToItem(index + 3)
    }
    LazyColumn(
        modifier, state = reviewScroll,
        contentPadding = PaddingValues(18.dp, 12.dp, 18.dp, 30.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RecipePhoto(post.str("image"), Modifier.size(80.dp).clip(RoundedCornerShape(14.dp)))
                Column(Modifier.weight(1f)) {
                    Text(post.str("title"), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Text("${post.long("commentCount")} comments", color = c.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        String.format(java.util.Locale.US, "%.1f", post.number("rating")),
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold
                    )
                    RatingSummary(post.number("rating"), post.long("ratingCount"))
                }
            }
        }
        item {
            Surface(shape = RoundedCornerShape(18.dp), color = c.surfaceVariant) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (myRating > 0) "Your rating · $myRating / 5" else "How was this recipe?", fontWeight = FontWeight.Bold)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        (1..5).forEach { value ->
                            IconButton(onClick = { rating = value }, enabled = !busy) {
                                Icon(
                                    if (value <= (if (rating > 0) rating else myRating)) Icons.Default.Star else Icons.Default.StarBorder,
                                    "$value stars",
                                    tint = Color(0xFFF5B921),
                                    modifier = Modifier.size(31.dp)
                                )
                            }
                        }
                    }
                    Button(
                        onClick = { vm.action("rating", post.long("id"), buildJsonObject { put("value", rating) }) { rating = 0 } },
                        enabled = rating in 1..5 && !busy,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) { Text(if (myRating > 0) "Update rating" else "Submit rating") }
                }
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Community comments", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                TextButton(onClick = { commentId = 0; text = ""; editor = true }, enabled = !busy) {
                    Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                    Text("Comment")
                }
            }
        }
        if (data.rows("comments").isEmpty()) item {
            EmptyCommunity("Start the conversation", "Share a helpful tip or tell others how your cooking went.", Icons.Default.ChatBubbleOutline)
        }
        items(data.rows("comments"), key = { it.long("id") }) { row ->
            var menuOpen by remember { mutableStateOf(false) }
            Surface(shape = RoundedCornerShape(16.dp), border = BorderStroke(if (row.long("id") == focusCommentId) 2.dp else 1.dp, if (row.long("id") == focusCommentId) c.primary else c.outlineVariant), color = c.surface) {
                Column(Modifier.padding(horizontal = 13.dp).padding(top = 4.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        Box(
                            Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(c.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            if (row.str("avatar").isNotBlank()) AsyncImage(
                                model = row.str("avatar"),
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            ) else Text(row.str("author").take(1).uppercase(), fontWeight = FontWeight.Bold, color = c.primary)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(row.str("author"), fontWeight = FontWeight.Bold)
                            Text(
                                row.str("createdAt").take(10) + (if (row.str("createdAt") != row.str("updatedAt")) " · edited" else ""),
                                style = MaterialTheme.typography.labelSmall,
                                color = c.onSurfaceVariant
                            )
                        }
                        TextButton(
                            onClick = {
                                vm.action(
                                    "like",
                                    post.long("id"),
                                    buildJsonObject { put("commentId", row.long("id")); put("enabled", !row.flag("liked")) }
                                )
                            },
                            enabled = !busy,
                            contentPadding = PaddingValues(horizontal = 6.dp)
                        ) {
                            Icon(
                                if (row.flag("liked")) Icons.Default.ThumbUp else Icons.Default.ThumbUpOffAlt,
                                if (row.flag("liked")) "Unlike comment" else "Like comment",
                                Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("${row.long("likes")}")
                        }
                        if (row.str("owner") == vm.userId) Box {
                            IconButton(onClick = { menuOpen = true }, enabled = !busy) {
                                Icon(Icons.Default.MoreVert, "Comment options", Modifier.size(20.dp))
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(text = { Text("Edit") }, onClick = {
                                    menuOpen = false
                                    commentId = row.long("id")
                                    text = row.str("text")
                                    editor = true
                                })
                                DropdownMenuItem(text = { Text("Delete") }, onClick = {
                                    menuOpen = false
                                    deleteId = row.long("id")
                                })
                            }
                        }
                    }
                    ReadableText(row.str("text"))
                }
            }
        }
    }
    if (editor) ModalBottomSheet(onDismissRequest = { if (!busy) editor = false }) {
        Column(
            Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                if (commentId == 0L) "Write a comment" else "Edit your comment",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                "Ratings and comments are saved separately. You can leave more than one comment.",
                style = MaterialTheme.typography.bodySmall,
                color = c.onSurfaceVariant
            )
            OutlinedTextField(
                value = text,
                onValueChange = { text = cleanInput(it, 1000, 6) },
                placeholder = { Text("Share a cooking tip or your experience…") },
                supportingText = { Text("${text.trim().length}/1000") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 4,
                maxLines = 6,
                shape = RoundedCornerShape(14.dp)
            )
            Button(
                onClick = {
                    vm.action(
                        "comment",
                        post.long("id"),
                        buildJsonObject {
                            put("commentId", commentId)
                            put("text", text.trim())
                            put("requestId", commentRequest)
                        }
                    ) {
                        editor = false
                        text = ""
                        commentRequest = UUID.randomUUID().toString()
                    }
                },
                enabled = text.trim().isNotEmpty() && !busy,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp),
                shape = RoundedCornerShape(12.dp)
            ) { Text(if (commentId == 0L) "Post comment" else "Save comment") }
        }
    }
    if (deleteId > 0) AlertDialog(
        onDismissRequest = { if (!busy) deleteId = 0 },
        title = { Text("Delete your comment?") },
        text = { Text("The comment and its likes will be removed.") },
        confirmButton = {
            TextButton(
                onClick = { vm.action("delete_comment", post.long("id"), buildJsonObject { put("commentId", deleteId) }) { deleteId = 0 } },
                enabled = !busy
            ) { Text("Delete") }
        },
        dismissButton = { TextButton(onClick = { deleteId = 0 }, enabled = !busy) { Text("Cancel") } }
    )
}

@Composable
internal fun ReadableText(value: String) {
    val text = cleanDisplay(value)
    var expanded by rememberSaveable(text) { mutableStateOf(false) }
    Column {
        if (expanded) Box(Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState())) {
            Text(text, style = MaterialTheme.typography.bodyMedium)
        } else Text(text, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
        if (text.length > 220 || text.count { it == '\n' } >= 3) TextButton(onClick = { expanded = !expanded }) {
            Text(if (expanded) "Show less" else "Read more")
        }
    }
}