package com.example.smartpantry.Screen.CommunityScreen

import com.example.smartpantry.ui.theme.RecipeEditorConnectionBanner
import com.example.smartpantry.ui.theme.recipeEditorEntryMessage
import com.example.smartpantry.ui.theme.FeedbackBanner
import com.example.smartpantry.core.FeedbackFailure
import com.example.smartpantry.viewmodel.ReviewAction
import com.example.smartpantry.core.quantityInputProblem
import com.example.smartpantry.ui.theme.rememberDeviceConnectivity
import com.example.smartpantry.model.*

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import com.example.smartpantry.Ai.GeminiScanHelper
import com.example.smartpantry.Ai.CatalogueIngredient
import com.example.smartpantry.Screen.IngredientUI.SpPrimaryGradientButton
import com.example.smartpantry.Screen.IngredientUI.SpSemanticPalette
import com.example.smartpantry.Screen.IngredientUI.spSemanticPalette
import com.example.smartpantry.Screen.RecipeUI.CommunityExportMenu
import com.example.smartpantry.Screen.RecipeUi.CloudVideoUploader
import com.example.smartpantry.community.CookingVideoCard
import com.example.smartpantry.community.isPlayableRecipeVideo
import com.example.smartpantry.core.UnitConversionHelper
import com.example.smartpantry.model.Recipe
import com.example.smartpantry.viewmodel.CommunityViewModel
import com.example.smartpantry.viewmodel.RecommendedRecipeResult
import com.example.smartpantry.viewmodel.recipe_vm
import com.example.smartpantry.storage.remote.supabase
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import java.io.File
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds

private fun recipeUnitName(rawUnit: String): String {
    return when (val unit = UnitConversionHelper.canonicalUnitName(rawUnit)) {
        "ml" -> "mL"
        "l" -> "L"
        else -> unit
    }
}

private fun scanIngredientKey(name: String): String =
    java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFKC)
        .trim().lowercase().replace(Regex("\\s+"), " ")

private data class RecipeActionTarget(
    val recipeId: Long,
    val title: String,
    val isPublished: Boolean,
    val postId: Long,
    val localRecipe: Recipe?,
    val matchInfo: RecommendedRecipeResult?
)

private data class DeleteRecipeConfirmTarget(
    val recipeId: Long,
    val title: String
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SwipeToDeleteRecipeRow(
    key: Any,
    onRequestDelete: () -> Unit,
    content: @Composable () -> Unit
) {
    val palette = spSemanticPalette()
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) {
                onRequestDelete()
            }
            false
        }
    )

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            val bgColor by animateColorAsState(
                if (dismissState.targetValue == SwipeToDismissBoxValue.EndToStart) {
                    palette.dangerBar
                } else {
                    palette.dangerBg
                },
                label = "swipe_bg_recipe"
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(18.dp))
                    .background(bgColor)
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = "Delete recipe",
                    tint = Color.White
                )
            }
        }
    ) {
        content()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeToDeleteDraftIngredientRow(
    onDelete: () -> Unit,
    content: @Composable () -> Unit
) {
    val palette = spSemanticPalette()
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) {
                onDelete()
                true
            } else {
                false
            }
        }
    )

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            val bgColor by animateColorAsState(
                if (dismissState.targetValue == SwipeToDismissBoxValue.EndToStart) {
                    palette.dangerBar
                } else {
                    palette.dangerBg
                },
                label = "swipe_bg_ingredient"
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(14.dp))
                    .background(bgColor)
                    .padding(horizontal = 18.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = "Delete ingredient",
                    tint = Color.White
                )
            }
        }
    ) {
        content()
    }
}

private fun resolveIngredientUnitQuantity(
    row: JsonObject?,
    @Suppress("UNUSED_PARAMETER") fallbackUnit: String
): Pair<Double?, String?> {
    val ref = UnitConversionHelper.resolveUnitQuantity(row)
    return ref?.first to ref?.second
}

private fun isOfflineOrNetworkError(message: String?): Boolean {
    val msg = message?.trim().orEmpty()
    if (msg.isBlank()) return false
    val keywords = listOf(
        "offline", "network", "internet", "connection", "connect",
        "timeout", "timed out", "host", "unreachable", "socket", "unable to finish"
    )
    return keywords.any { msg.contains(it, ignoreCase = true) }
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
    recipeVm: recipe_vm = viewModel(),
    onCreateCustomIngredient: (String) -> Unit = {},
    ingredientPickerReturned: Boolean = false,
    onIngredientPickerReopened: () -> Unit = {},
    bottomNavigationOnHome: Boolean = false
) {
    val vm: CommunityViewModel = viewModel(
        key = "androidx.lifecycle.ViewModelProvider.DefaultKey:com.example.smartpantry.viewmodel.CommunityViewModel"
    )
    val mine by vm.mine.collectAsState()
    val catalogState by vm.catalog.collectAsState()
    val detailState by vm.detail.collectAsState()
    val loading by vm.loading.collectAsState()
    val recipeLoading by recipeVm.isLoading.collectAsState()
    val busy by vm.busy.collectAsState()
    val error by vm.error.collectAsState()
    val publishIssue by vm.publishIssue.collectAsState()
    val recipeError by recipeVm.uiState.collectAsState()
    val privateNeeds by vm.privateNeeds.collectAsState()
    val notice by vm.notice.collectAsState()
    val draft by vm.draft.collectAsState()

    val localRecipes by recipeVm.recipes.collectAsState()
    val recommendedRecipes by recipeVm.recommendedRecipes.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val snackbarHostState = remember { SnackbarHostState() }
    val palette = spSemanticPalette()
    val isBusy = busy || recipeLoading

    var activeFilter by rememberSaveable {
        mutableStateOf(
            when {
                initialSaved -> "saved"
                initialMine -> "personal"
                else -> "post"
            }
        )
    }

    var isEditingExisting by rememberSaveable { mutableStateOf(false) }
    var screen by rememberSaveable {
        mutableStateOf(
            when {
                initialPostId > 0L -> if (initialComments) "reviews" else "detail"
                initialPostId < 0L -> "personal_detail"
                else -> "home"
            }
        )
    }

    var postId by rememberSaveable { mutableLongStateOf(initialPostId) }

    var selectedLocalRecipeId by rememberSaveable { mutableLongStateOf(0L) }
    var offlineDetailRecipe by remember { mutableStateOf<Recipe?>(null) }
    var offlineDetailIngredients by remember { mutableStateOf<List<RecipeIngredient>>(emptyList()) }

    var search by rememberSaveable { mutableStateOf(initialSearch) }
    var category by rememberSaveable { mutableStateOf("All") }
    var filterSettings by rememberSaveable { mutableStateOf("{}") }

    var dialog by rememberSaveable { mutableStateOf("") }
    var createStarted by rememberSaveable { mutableStateOf(false) }
    var deleteConfirmTarget by remember { mutableStateOf<DeleteRecipeConfirmTarget?>(null) }
    var longPressedRecipe by remember { mutableStateOf<RecipeActionTarget?>(null) }
    var hiddenRecipeIds by remember { mutableStateOf(setOf<Long>()) }

    var useRecipeTargetId by remember { mutableStateOf<Long?>(null) }
    var usingWholeRecipe by remember { mutableStateOf(false) }
    var useRecipeFeedback by remember { mutableStateOf<String?>(null) }
    var useRecipeFeedbackIsError by remember { mutableStateOf(false) }

    var successMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteStatus by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(deleteStatus) {
        if (deleteStatus != null) {
            delay(4000L)
            deleteStatus = null
        }
    }

    var dialogId by rememberSaveable { mutableLongStateOf(0L) }
    var dialogTitle by rememberSaveable { mutableStateOf("") }
    var exportDetails by remember { mutableStateOf(false) }
    var exportPrivate by remember { mutableStateOf(false) }
    var addIngredientOnOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(screen) { if (screen != "editor") addIngredientOnOpen = false }
    var requestId by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
    val detail = detailState
    val detailIssue by vm.detailIssue.collectAsState()
    val deviceOffline = rememberDeviceConnectivity().offline
    val isOnline = !deviceOffline && isDeviceOnline(context)
    var editorEntryMessage by remember { mutableStateOf<String?>(null) }
    fun canOpenEditor(editing: Boolean): Boolean {
        if (isDeviceOnline(context)) return true
        editorEntryMessage = recipeEditorEntryMessage(editing)
        return false
    }
    LaunchedEffect(isOnline, editorEntryMessage) {
        if (isOnline) editorEntryMessage = null
        else if (editorEntryMessage != null) {
            delay(5000)
            editorEntryMessage = null
        }
    }

    LaunchedEffect(startCreate) {
        if (startCreate && !createStarted) {
            createStarted = true
            if (!canOpenEditor(editing = false)) return@LaunchedEffect
            vm.bindUser()
            isEditingExisting = false
            if (vm.startNew()) {
                screen = "home"
                dialog = "resume"
            } else {
                vm.resetDraft()
                screen = "editor"
            }
        }
    }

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

    LaunchedEffect(successMessage) {
        if (successMessage != null) {
            delay(3000L)
            successMessage = null
        }
    }

    LaunchedEffect(root) { onRootChanged(root) }
    val back: () -> Unit = {
        if (!isBusy && !usingWholeRecipe) {
            vm.clearError()
            recipeVm.clearError()
            when (screen) {
                "reviews" -> screen = "detail"
                "detail", "editor", "personal_detail" -> {
                    if ((initialPostId != 0L && screen in setOf("detail", "personal_detail")) || (startCreate && screen == "editor")) {
                        onBack?.invoke()
                    } else {
                        isEditingExisting = false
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
        if (!deviceOffline && isDeviceOnline(context)) {
            vm.loadRecommendations()
        }
        if (initialMine) vm.feed("feed", "", "All")
    }
    LaunchedEffect(activeFilter, search, category, screen, filterSettings, deviceOffline) {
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
    DisposableEffect(lifecycle, screen, activeFilter, search, category, filterSettings, deviceOffline) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && screen == "home") {
                recipeVm.loadRecommendedRecipes()
                if (!deviceOffline && isDeviceOnline(context) && !loading) {
                    vm.feed(
                        if (activeFilter == "saved") "saved" else "feed",
                        search,
                        category,
                        keepVisible = true,
                        filters = Json.parseToJsonElement(filterSettings).jsonObject
                    )
                }
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(screen, postId) {
        if (screen in listOf("detail", "reviews") && postId > 0L) {
            val existingPostId = (detailState?.get("post") as? JsonObject)?.long("id")
            vm.loadDetail(postId, keepVisible = screen == "reviews" && existingPostId == postId)
        }
    }

    val openPost: (Long) -> Unit = { id ->
        vm.clearError()
        recipeVm.clearError()
        val localId = mine.firstOrNull { it.long("postId") == id }?.let {
            it.long("recipeId").takeIf { value -> value != 0L } ?: it.long("id")
        }
        val matchedLocal = localId?.let { recipeId -> localRecipes.find { it.recipeId == recipeId } }
        selectedLocalRecipeId = matchedLocal?.recipeId ?: 0L
        offlineDetailRecipe = matchedLocal
        offlineDetailIngredients = emptyList()
        if (matchedLocal?.recipeId != null) {
            scope.launch {
                val ingredients = recipeVm.getIngredientsForRecipeOnce(matchedLocal.recipeId!!)
                if (screen == "detail" && postId == id) offlineDetailIngredients = ingredients
            }
        } else {
            offlineDetailIngredients = emptyList()
        }
        useRecipeFeedback = null
        postId = id
        screen = "detail"
    }

    var personalDetailDraft by remember { mutableStateOf<RecipeDraft?>(null) }
    var personalDetailLoading by remember { mutableStateOf(false) }
    var personalDetailRetry by remember { mutableIntStateOf(0) }

    val openPersonalDetail: (Long) -> Unit = { recipeId ->
        vm.clearError()
        recipeVm.clearError()
        useRecipeFeedback = null
        postId = 0L
        selectedLocalRecipeId = recipeId
        personalDetailDraft = null
        vm.clearPrivateNeeds()
        offlineDetailRecipe = null
        offlineDetailIngredients = emptyList()
        screen = "personal_detail"
        personalDetailRetry++
    }

    val personalRecipeId = selectedLocalRecipeId.takeIf { it != 0L }
        ?: (-initialPostId).takeIf { initialPostId < 0L } ?: 0L
    val localPersonalRecipe = localRecipes.firstOrNull { it.recipeId == personalRecipeId }
    LaunchedEffect(screen, personalRecipeId, personalDetailRetry, deviceOffline, localPersonalRecipe) {
        if (screen != "personal_detail" || personalRecipeId == 0L) return@LaunchedEffect
        val recipeId = personalRecipeId
        personalDetailDraft = null
        vm.clearPrivateNeeds()
        offlineDetailRecipe = null
        offlineDetailIngredients = emptyList()
        personalDetailLoading = true
        try {
            val found = localPersonalRecipe
            val catalogById = catalogState.associateBy { it.long("id") }
            personalDetailDraft = if (found != null) {
                val ings = recipeVm.getIngredientsForRecipeOnce(recipeId)
                RecipeDraft(
                    recipeId = found.recipeId ?: recipeId,
                    title = found.recipeName,
                    description = found.description.orEmpty(),
                    category = found.recipeCategory.orEmpty().ifBlank { "Unspecified" },
                    cuisine = found.cuisine.orEmpty(),
                    dishType = found.dishType.orEmpty(),
                    vegan = found.isVegan ?: false,
                    dietary = found.dietaryPreference ?: if (found.isVegan == true) "Vegan" else "Unspecified",
                    steps = found.cookingSteps.ifEmpty { listOf("") },
                    stepTimers = (found.stepTimers as? JsonArray)?.map { (it as? JsonPrimitive)?.intOrNull }.orEmpty(),
                    mealTypes = found.mealTypes,
                    videoUrl = found.cookingVideoUrl.orEmpty(),
                    publish = syncedMap[recipeId]?.flag("published") == true,
                    wasPublished = syncedMap[recipeId]?.flag("published") == true,
                    image = found.localRecipeImage?.takeIf { File(it).exists() }
                        ?: found.recipeImage.orEmpty(),
                    ingredients = ings.map { ing ->
                        val catRow = catalogById[ing.ingredientId]
                        val resolvedName = recipeVm.resolveIngredientNameById(
                            ingredientId = ing.ingredientId,
                            catalogFallbackName = catRow?.str("name")
                        )
                        DraftIngredient(
                            id = ing.ingredientId,
                            name = resolvedName,
                            quantity = (ing.quantity ?: 1.0).toString(),
                            unit = ing.unit.orEmpty().ifBlank {
                                catRow?.str("unit").orEmpty().ifBlank { "pcs" }
                            },
                            image = catRow?.str("image").orEmpty()
                        )
                    },
                    unresolved = emptyList()
                )
            } else if (!deviceOffline && recipeId > 0) vm.fetchRecipeDraft(recipeId) else null
            if (personalDetailDraft != null && recipeId > 0) vm.loadPrivateNeeds(recipeId)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("RecipeDetails", "Could not load recipe $recipeId", e)
        } finally {
            personalDetailLoading = false
        }
    }

    val refreshAllRecipes: () -> Unit = {
        if (!isDeviceOnline(context)) {
            scope.launch {
                snackbarHostState.showSnackbar(
                    message = "Offline — showing saved local recipes.",
                    duration = SnackbarDuration.Short
                )
            }
        } else {
            recipeVm.refreshRecipes(force = true)
            recipeVm.loadRecommendedRecipes()
            vm.feed(
                if (activeFilter == "saved") "saved" else "feed",
                search,
                category,
                keepVisible = true,
                filters = Json.parseToJsonElement(filterSettings).jsonObject
            )
        }
    }

    fun onRecipeDeleted(recipeId: Long) {
        hiddenRecipeIds = hiddenRecipeIds + recipeId
        vm.forgetDeletedRecipe(recipeId)
        refreshAllRecipes()
        deleteStatus = null
        successMessage = "Recipe deleted."
    }

    val publish: (Long, String) -> Unit = { id, title ->
        vm.clearError()
        vm.clearPublishIssue()
        dialogId = id
        dialogTitle = title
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
                    "editor" -> if (isEditingExisting) "Edit recipe" else "Create recipe"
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
                        IconButton(onClick = { vm.action("favourite", postId, buildJsonObject { put("enabled", !p.flag("favourite")) }) }, enabled = !isBusy) {
                            Icon(if (p.flag("favourite")) Icons.Default.Bookmark else Icons.Default.BookmarkBorder, "Favourite")
                        }
                        IconButton(onClick = { exportDetails = true }) {
                            Icon(Icons.Default.Share, "Share recipe")
                        }
                        val editableRecipeId = p.long("recipeId")
                        if (p.str("owner") == vm.userId && editableRecipeId > 0L) {
                            IconButton(
                                onClick = {
                                    if (!canOpenEditor(editing = true)) return@IconButton
                                    vm.clearError()
                                    recipeVm.clearError()
                                    isEditingExisting = true
                                    vm.openDraft(editableRecipeId) { if (canOpenEditor(editing = true)) screen = "editor" }
                                },
                                enabled = !isBusy
                            ) {
                                Icon(Icons.Default.Edit, "Edit recipe")
                            }
                        }
                    }
                    if (screen == "personal_detail") {
                        personalDetailDraft?.takeIf { it.recipeId == personalRecipeId }?.let { detailDraft ->
                            IconButton(onClick = { exportPrivate = true }) {
                                Icon(Icons.Default.Share, "Share recipe")
                            }
                            IconButton(
                                onClick = {
                                    if (!canOpenEditor(editing = true)) return@IconButton
                                    vm.clearError()
                                    recipeVm.clearError()
                                    vm.setEditorDraft(detailDraft)
                                    isEditingExisting = true
                                    screen = "editor"
                                },
                                enabled = !isBusy
                            ) {
                                Icon(Icons.Default.Edit, "Edit recipe")
                            }
                        }
                    }
                }
            )

            editorEntryMessage?.let { message ->
                Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    FeedbackBanner(title = "You’re offline", detail = message, failure = FeedbackFailure.OFFLINE)
                }
            }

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
                        onOpenPersonal = openPersonalDetail,
                        onEditRecipe = { row ->
                            val targetId = row.long("recipeId")
                            if (targetId > 0L && canOpenEditor(editing = true)) {
                                vm.clearError()
                                recipeVm.clearError()
                                isEditingExisting = true
                                vm.openDraft(targetId) { if (canOpenEditor(editing = true)) screen = "editor" }
                            }
                        },
                        onRemovePost = { row -> dialogId = row.long("id"); dialogTitle = row.str("title"); dialog = "unpublish" },
                        onCreate = onCreate@{
                            if (!canOpenEditor(editing = false)) return@onCreate
                            vm.clearError()
                            recipeVm.clearError()
                            isEditingExisting = false
                            if (vm.startNew()) {
                                dialog = "resume"
                            } else {
                                vm.resetDraft()
                                screen = "editor"
                            }
                        },
                        onEditPersonal = { id ->
                            if (id > 0L && canOpenEditor(editing = true)) {
                                vm.clearError()
                                recipeVm.clearError()
                                isEditingExisting = true
                                vm.openDraft(id) { if (canOpenEditor(editing = true)) screen = "editor" }
                            }
                        },
                        onPublish = publish,
                        onDeletePersonal = { id ->
                            val targetTitle = localRecipes.firstOrNull { (it.recipeId ?: 0L) == id }?.recipeName ?: "Recipe"
                            deleteConfirmTarget = DeleteRecipeConfirmTarget(
                                recipeId = id,
                                title = targetTitle
                            )
                        },
                        listState = when (activeFilter) {
                            "saved" -> favouriteScroll
                            "personal" -> myScroll
                            "for_me" -> recommendationScroll
                            else -> postScroll
                        },
                        onLongPressPersonal = { id, title ->
                            val synced = syncedMap[id]
                            val isPub = synced?.flag("published") == true
                            val pubPostId = synced?.long("postId") ?: 0L
                            val localMatch = localRecipes.find { (it.recipeId ?: 0L) == id }
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            longPressedRecipe = RecipeActionTarget(
                                recipeId = id,
                                title = title,
                                isPublished = isPub,
                                postId = pubPostId,
                                localRecipe = localMatch,
                                matchInfo = matchByRecipeId[id]
                            )
                        },
                        hiddenRecipeIds = hiddenRecipeIds,
                        addButtonBottomPadding = if (bottomNavigationOnHome) 84.dp else 12.dp
                    )

                    "personal_detail" -> {
                        val draft = personalDetailDraft?.takeIf { it.recipeId == personalRecipeId }
                        val activeRecipe = draft?.takeIf { it.title.isNotBlank() }?.let { loadedDraft ->
                            localPersonalRecipe ?: Recipe(
                                recipeId = loadedDraft.recipeId,
                                recipeName = loadedDraft.title,
                                recipeCategory = loadedDraft.category,
                                isVegan = loadedDraft.vegan,
                                description = loadedDraft.description,
                                cookingSteps = loadedDraft.steps,
                                recipeImage = loadedDraft.image,
                                userId = vm.userId
                            )
                        }
                        val activeIngredients = draft?.ingredients.orEmpty()
                        val canUse = privateNeeds.isNotEmpty() &&
                                privateNeeds.none { row ->
                                    val stockUnit = row.str("stockUnit").ifBlank { row.str("pantryUnit") }
                                    if (stockUnit.isNotBlank()) {
                                        val (weightVal, weightUnit) = resolveIngredientUnitQuantity(row, row.str("unit"))
                                        val eval = UnitConversionHelper.evaluateAgainstInventory(
                                            requiredQty = row.number("quantity"),
                                            requiredUnit = row.str("unit"),
                                            inventoryQty = row.number("stock"),
                                            inventoryUnit = stockUnit,
                                            defaultUnitQuantity = weightVal,
                                            defaultUnitQuantityUnit = weightUnit
                                        )
                                        !eval.comparable || !eval.sufficient
                                    } else {
                                        val missing = row["missing"]?.jsonPrimitive?.doubleOrNull ?: 0.0
                                        val comparable = row["comparable"]?.jsonPrimitive?.booleanOrNull ?: true
                                        !comparable || missing > 1e-6
                                    }
                                }
                        if (activeRecipe != null && draft != null) {
                            LocalRecipeDetails(
                                recipe = activeRecipe,
                                matchInfo = matchByRecipeId[activeRecipe.recipeId ?: -1L],
                                busy = isBusy || usingWholeRecipe,
                                modifier = Modifier.fillMaxSize(),
                                ingredients = activeIngredients,
                                emptyIngredientMessage = if (deviceOffline) "Connect to the internet to check recipe ingredients." else "No ingredients listed.",
                                publicationLabel = when {
                                    draft.wasPublished -> "Published"
                                    deviceOffline && (activeRecipe.recipeId ?: 0L) > 0L -> "Publication status unavailable offline"
                                    else -> "Private recipe"
                                },
                                onEdit = {
                                    if (!canOpenEditor(editing = true)) return@LocalRecipeDetails
                                    vm.clearError()
                                    recipeVm.clearError()
                                    vm.setEditorDraft(draft)
                                    isEditingExisting = true
                                    screen = "editor"
                                },
                                onAddIngredient = {
                                    if (!canOpenEditor(editing = true)) return@LocalRecipeDetails
                                    vm.clearError()
                                    recipeVm.clearError()
                                    vm.setEditorDraft(draft)
                                    isEditingExisting = true
                                    addIngredientOnOpen = true
                                    screen = "editor"
                                },
                                onPublish = { publish(activeRecipe.recipeId ?: 0L, activeRecipe.recipeName) },
                                onShoppingList = onShoppingList,
                                videoUrl = draft.videoUrl,
                                stepTimers = draft.stepTimers,
                                mealTypes = draft.mealTypes,
                                needs = privateNeeds,
                                onMissing = {
                                    dialogId = activeRecipe.recipeId ?: 0L
                                    dialog = "missing"
                                },
                                canUseRecipe = canUse,
                                onUseRecipe = { activeRecipe.recipeId?.let { useRecipeTargetId = it } },
                                useRecipeMessage = useRecipeFeedback,
                                useRecipeMessageIsError = useRecipeFeedbackIsError
                            )
                        } else if (personalDetailLoading) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        } else {
                            RecipeDetailFeedback(FeedbackFailure.OTHER) { personalDetailRetry++ }
                        }
                    }

                    "editor" -> {
                        val wasCreatingNew = !isEditingExisting && draft.recipeId <= 0L
                        RecipeEditor(
                            vm = vm,
                            recipeVm = recipeVm,
                            isEditingExisting = isEditingExisting,
                            fallbackRecipeId = selectedLocalRecipeId,
                            initialAddIngredient = addIngredientOnOpen,
                            onCreateCustomIngredient = onCreateCustomIngredient,
                            ingredientPickerReturned = ingredientPickerReturned,
                            onIngredientPickerReopened = onIngredientPickerReopened,
                            modifier = Modifier.fillMaxSize(),
                            onDeleteStatus = { deleteStatus = it },
                            onDeleted = { id ->
                                isEditingExisting = false
                                activeFilter = "personal"
                                search = ""
                                screen = "home"
                                onRecipeDeleted(id)
                            },
                            onSaved = { _ ->
                                vm.resetDraft()
                                isEditingExisting = false
                                successMessage = if (wasCreatingNew) "Recipe created." else "Recipe saved."
                                activeFilter = "personal"
                                search = ""
                                screen = "home"
                                refreshAllRecipes()
                            }
                        )
                    }

                    "detail" -> {
                        val current = detail?.takeIf { (it["post"] as? JsonObject)?.long("id") == postId }
                        val localRec = offlineDetailRecipe
                        when {
                            localRec != null && current == null && deviceOffline -> {
                                val match = matchByRecipeId[localRec.recipeId ?: -1L]
                                val canUse = match != null && match.totalIngredients > 0 && match.missingIngredients.isEmpty()
                                val catalogById = catalogState.associateBy { it.long("id") }
                                var localIngs by remember(localRec.recipeId, offlineDetailIngredients) {
                                    mutableStateOf(
                                        offlineDetailIngredients.map { ing ->
                                            val catRow = catalogById[ing.ingredientId]
                                            DraftIngredient(
                                                id = ing.ingredientId,
                                                name = catRow?.str("name")?.takeIf { it.isNotBlank() }
                                                    ?: "Ingredient #${ing.ingredientId}",
                                                quantity = (ing.quantity ?: 1.0).toString(),
                                                unit = ing.unit.orEmpty().ifBlank {
                                                    catRow?.str("unit").orEmpty().ifBlank { "pcs" }
                                                },
                                                image = catRow?.str("image").orEmpty()
                                            )
                                        }
                                    )
                                }
                                LaunchedEffect(localRec.recipeId, offlineDetailIngredients) {
                                    if (offlineDetailIngredients.isNotEmpty()) {
                                        localIngs = offlineDetailIngredients.map { ing ->
                                            val catRow = catalogById[ing.ingredientId]
                                            DraftIngredient(
                                                id = ing.ingredientId,
                                                name = recipeVm.resolveIngredientNameById(
                                                    ingredientId = ing.ingredientId,
                                                    catalogFallbackName = catRow?.str("name")
                                                ),
                                                quantity = (ing.quantity ?: 1.0).toString(),
                                                unit = ing.unit.orEmpty().ifBlank {
                                                    catRow?.str("unit").orEmpty().ifBlank { "pcs" }
                                                },
                                                image = catRow?.str("image").orEmpty()
                                            )
                                        }
                                    }
                                }
                                LocalRecipeDetails(
                                    recipe = localRec,
                                    matchInfo = match,
                                    busy = isBusy || usingWholeRecipe,
                                    modifier = Modifier.fillMaxSize(),
                                    ingredients = localIngs,
                                    onEdit = {
                                        if (!canOpenEditor(editing = true)) return@LocalRecipeDetails
                                        vm.clearError()
                                        recipeVm.clearError()
                                        isEditingExisting = true
                                        localRec.recipeId?.takeIf { it > 0L }?.let { id -> vm.openDraft(id) { if (canOpenEditor(editing = true)) screen = "editor" } }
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

                            postId > 0L && current != null -> {
                                val postObj = current["post"]!!.jsonObject
                                val targetRecId = postObj.long("recipeId")
                                val ingRows = current.rows("ingredients")
                                val canUse = ingRows.isNotEmpty() && ingRows.all { row ->
                                    val stockUnit = row.str("stockUnit").ifBlank { row.str("pantryUnit") }
                                    if (stockUnit.isNotBlank()) {
                                        val (weightVal, weightUnit) = resolveIngredientUnitQuantity(row, row.str("unit"))
                                        val eval = UnitConversionHelper.evaluateAgainstInventory(
                                            requiredQty = row.number("quantity"),
                                            requiredUnit = row.str("unit"),
                                            inventoryQty = row.number("stock"),
                                            inventoryUnit = stockUnit,
                                            defaultUnitQuantity = weightVal,
                                            defaultUnitQuantityUnit = weightUnit
                                        )
                                        eval.comparable && eval.sufficient
                                    } else {
                                        row.flag("comparable") && row.number("missing") <= 1e-6
                                    }
                                }
                                RecipeDetails(
                                    data = current,
                                    userId = vm.userId,
                                    busy = isBusy || usingWholeRecipe,
                                    modifier = Modifier.fillMaxSize(),
                                    onFavourite = { row ->
                                        vm.action("favourite", postId, buildJsonObject { put("enabled", !row.flag("favourite")) })
                                    },
                                    onReviews = { screen = "reviews" },
                                    onMissing = { dialogId = 0; dialog = "missing" },
                                    onShoppingList = onShoppingList,
                                    onEdit = { row ->
                                        val editId = row.long("recipeId")
                                        if (editId > 0L && canOpenEditor(editing = true)) {
                                            vm.clearError()
                                            recipeVm.clearError()
                                            isEditingExisting = true
                                            vm.openDraft(editId) { if (canOpenEditor(editing = true)) screen = "editor" }
                                        }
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

                            !loading -> RecipeDetailFeedback(detailIssue) { vm.loadDetail(postId) }
                        }
                    }

                    "reviews" -> {
                        val current = detail?.takeIf { (it["post"] as? JsonObject)?.long("id") == postId }
                        if (current != null) {
                            key(postId) { RecipeReviews(current, vm, Modifier.fillMaxSize(), initialCommentId) }
                        } else if (!loading) {
                            Box(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
                                contentAlignment = Alignment.TopCenter) {
                                FeedbackBanner(
                                    title = "Couldn’t load comments and ratings.",
                                    failure = detailIssue,
                                    actionLabel = "Retry",
                                    onAction = { vm.loadDetail(postId) }
                                )
                            }
                        }
                    }
                }
            }
        }
        val currentSnackbar = snackbarHostState.currentSnackbarData
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 16.dp, end = 16.dp, bottom = 148.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val status = deleteStatus ?: successMessage ?: notice
            if (currentSnackbar == null && !status.isNullOrBlank()) {
                SpRecipeToastBanner(
                    message = status,
                    isError = deleteStatus != null,
                    icon = if (deleteStatus == "Go online to delete this recipe.") Icons.Default.CloudOff else null,
                    onDismiss = {
                        when {
                            deleteStatus != null -> deleteStatus = null
                            successMessage != null -> successMessage = null
                            else -> vm.clearNotice()
                        }
                    }
                )
            }
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.fillMaxWidth()
            ) { data ->
                SpRecipeStyleSnackbar(
                    data = data,
                    palette = palette
                )
            }
        }

        if (isBusy || usingWholeRecipe) Box(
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
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = scheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = target.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (target.isPublished) "Published to Community" else "Personal Recipe",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )

                if (!isOnline) {
                    Text(
                        text = "You’re offline — editing and deleting recipes are disabled.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.dangerFg,
                        fontWeight = FontWeight.Medium
                    )
                }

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

                OutlinedButton(
                    onClick = {
                        longPressedRecipe = null
                        if (target.isPublished && target.postId > 0L && isDeviceOnline(context)) openPost(target.postId)
                        else if (target.recipeId != 0L) openPersonalDetail(target.recipeId)
                        else if (target.postId > 0L) openPost(target.postId)
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, scheme.outlineVariant)
                ) {
                    Icon(Icons.Default.Visibility, null, tint = scheme.primary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("View Recipe Details", color = scheme.onSurface, fontWeight = FontWeight.Bold)
                }

                if (!target.isPublished) {
                    SpPrimaryGradientButton(
                        text = "Publish to Community",
                        icon = Icons.Default.Public,
                        enabled = !isBusy && isOnline && target.recipeId != 0L,
                        onClick = {
                            longPressedRecipe = null
                            if (target.recipeId != 0L) publish(target.recipeId, target.title)
                        }
                    )
                }

                OutlinedButton(
                    onClick = {
                        val editRecipeId = target.localRecipe?.recipeId ?: target.recipeId
                        longPressedRecipe = null
                        if (!canOpenEditor(editing = true)) return@OutlinedButton
                        if (editRecipeId > 0L) {
                            vm.clearError()
                            recipeVm.clearError()
                            isEditingExisting = true
                            vm.openDraft(editRecipeId) { if (canOpenEditor(editing = true)) screen = "editor" }
                        }
                    },
                    enabled = !isBusy && ((target.localRecipe?.recipeId ?: target.recipeId) > 0L),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, scheme.outlineVariant)
                ) {
                    Icon(Icons.Default.Edit, null, tint = scheme.primary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Edit Recipe", color = scheme.onSurface, fontWeight = FontWeight.Bold)
                }

                if (target.isPublished && target.postId > 0L) {
                    OutlinedButton(
                        onClick = {
                            longPressedRecipe = null
                            vm.clearError()
                            dialogId = target.postId
                            dialogTitle = target.title
                            dialog = "unpublish"
                        },
                        enabled = !isBusy && isOnline,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, scheme.outlineVariant)
                    ) {
                        Icon(Icons.Default.PublicOff, null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Remove from Community", color = scheme.onSurface, fontWeight = FontWeight.Bold)
                    }
                }

                if (target.localRecipe != null || target.recipeId != 0L || target.postId > 0L) {
                    OutlinedButton(
                        onClick = {
                            longPressedRecipe = null
                            if (!isDeviceOnline(context)) {
                                deleteStatus = "Go online to delete this recipe."
                                return@OutlinedButton
                            }
                            deleteConfirmTarget = DeleteRecipeConfirmTarget(
                                recipeId = target.localRecipe?.recipeId ?: target.recipeId,
                                title = target.localRecipe?.recipeName ?: target.title
                            )
                        },
                        enabled = !isBusy,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.dangerFg),
                        border = BorderStroke(1.dp, palette.dangerBg),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.DeleteOutline, null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Delete Recipe", fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(Modifier.height(8.dp))
            }
        }
    }

    val combinedError = error ?: recipeError.error
    val hasLocalFallback = offlineDetailRecipe != null || localRecipes.isNotEmpty()
    val shouldSuppressOfflinePopup = !isDeviceOnline(context) &&
            (hasLocalFallback || screen in setOf("detail", "reviews", "personal_detail")) &&
            combinedError != "Connect to the internet and try again." &&
            isOfflineOrNetworkError(combinedError)
    LaunchedEffect(shouldSuppressOfflinePopup, combinedError) {
        if (shouldSuppressOfflinePopup) {
            vm.clearError()
            recipeVm.clearError()
        }
    }
    if (combinedError != null && screen != "editor" && !shouldSuppressOfflinePopup) AlertDialog(
        onDismissRequest = { vm.clearError(); recipeVm.clearError() },
        icon = { Icon(Icons.Default.Info, null) },
        title = { Text("Unable to finish") },
        text = { Text(combinedError) },
        confirmButton = { TextButton(onClick = { vm.clearError(); recipeVm.clearError() }) { Text("OK") } }
    )

    deleteConfirmTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteConfirmTarget = null },
            title = { Text("Delete recipe?", fontWeight = FontWeight.Bold) },
            text = { Text("Delete \"${target.title}\" and its linked Community post permanently?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteConfirmTarget = null
                        if (!isDeviceOnline(context)) {
                            deleteStatus = "Go online to delete this recipe."
                            return@TextButton
                        }
                        vm.clearError()
                        recipeVm.clearError()
                        recipeVm.deleteRecipeEverywhere(
                            recipeId = target.recipeId,
                            onComplete = { onRecipeDeleted(target.recipeId) },
                            onFailure = { message ->
                                recipeVm.clearError()
                                deleteStatus = message
                            }
                        )
                    }
                ) {
                    Text("Delete", color = palette.dangerFg, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmTarget = null }) { Text("Cancel") }
            }
        )
    }

    if (exportPrivate) personalDetailDraft?.takeIf { it.recipeId == personalRecipeId }?.let { draft ->
        CommunityExportMenu(buildJsonObject {
            put("post", buildJsonObject { put("id", 0); put("recipeId", draft.recipeId); put("title", draft.title); put("category", draft.category); put("description", draft.description); put("image", draft.image); put("author", "You"); put("published", false) })
            put("steps", JsonArray(draft.steps.map { JsonPrimitive(it) }))
            put("ingredients", JsonArray(draft.ingredients.map { row -> buildJsonObject { put("id", row.id); put("name", row.name); put("quantity", row.quantity.toDoubleOrNull() ?: 0.0); put("unit", recipeUnitName(row.unit)); put("image", row.image) } }))
        }) { exportPrivate = false }
    }
    if (exportDetails && detail != null) CommunityExportMenu(detail!!) { exportDetails = false }

    when (dialog) {
        "resume" -> AlertDialog(
            onDismissRequest = { dialog = ""; if (startCreate) onBack?.invoke() },
            title = { Text("Continue your draft?") },
            text = { Text("Your unsaved recipe is still here.") },
            confirmButton = { TextButton(onClick = { dialog = ""; if (canOpenEditor(editing = draft.recipeId != 0L)) { isEditingExisting = draft.recipeId != 0L; screen = "editor" } }) { Text("Continue draft") } },
            dismissButton = {
                TextButton(onClick = { dialog = ""; if (canOpenEditor(editing = false)) { vm.resetDraft(); isEditingExisting = false; screen = "editor" } }) { Text("Start new") }
            }
        )
        "publish" -> AlertDialog(
            onDismissRequest = { if (!isBusy) dialog = "" },
            title = { Text("Publish recipe?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(dialogTitle, fontWeight = FontWeight.Bold)
                    Text("Your saved recipe will be visible to other members.")
                    if (deviceOffline) FeedbackBanner(
                        "You’re offline", "Connect to the internet and try again.", failure = FeedbackFailure.OFFLINE
                    ) else publishIssue?.let { failure ->
                        FeedbackBanner(
                            title = if (failure == FeedbackFailure.CONNECTION) "Couldn’t confirm publication"
                            else "Couldn’t publish recipe",
                            detail = failure.title("Your saved recipe is still available.", "Publishing is unavailable",
                                "You don’t have permission to publish this recipe."),
                            failure = failure,
                            actionFailed = true
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !isBusy && !deviceOffline && publishIssue !in setOf(FeedbackFailure.UNAVAILABLE, FeedbackFailure.SIGN_IN, FeedbackFailure.PERMISSION),
                    onClick = {
                        vm.publish(dialogId) { id ->
                            dialog = ""
                            selectedLocalRecipeId = 0L
                            postId = id
                            screen = "detail"
                        }
                    }
                ) { Text("Publish") }
            },
            dismissButton = {
                TextButton(onClick = { dialog = "" }, enabled = !isBusy) { Text("Not now") }
            }
        )
        "unpublish" -> AlertDialog(
            onDismissRequest = { if (!isBusy) dialog = "" },
            title = { Text("Remove this post?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Remove “$dialogTitle” from the community? Your personal recipe is kept, and you can publish it again.")
                    if (deviceOffline) FeedbackBanner(
                        "Connect to the internet and try again.", failure = FeedbackFailure.OFFLINE
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (deviceOffline) return@TextButton
                        vm.unpublish(dialogId) {
                            dialog = ""
                            postId = 0L
                            screen = "home"
                            activeFilter = "post"
                            vm.feed("feed", search, category, filters = Json.parseToJsonElement(filterSettings).jsonObject)
                            if (!deviceOffline && isDeviceOnline(context)) {
                                vm.loadRecommendations()
                            }
                        }
                    },
                    enabled = !isBusy
                ) { Text("Remove post") }
            },
            dismissButton = {
                TextButton(onClick = { dialog = "" }, enabled = !isBusy) { Text("Cancel") }
            }
        )
        "missing" -> AlertDialog(
            onDismissRequest = { if (!isBusy) dialog = "" },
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
                    enabled = !isBusy
                ) { Text("Add to list") }
            },
            dismissButton = {
                TextButton(onClick = { dialog = "" }, enabled = !isBusy) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun LocalRecipeDetails(
    recipe: Recipe,
    matchInfo: RecommendedRecipeResult?,
    busy: Boolean,
    modifier: Modifier = Modifier,
    ingredients: List<DraftIngredient> = emptyList(),
    emptyIngredientMessage: String = "Connect to the internet to check recipe ingredients.",
    publicationLabel: String = "Private recipe",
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
                Text(publicationLabel, style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
            }
            if (!recipe.description.isNullOrBlank()) ReadableText(recipe.description!!)
            MealTypeSummary(mealTypes)
            CookingVideoCard(url = videoUrl, previewImage = coverPhoto)
            Text("Ingredients", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (needs.isEmpty() && ingredients.isEmpty()) {
                Text(emptyIngredientMessage, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            }
            if (needs.isNotEmpty()) {
                RecipeIngredientNeeds(needs)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ingredients.forEach { row ->
                        val normUnit = recipeUnitName(row.unit)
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
private fun RecipeDetailFeedback(issue: FeedbackFailure?, retry: () -> Unit) {
    Box(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        FeedbackBanner(
            title = "Couldn’t load this recipe.",
            failure = issue,
            actionLabel = "Retry",
            onAction = retry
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
            val description = post.str("description")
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
            val normUnit = recipeUnitName(rawUnit)
            val reqQty = row.number("quantity")
            val stockQty = row.number("stock")
            val stockUnit = row.str("stockUnit").ifBlank { row.str("pantryUnit") }
            val (weightVal, weightUnit) = resolveIngredientUnitQuantity(row, rawUnit)

            val eval = if (stockUnit.isNotBlank()) {
                UnitConversionHelper.evaluateAgainstInventory(
                    requiredQty = reqQty,
                    requiredUnit = rawUnit,
                    inventoryQty = stockQty,
                    inventoryUnit = stockUnit,
                    defaultUnitQuantity = weightVal,
                    defaultUnitQuantityUnit = weightUnit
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
    recipeVm: recipe_vm,
    modifier: Modifier,
    initialAddIngredient: Boolean = false,
    onCreateCustomIngredient: (String) -> Unit = {},
    ingredientPickerReturned: Boolean,
    onIngredientPickerReopened: () -> Unit,
    onSaved: (Long) -> Unit,
    onDeleteStatus: (String) -> Unit,
    onDeleted: (Long) -> Unit,
    isEditingExisting: Boolean,
    fallbackRecipeId: Long = 0L
) {
    val draft by vm.draft.collectAsState()
    val vmBusy by vm.busy.collectAsState()
    val recipeBusy by recipeVm.isLoading.collectAsState()
    val recipeState by recipeVm.uiState.collectAsState()
    val catalog by vm.catalog.collectAsState()
    val catalogNames = remember(catalog) { catalog.associate { it.long("id") to it.str("name") } }
    val draftError by vm.error.collectAsState()
    var titleError by rememberSaveable { mutableStateOf("") }
    var ingredientSectionError by rememberSaveable { mutableStateOf("") }
    var stepSectionError by rememberSaveable { mutableStateOf("") }
    var showStepErrors by rememberSaveable { mutableStateOf(false) }
    var formSectionError by rememberSaveable { mutableStateOf("") }
    var resolvingIngredient by rememberSaveable { mutableIntStateOf(-1) }
    var pickingIngredient by rememberSaveable { mutableStateOf(initialAddIngredient) }
    var ingredientQuery by rememberSaveable { mutableStateOf("") }
    var ingredientExpanded by rememberSaveable { mutableStateOf(false) }
    var selectedIngredient by rememberSaveable { mutableLongStateOf(0L) }
    var ingredientName by rememberSaveable { mutableStateOf("") }
    var ingredientQuantity by rememberSaveable { mutableStateOf("1") }
    var ingredientUnit by rememberSaveable { mutableStateOf("pcs") }
    var ingredientImage by rememberSaveable { mutableStateOf("") }
    var editingIngredient by rememberSaveable { mutableIntStateOf(-1) }
    var fieldError by rememberSaveable { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmHide by remember { mutableStateOf(false) }
    var confirmPublish by rememberSaveable { mutableStateOf(false) }
    var photos by rememberSaveable { mutableStateOf(false) }
    var cameraUri by rememberSaveable { mutableStateOf("") }
    var photoError by rememberSaveable { mutableStateOf("") }
    var scanningRecipeImage by rememberSaveable { mutableStateOf(false) }
    var recipeScanError by rememberSaveable { mutableStateOf("") }
    var uploadingVideo by rememberSaveable { mutableStateOf(false) }
    var videoUploadError by rememberSaveable { mutableStateOf("") }
    var pendingLocalVideoUri by remember { mutableStateOf<Uri?>(null) }
    var localSubmitting by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val editorOffline = !rememberDeviceConnectivity().validated
    val canDeleteRecipe = isEditingExisting && draft.recipeId != 0L
    LaunchedEffect(ingredientPickerReturned) {
        if (ingredientPickerReturned) {
            pickingIngredient = true
            ingredientExpanded = false
            onIngredientPickerReopened()
            vm.reloadIngredientPicker()
        }
    }
    val scope = rememberCoroutineScope()
    val c = MaterialTheme.colorScheme
    val busy = vmBusy || recipeBusy || localSubmitting

    fun routeErrorMessage(msg: String) {
        when {
            msg.contains("step", ignoreCase = true) -> {
                stepSectionError = msg
            }
            msg.contains("ingredient", ignoreCase = true) || msg.contains("unit", ignoreCase = true) || msg.contains("quantity", ignoreCase = true) -> {
                ingredientSectionError = msg
            }
            msg.contains("name", ignoreCase = true) || msg.contains("title", ignoreCase = true) -> {
                titleError = msg
            }
            else -> {
                formSectionError = msg
            }
        }
    }

    LaunchedEffect(draftError) {
        if (!draftError.isNullOrBlank()) {
            localSubmitting = false
            routeErrorMessage(draftError.orEmpty())
            vm.clearError()
        }
    }

    LaunchedEffect(recipeState.error) {
        if (!recipeState.error.isNullOrBlank()) {
            localSubmitting = false
            routeErrorMessage(recipeState.error.orEmpty())
            recipeVm.clearError()
        }
    }

    fun normalizeDraftUnits(source: RecipeDraft): RecipeDraft {
        val convertedIngredients = source.ingredients.map { ing ->
            val canonicalUnit = recipeUnitName(ing.unit).ifBlank { "pcs" }
            val parsedQty = ing.quantity.trim().replace(',', '.').toDoubleOrNull()
            val cleanQty = if (parsedQty != null && parsedQty.isFinite() && parsedQty > 0.0) {
                BigDecimal.valueOf(parsedQty)
                    .setScale(4, RoundingMode.HALF_UP)
                    .stripTrailingZeros()
                    .toPlainString()
            } else {
                "1"
            }
            ing.copy(
                name = ing.name.trim(),
                quantity = cleanQty,
                unit = canonicalUnit
            )
        }
        return source.copy(ingredients = convertedIngredients)
    }

    fun executeSave(source: RecipeDraft = vm.draft.value) {
        if (vmBusy || recipeBusy || localSubmitting) return
        if (!isDeviceOnline(context)) {
            formSectionError = "Your changes are still here. Reconnect to save."
            return
        }
        pickingIngredient = false
        ingredientExpanded = false
        localSubmitting = true
        val resolvedId = when {
            source.recipeId != 0L -> source.recipeId
            isEditingExisting && fallbackRecipeId != 0L -> fallbackRecipeId
            else -> 0L
        }
        val effectiveEditing = isEditingExisting || resolvedId != 0L
        val cleanDraft = normalizeDraftUnits(
            source.copy(recipeId = if (effectiveEditing) resolvedId else 0L)
        )
        scope.launch {
            try {
                if (vm.saveVisibilityOnly(cleanDraft)) {
                    localSubmitting = false
                    onSaved(resolvedId)
                } else {
                    recipeVm.saveRecipeFromDraft(
                        draft = cleanDraft,
                        isEditingExisting = effectiveEditing,
                        communityVm = vm
                    ) { savedId ->
                        localSubmitting = false
                        onSaved(savedId)
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                localSubmitting = false
                formSectionError = com.example.smartpantry.core.userMessage(e)
            }
        }
    }

    fun runRecipeScan(imageSource: String) {
        if (scanningRecipeImage || busy || uploadingVideo) return
        if (!isDeviceOnline(context)) {
            recipeScanError = "No internet connection. Connect to Wi-Fi or mobile data to upload or scan a recipe image."
            return
        }
        if (imageSource.isBlank()) {
            recipeScanError = "Upload a recipe photo first, then tap Scan."
            return
        }
        scanningRecipeImage = true
        recipeScanError = ""
        scope.launch {
            // Use the current catalogue rather than the scanner's empty default.
            if (vm.catalog.value.isEmpty()) {
                try {
                    vm.loadCatalogFromLocalDb()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    scanningRecipeImage = false
                    recipeScanError = "Unable to load the ingredient catalogue. Please try again."
                    return@launch
                }
            }
            val scanCatalogue = vm.catalog.value.mapNotNull { row ->
                val id = row.long("id")
                val name = row.str("name").trim()
                if (id <= 0L || name.isBlank()) null
                else CatalogueIngredient(
                    id = id,
                    name = name,
                    unit = GeminiScanHelper.sanitizeAllowedUnit(row.str("unit"))
                )
            }.distinctBy { it.id }
            val scanBase = vm.draft.value
            GeminiScanHelper.scanRecipeFromPath(
                context = context,
                imagePathOrUri = imageSource,
                baseDraft = scanBase,
                catalogue = scanCatalogue
            ).onSuccess { scannedResult ->
                scanningRecipeImage = false

                val scannedDraft = scannedResult.draft
                val cleanedSteps = scannedDraft.steps
                    .map { cleanInput(it, 500, 2).trim() }
                    .filter { it.isNotEmpty() }
                val finalSteps = cleanedSteps.ifEmpty {
                    draft.steps.map { cleanInput(it, 500, 2).trim() }.filter { it.isNotEmpty() }
                }
                val finalTimers = finalSteps.indices.map { idx ->
                    scannedDraft.stepTimers.getOrNull(idx)?.takeIf { it > 0 }
                        ?: draft.stepTimers.getOrNull(idx)?.takeIf { it > 0 }
                }

                val normalizedIngredients = scannedDraft.ingredients
                    .mapNotNull { ing ->
                        val cleanName = cleanInput(ing.name, 50, 0).trim()
                        if (ing.id <= 0L || cleanName.isBlank()) return@mapNotNull null
                        val qty = ing.quantity.trim().toDoubleOrNull()
                            ?.takeIf { it.isFinite() && it > 0.0 && it <= 2_000_000.0 }
                            ?: 1.0
                        val safeUnit = GeminiScanHelper.sanitizeAllowedUnit(ing.unit)
                        ing.copy(
                            name = cleanName,
                            quantity = qty.toString(),
                            unit = safeUnit
                        )
                    }
                    .take(50)

                val updatedDraft: RecipeDraft = scannedDraft.copy(
                    recipeId = draft.recipeId,
                    title = cleanInput(scannedDraft.title, 150, 0).trim()
                        .ifBlank { draft.title.trim().take(150) },
                    description = cleanInput(scannedDraft.description, 5000, 8),
                    category = scannedDraft.category.ifBlank { draft.category },
                    cuisine = scannedDraft.cuisine.ifBlank { draft.cuisine },
                    dishType = scannedDraft.dishType.ifBlank { draft.dishType },
                    dietary = if (scannedDraft.dietary != "Unspecified") scannedDraft.dietary else draft.dietary,
                    vegan = draft.vegan || scannedDraft.vegan,
                    mealTypes = scannedDraft.mealTypes.ifEmpty { draft.mealTypes },
                    ingredients = normalizedIngredients,
                    unresolved = scannedResult.unresolved.ifEmpty { scannedDraft.unresolved },
                    steps = finalSteps,
                    stepTimers = finalTimers,
                    image = imageSource,
                    videoUrl = draft.videoUrl,
                    publish = draft.publish,
                    wasPublished = draft.wasPublished
                )

                vm.editDraft(updatedDraft)
                val cleanTitleForCheck = updatedDraft.title.trim()
                titleError = when {
                    cleanTitleForCheck.isEmpty() -> "Recipe title is required."
                    cleanTitleForCheck.length > 150 -> "Title must be 150 characters or fewer."
                    else -> ""
                }
                ingredientSectionError = updatedDraft.ingredientProblem().orEmpty()
                stepSectionError = updatedDraft.stepProblem().orEmpty()
                formSectionError = ""
            }.onFailure { err ->
                scanningRecipeImage = false
                recipeScanError = err.message ?: "Unable to scan recipe image."
            }
        }
    }

    val localVideoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            pendingLocalVideoUri = uri
            videoUploadError = ""
            vm.editDraft(draft.copy(videoUrl = uri.toString()))
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) {
            if (!isDeviceOnline(context)) {
                recipeScanError = "No internet connection. Connect to Wi-Fi or mobile data to upload a recipe image."
            }
            return@rememberLauncherForActivityResult
        }
        val uriStr = uri.toString()
        vm.editDraft(draft.copy(image = uriStr))
        recipeScanError = ""
        if (!isDeviceOnline(context)) {
            recipeScanError = "No internet connection. Connect to Wi-Fi or mobile data to upload or scan a recipe image."
        } else {
            runRecipeScan(uriStr)
        }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val captured = cameraUri
        cameraUri = ""
        if (!success || captured.isBlank()) {
            if (!isDeviceOnline(context)) {
                recipeScanError = "No internet connection. Connect to Wi-Fi or mobile data to upload a recipe image."
            }
            return@rememberLauncherForActivityResult
        }
        vm.editDraft(draft.copy(image = captured))
        recipeScanError = ""
        if (!isDeviceOnline(context)) {
            recipeScanError = "No internet connection. Connect to Wi-Fi or mobile data to upload or scan a recipe image."
        } else {
            runRecipeScan(captured)
        }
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

    fun validateTitle(raw: String): String {
        val trimmed = raw.trim()
        return when {
            trimmed.isEmpty() -> "Recipe name is required."
            raw.length > 150 || trimmed.length > 150 -> "Recipe name must be 150 characters or fewer."
            else -> ""
        }
    }

    fun confirmOrSave(source: RecipeDraft = vm.draft.value) {
        when {
            source.wasPublished && !source.publish -> confirmHide = true
            source.publish && !source.wasPublished -> confirmPublish = true
            else -> executeSave(source)
        }
    }

    fun submitRecipeSave() {
        vm.clearError()
        recipeVm.clearError()
        formSectionError = ""
        ingredientSectionError = ""
        stepSectionError = ""

        if (draft.recipeId > 0L && draft.publish != draft.wasPublished &&
            !vm.hasDraftChanges(draft.copy(publish = draft.wasPublished))) {
            confirmOrSave()
            return
        }

        val nextTitleError = validateTitle(draft.title)
        titleError = nextTitleError

        val nextIngredientError = draft.ingredientProblem() ?: run {
            val totalIngredients = draft.ingredients.size + draft.unresolved.size
            if (totalIngredients !in 1..50) "Add between 1 and 50 ingredients." else null
        }
        ingredientSectionError = nextIngredientError.orEmpty()

        val nextStepError = draft.stepProblem().orEmpty()
        showStepErrors = draft.steps.firstBlankStep() >= 0
        stepSectionError = if (showStepErrors) "" else nextStepError

        if (nextTitleError.isNotEmpty() || ingredientSectionError.isNotEmpty() || nextStepError.isNotEmpty()) {
            return
        }
        if (busy || uploadingVideo || scanningRecipeImage || draft.unresolved.isNotEmpty() || conflictNames.isNotEmpty()) return
        if (!isDeviceOnline(context)) {
            formSectionError = "Your changes are still here. Reconnect to save."
            return
        }

        val localUri = pendingLocalVideoUri ?: draft.videoUrl.trim().takeIf {
            it.startsWith("content://", ignoreCase = true) || it.startsWith("file://", ignoreCase = true)
        }?.let(Uri::parse)

        if (localUri != null) {
            if (!isDeviceOnline(context)) {
                uploadingVideo = false
                videoUploadError = offlineVideoMessage()
                return
            }
            uploadingVideo = true
            videoUploadError = ""
            scope.launch {
                CloudVideoUploader.uploadVideo(context, localUri)
                    .onSuccess { cloudUrl ->
                        pendingLocalVideoUri = null
                        vm.editDraft(vm.draft.value.copy(videoUrl = cloudUrl))
                        uploadingVideo = false
                        confirmOrSave(vm.draft.value)
                    }
                    .onFailure { err ->
                        uploadingVideo = false
                        videoUploadError = offlineVideoMessage(err.message)
                    }
            }
        } else {
            confirmOrSave()
        }
    }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        RecipeEditorConnectionBanner(editorOffline, isEditingExisting, publishing = draft.publish)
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

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = c.surface,
            border = BorderStroke(1.dp, c.outlineVariant)
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.Top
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
                        enabled = !busy && !uploadingVideo && !scanningRecipeImage,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(36.dp)
                    ) {
                        Icon(Icons.Default.PhotoCamera, "Change recipe photo", modifier = Modifier.size(18.dp))
                    }
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val hasTitleError = titleError.isNotBlank()
                    OutlinedTextField(
                        value = draft.title,
                        onValueChange = { input ->
                            val capped = input.take(150)
                            formSectionError = ""
                            vm.editDraft(draft.copy(title = capped))
                            if (titleError.isNotBlank()) {
                                titleError = if (capped.trim().isEmpty()) "Recipe name is required." else ""
                            }
                        },
                        label = { Text("Recipe name *") },
                        placeholder = { Text("e.g. Spicy Garlic Noodles") },
                        supportingText = {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (hasTitleError) "" else "Max 150 characters",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.onSurfaceVariant
                                )
                                Text(
                                    text = "${draft.title.length}/150",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (hasTitleError) c.error else c.onSurfaceVariant
                                )
                            }
                        },
                        isError = hasTitleError,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = if (hasTitleError) c.error else c.onSurface
                        ),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )
                    if (hasTitleError) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Error,
                                contentDescription = null,
                                tint = c.error,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = titleError,
                                style = MaterialTheme.typography.bodySmall,
                                color = c.error,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }

        RecipeScanSection(
            imagePath = draft.image,
            isScanning = scanningRecipeImage,
            enabled = !busy && !uploadingVideo,
            scanError = recipeScanError,
            onScanClick = { runRecipeScan(draft.image) },
            onDismissError = { recipeScanError = "" }
        )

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
                            when {
                                editorOffline && draft.wasPublished -> "Last known status: Published."
                                editorOffline && isEditingExisting -> "Connect to the internet to check publication status."
                                draft.publish -> "Visible to other users"
                                else -> "Only visible in My recipes"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = c.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = draft.publish,
                        onCheckedChange = {
                            if (!isDeviceOnline(context)) formSectionError = "Connect to the internet and try again."
                            else vm.editDraft(draft.copy(publish = it))
                        },
                        enabled = !editorOffline && !busy && !uploadingVideo && !scanningRecipeImage
                    )
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.weight(1f)) {
                        UnitDropdown(
                            label = "Cuisine",
                            value = draft.cuisine.ifBlank { "Unspecified" },
                            options = listOf("Unspecified", "Malaysian", "Malay", "Chinese", "Indian", "Asian", "Western"),
                            enabled = !busy && !uploadingVideo && !scanningRecipeImage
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
                            enabled = !busy && !uploadingVideo && !scanningRecipeImage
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
                    enabled = !busy && !uploadingVideo && !scanningRecipeImage
                )

                UnitDropdown(
                    label = "Dish type",
                    value = draft.dishType.ifBlank { "Unspecified" },
                    options = listOf("Unspecified", "Rice dishes", "Noodles", "Light meals", "Desserts"),
                    enabled = !busy && !uploadingVideo && !scanningRecipeImage
                ) {
                    vm.editDraft(draft.copy(dishType = if (it == "Unspecified") "" else it))
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = c.surface,
            border = BorderStroke(1.dp, if (ingredientSectionError.isNotBlank()) c.error else c.outlineVariant)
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
                            "${draft.ingredients.size + draft.unresolved.size}/50",
                            style = MaterialTheme.typography.labelMedium,
                            color = c.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                if (ingredientSectionError.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.Error, null, tint = c.error, modifier = Modifier.size(16.dp))
                        Text(
                            ingredientSectionError,
                            style = MaterialTheme.typography.bodySmall,
                            color = c.error,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                if (draft.unresolved.isNotEmpty()) {
                    Surface(shape = RoundedCornerShape(14.dp), color = c.errorContainer) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("${draft.unresolved.size} ingredient(s) need review", fontWeight = FontWeight.Bold, color = c.onErrorContainer)
                            Text(
                                "Match unknown ingredients or remove repeated entries. To change a matched ingredient quantity, edit the existing row. Quantities are never combined automatically.",
                                style = MaterialTheme.typography.bodySmall,
                                color = c.onErrorContainer
                            )
                            draft.unresolved.forEachIndexed { index, row ->
                                val key = scanIngredientKey(row.name)
                                val isDuplicate = draft.ingredients.any {
                                    scanIngredientKey(it.name) == key
                                } || draft.unresolved.take(index).any {
                                    scanIngredientKey(it.name) == key
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(row.name, fontWeight = FontWeight.Medium)
                                        Text("${row.quantity} ${recipeUnitName(row.unit)}", style = MaterialTheme.typography.labelMedium)
                                        if (isDuplicate) {
                                            Text("Duplicate ingredient — review or remove", style = MaterialTheme.typography.bodySmall, color = c.onErrorContainer)
                                        }
                                    }
                                    TextButton(onClick = {
                                        resolvingIngredient = index
                                        editingIngredient = -1
                                        ingredientQuery = row.name
                                        selectedIngredient = 0
                                        ingredientName = ""
                                        ingredientQuantity = row.quantity
                                        ingredientUnit = recipeUnitName(row.unit)
                                        ingredientImage = ""
                                        fieldError = ""
                                        ingredientExpanded = false
                                        pickingIngredient = true
                                    }) { Text("Match") }
                                    IconButton(onClick = {
                                        vm.editDraft(vm.draft.value.copy(
                                            unresolved = vm.draft.value.unresolved.filterIndexed { i, _ -> i != index }
                                        ))
                                        ingredientSectionError = vm.draft.value.ingredientProblem().orEmpty()
                                    }) {
                                        Icon(Icons.Default.DeleteOutline, "Remove ${row.name}")
                                    }
                                }
                            }
                        }
                    }
                }

                if (draft.ingredients.isEmpty() && draft.unresolved.isEmpty()) {
                    Text(
                        "Add 1–50 ingredients. Swipe left on an item to remove it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onSurfaceVariant
                    )
                }

                draft.ingredients.forEachIndexed { index, row ->
                    val normUnit = recipeUnitName(row.unit)
                    val hasConflict = row.name in conflictNames
                    val displayName = if (row.name.isBlank() || row.name == "Ingredient #${row.id}") {
                        catalogNames[row.id]?.takeIf { it.isNotBlank() } ?: row.name
                    } else {
                        row.name
                    }
                    key("${row.id}_$index") {
                        SwipeToDeleteDraftIngredientRow(
                            onDelete = {
                                ingredientSectionError = ""
                                vm.editDraft(
                                    draft.copy(
                                        ingredients = draft.ingredients.filterIndexed { i, _ -> i != index }
                                    )
                                )
                            }
                        ) {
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
                                        Text(displayName, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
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
                                        ingredientName = displayName
                                        ingredientQuantity = row.quantity
                                        ingredientUnit = normUnit
                                        ingredientImage = row.image
                                        fieldError = ""
                                        ingredientExpanded = false
                                        pickingIngredient = true
                                    }) { Icon(Icons.Default.Edit, "Edit ${row.name}", Modifier.size(19.dp)) }
                                    IconButton(onClick = {
                                        ingredientSectionError = ""
                                        vm.editDraft(draft.copy(ingredients = draft.ingredients.filterIndexed { i, _ -> i != index }))
                                    }) { Icon(Icons.Default.DeleteOutline, "Remove ${row.name}", Modifier.size(19.dp)) }
                                }
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = {
                        if (draft.ingredients.size + draft.unresolved.size >= 50) {
                            ingredientSectionError = "Maximum 50 ingredients allowed per recipe."
                            return@OutlinedButton
                        }
                        ingredientSectionError = ""
                        resolvingIngredient = -1
                        editingIngredient = -1
                        selectedIngredient = 0
                        ingredientQuery = ""
                        ingredientName = ""
                        ingredientQuantity = "1"
                        ingredientUnit = "pcs"
                        fieldError = ""
                        ingredientExpanded = false
                        pickingIngredient = true
                    },
                    enabled = !busy && !uploadingVideo && !scanningRecipeImage,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Add, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Add ingredient")
                }
            }
        }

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
                        enabled = !busy && !uploadingVideo && !scanningRecipeImage,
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

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = c.surface,
            border = BorderStroke(1.dp, if (stepSectionError.isNotBlank()) c.error else c.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AuthorStepsEditor(
                    draft.steps, draft.stepTimers, !busy && !uploadingVideo && !scanningRecipeImage,
                    savingError = showStepErrors
                ) { newSteps, newTimers ->
                    stepSectionError = ""
                    vm.editDraft(draft.copy(steps = newSteps, stepTimers = newTimers))
                }
                if (stepSectionError.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.Error, null, tint = c.error, modifier = Modifier.size(16.dp))
                        Text(
                            stepSectionError,
                            style = MaterialTheme.typography.bodySmall,
                            color = c.error,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
                Text(
                    "Timers are optional.",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.onSurfaceVariant
                )
            }
        }

        if (videoUploadError.isNotBlank()) {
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
                    Icon(
                        imageVector = Icons.Default.WifiOff,
                        contentDescription = null,
                        tint = c.onErrorContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = videoUploadError,
                        color = c.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
        if (formSectionError.isNotBlank()) {
            Surface(shape = RoundedCornerShape(12.dp), color = c.errorContainer) {
                Text(
                    formSectionError,
                    color = c.onErrorContainer,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        Button(
            onClick = ::submitRecipeSave,
            enabled = !editorOffline && !busy && !uploadingVideo && !scanningRecipeImage && draft.unresolved.isEmpty() && conflictNames.isEmpty(),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp),
            shape = RoundedCornerShape(14.dp)
        ) {
            if (uploadingVideo || busy) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(if (uploadingVideo) "Uploading video..." else "Saving...", fontWeight = FontWeight.Bold)
            } else {
                Text(
                    if (isEditingExisting || draft.recipeId != 0L) "Save changes" else if (draft.publish) "Publish recipe" else "Save recipe",
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (canDeleteRecipe) {
            OutlinedButton(
                onClick = { confirmDelete = true },
                enabled = !editorOffline && !busy && !uploadingVideo && !scanningRecipeImage,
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

    if (confirmPublish) AlertDialog(
        onDismissRequest = { if (!busy) confirmPublish = false },
        title = { Text("Publish recipe?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Other users will be able to view this recipe.")
                if (editorOffline) FeedbackBanner(
                    "Connect to the internet and try again.", failure = FeedbackFailure.OFFLINE
                )
            }
        },
        confirmButton = {
            TextButton(enabled = !editorOffline && !busy, onClick = {
                confirmPublish = false
                executeSave()
            }) { Text("Publish") }
        },
        dismissButton = { TextButton(onClick = { confirmPublish = false }) { Text("Cancel") } }
    )

    if (confirmHide) AlertDialog(
        onDismissRequest = { if (!busy) confirmHide = false },
        title = { Text("Hide recipe from community?") },
        text = { Text("It will remain in My recipes. Existing comments, ratings and favourites are kept.") },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = { confirmHide = false; executeSave() }
            ) { Text("Hide recipe") }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = { confirmHide = false }) { Text("Cancel") }
        }
    )
    if (confirmDelete && canDeleteRecipe) AlertDialog(
        onDismissRequest = { if (!busy) confirmDelete = false },
        title = { Text("Delete recipe permanently?") },
        text = { Text("This also deletes its personal recipe, community post, comments, ratings and favourites. This cannot be undone.") },
        confirmButton = {
            TextButton(
                enabled = !editorOffline && !busy,
                onClick = {
                    if (vmBusy || recipeBusy || localSubmitting) return@TextButton
                    confirmDelete = false
                    if (!isDeviceOnline(context)) {
                        onDeleteStatus("Go online to delete this recipe.")
                        return@TextButton
                    }
                    localSubmitting = true
                    val idToDelete = draft.recipeId
                    recipeVm.deleteRecipeEverywhere(
                        recipeId = idToDelete,
                        onComplete = {
                            localSubmitting = false
                            onDeleted(idToDelete)
                        },
                        onFailure = { message ->
                            localSubmitting = false
                            recipeVm.clearError()
                            onDeleteStatus(message)
                        }
                    )
                }
            ) { Text("Delete", color = c.error) }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = { confirmDelete = false }) { Text("Cancel") }
        }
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
    if (pickingIngredient) {
        var unitMenuOpen by remember { mutableStateOf(false) }
        LaunchedEffect(pickingIngredient) {
            if (!pickingIngredient) unitMenuOpen = false
        }
        ModalBottomSheet(onDismissRequest = {
            unitMenuOpen = false
            ingredientExpanded = false
            pickingIngredient = false
            editingIngredient = -1
            resolvingIngredient = -1
        }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    if (editingIngredient in draft.ingredients.indices) "Edit ingredient" else "Add ingredient",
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
                if (editingIngredient !in draft.ingredients.indices) {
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
                        selectedKey = selectedIngredient.takeIf { it != 0L }?.toString(),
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
                                    if (resolvingIngredient !in draft.unresolved.indices) {
                                        val nextUnit = recipeUnitName(row.str("unit"))
                                            .takeIf { it in recipeUnits } ?: "pcs"
                                        val prevUnit = recipeUnitName(ingredientUnit)
                                        val currentQty = ingredientQuantity.trim().replace(',', '.').toDoubleOrNull()
                                        if (currentQty != null && currentQty.isFinite() && prevUnit != nextUnit) {
                                            val (w, wu) = resolveIngredientUnitQuantity(row, nextUnit)
                                            UnitConversionHelper.convert(currentQty, prevUnit, nextUnit, w, wu)?.let { conv ->
                                                if (conv.isFinite()) {
                                                    ingredientQuantity = BigDecimal.valueOf(conv)
                                                        .stripTrailingZeros()
                                                        .toPlainString()
                                                }
                                            }
                                        }
                                        ingredientUnit = nextUnit
                                    }
                                    ingredientExpanded = false
                                }
                            }
                        },
                        onCustom = {
                            vm.clearError()
                            unitMenuOpen = false
                            ingredientExpanded = false
                            pickingIngredient = false
                            onCreateCustomIngredient(ingredientQuery.trim().take(50))
                        },
                        thumbnail = { choice ->
                            val row = catalog.firstOrNull { it.long("id").toString() == choice.key }
                            RecipePhoto(
                                row?.str("image").orEmpty().ifBlank { choice.name.lowercase() },
                                Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)),
                                false
                            )
                        }
                    )
                }
                if (selectedIngredient != 0L) {
                    val (unitQtyPreview, unitQtyLabel) = resolveIngredientUnitQuantity(selectedCatalogRow, ingredientUnit)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Selected: $ingredientName", fontWeight = FontWeight.Bold)
                        if (unitQtyPreview != null && unitQtyLabel != null && unitQtyPreview.isFinite()) {
                            Text(
                                "Unit weight: 1 pcs = ${BigDecimal.valueOf(unitQtyPreview).stripTrailingZeros().toPlainString()} $unitQtyLabel",
                                style = MaterialTheme.typography.bodySmall,
                                color = c.onSurfaceVariant
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = ingredientQuantity,
                        onValueChange = {
                            ingredientQuantity = it
                            fieldError = ""
                        },
                        label = { Text("Quantity") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        isError = quantityInputProblem(ingredientQuantity, ingredientUnit, 2_000_000.0) != null,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 56.dp),
                        shape = RoundedCornerShape(12.dp)
                    )
                    val selectUnit: (String) -> Unit = { nextRawUnit ->
                        val prevCanonical = recipeUnitName(ingredientUnit)
                        val nextCanonical = recipeUnitName(nextRawUnit)
                        val currentQty = ingredientQuantity.trim().replace(',', '.').toDoubleOrNull()
                        if (currentQty != null && currentQty.isFinite() && prevCanonical != nextCanonical) {
                            val (w, wu) = resolveIngredientUnitQuantity(selectedCatalogRow, prevCanonical)
                            val converted = UnitConversionHelper.convert(currentQty, prevCanonical, nextCanonical, w, wu)
                            if (converted != null && converted.isFinite()) {
                                ingredientQuantity = BigDecimal.valueOf(converted)
                                    .stripTrailingZeros()
                                    .toPlainString()
                            }
                        }
                        ingredientUnit = nextCanonical
                        fieldError = ""
                    }
                    ExposedDropdownMenuBox(
                        expanded = unitMenuOpen && !busy && pickingIngredient,
                        onExpandedChange = { open ->
                            if (!busy && pickingIngredient) unitMenuOpen = open
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        OutlinedTextField(
                            value = recipeUnitName(ingredientUnit),
                            onValueChange = {},
                            readOnly = true,
                            enabled = !busy,
                            label = { Text("Unit") },
                            singleLine = true,
                            modifier = Modifier
                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth()
                                .heightIn(min = 56.dp),
                            shape = RoundedCornerShape(12.dp),
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(
                                    expanded = unitMenuOpen && !busy && pickingIngredient
                                )
                            }
                        )
                        ExposedDropdownMenu(
                            expanded = unitMenuOpen && !busy && pickingIngredient,
                            onDismissRequest = { unitMenuOpen = false }
                        ) {
                            recipeUnits.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option) },
                                    onClick = {
                                        selectUnit(option)
                                        unitMenuOpen = false
                                    }
                                )
                            }
                        }
                    }
                }
                val quantityError = quantityInputProblem(ingredientQuantity, ingredientUnit, 2_000_000.0)
                (quantityError ?: fieldError.takeIf { it.isNotBlank() })?.let {
                    Text(it, color = c.error, style = MaterialTheme.typography.bodySmall)
                }
                Button(
                    enabled = !busy && selectedIngredient != 0L && quantityError == null,
                    onClick = {
                        val canonicalPickedUnit = recipeUnitName(ingredientUnit)
                        val processedValue = ingredientQuantity.trim().replace(',', '.').toDoubleOrNull()
                            ?.takeIf { it.isFinite() }
                        val validEditIndex = editingIngredient.takeIf { it in draft.ingredients.indices } ?: -1
                        val validResolveIndex = resolvingIngredient.takeIf { it in draft.unresolved.indices } ?: -1

                        val duplicate = draft.ingredients.withIndex().any { (index, item) ->
                            index != validEditIndex && item.id == selectedIngredient
                        }

                        val candidateRow = selectedCatalogRow ?: buildJsonObject {
                            put("name", ingredientName)
                            put("category", "")
                        }
                        val blockedByDiet = dietaryMode != DietaryMode.UNSPECIFIED &&
                                DietaryCheckHelper.isBlocked(dietaryMode, candidateRow)

                        fieldError = when {
                            selectedIngredient == 0L -> "Select an ingredient."
                            blockedByDiet -> DietaryCheckHelper.errorText(dietaryMode, ingredientName)
                            processedValue == null -> "Enter a valid quantity."
                            quantityError != null -> quantityError
                            duplicate ->
                                "Already in this recipe. Edit the existing quantity or remove the duplicate scan entry."
                            else -> ""
                        }

                        if (fieldError.isEmpty() && processedValue != null) {
                            val formattedQty = if (canonicalPickedUnit in listOf("pcs")) {
                                BigDecimal.valueOf(processedValue).stripTrailingZeros().toPlainString()
                            } else {
                                ingredientQuantity.trim().replace(',', '.')
                            }
                            val row = DraftIngredient(
                                id = selectedIngredient,
                                name = ingredientName,
                                quantity = formattedQty,
                                unit = canonicalPickedUnit,
                                image = ingredientImage
                            )
                            val ingredients = when {
                                validEditIndex >= 0 -> draft.ingredients.mapIndexed { i, old ->
                                    if (i == validEditIndex) row else old
                                }
                                else -> draft.ingredients + row
                            }
                            ingredientSectionError = ""
                            unitMenuOpen = false
                            ingredientExpanded = false
                            vm.editDraft(
                                draft.copy(
                                    ingredients = ingredients,
                                    unresolved = if (validResolveIndex >= 0) {
                                        draft.unresolved.filterIndexed { i, _ -> i != validResolveIndex }
                                    } else {
                                        draft.unresolved
                                    }
                                )
                            )
                            pickingIngredient = false
                            editingIngredient = -1
                            resolvingIngredient = -1
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp),
                    shape = RoundedCornerShape(12.dp)
                ) { Text(if (editingIngredient in draft.ingredients.indices) "Save ingredient" else "Add ingredient") }
            }
        }
    }
}

@Composable
internal fun RecipeScanSection(
    imagePath: String,
    isScanning: Boolean,
    enabled: Boolean,
    scanError: String,
    onScanClick: () -> Unit,
    onDismissError: () -> Unit
) {
    val c = MaterialTheme.colorScheme

    OutlinedButton(
        onClick = onScanClick,
        enabled = enabled && !isScanning && imagePath.isNotBlank(),
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp)
    ) {
        if (isScanning) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
            Text("Scanning recipe...")
        } else {
            Icon(Icons.Default.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Scan")
        }
    }

    if (scanError.isNotBlank()) {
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
                Icon(
                    imageVector = Icons.Default.ErrorOutline,
                    contentDescription = null,
                    tint = c.onErrorContainer,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = scanError,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.onErrorContainer,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onDismissError,
                    modifier = Modifier.size(22.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Dismiss",
                        tint = c.onErrorContainer,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}

private fun offlineVideoMessage(rawError: String? = null): String {
    val detail = rawError?.trim().orEmpty()
    return if (detail.isNotBlank() && !detail.contains("unable to resolve host", ignoreCase = true) &&
        !detail.contains("network", ignoreCase = true) && !detail.contains("offline", ignoreCase = true) &&
        !detail.contains("timeout", ignoreCase = true) && !detail.contains("failed to connect", ignoreCase = true)
    ) {
        detail
    } else {
        "No internet connection. Connect to Wi-Fi or mobile data to upload your cooking video."
    }
}

internal fun isDeviceOnline(context: android.content.Context): Boolean {
    val cm = context.getSystemService(android.content.Context.CONNECTIVITY_SERVICE)
            as? android.net.ConnectivityManager ?: return true
    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false
    return caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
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
    val loading by vm.loading.collectAsState()
    val detailIssue by vm.detailIssue.collectAsState()
    val offline = rememberDeviceConnectivity().offline
    val currentPostId = post.long("id")
    var commentIssue by remember { mutableStateOf<Pair<String, FeedbackFailure>?>(null) }
    var ratingIssue by remember { mutableStateOf<Pair<String, FeedbackFailure>?>(null) }
    var deleteIssue by remember { mutableStateOf<Pair<String, FeedbackFailure>?>(null) }
    var likeIssue by remember { mutableStateOf<Triple<Long, String, FeedbackFailure>?>(null) }
    var commentSuccess by remember { mutableStateOf<String?>(null) }
    var ratingSuccess by remember { mutableStateOf<String?>(null) }
    val c = MaterialTheme.colorScheme
    var editor by rememberSaveable { mutableStateOf(false) }
    var commentId by rememberSaveable { mutableLongStateOf(0) }
    var text by rememberSaveable { mutableStateOf("") }
    var commentLimitReached by rememberSaveable { mutableStateOf(false) }
    var rating by rememberSaveable { mutableIntStateOf(0) }
    var commentRequest by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
    var deleteId by rememberSaveable { mutableLongStateOf(0) }
    val myRating = data.long("myRating").toInt()
    val reportScope = rememberCoroutineScope()
    var reportId by rememberSaveable(currentPostId) { mutableLongStateOf(0L) }
    var reportReason by rememberSaveable(currentPostId) { mutableStateOf("Spam") }
    var reportDescription by rememberSaveable(currentPostId) { mutableStateOf("") }
    var reporting by remember { mutableStateOf(false) }
    var reportError by remember { mutableStateOf<String?>(null) }
    var reportSuccess by remember { mutableStateOf(false) }
    val reviewScroll = rememberLazyListState()
    LaunchedEffect(focusCommentId, data) {
        val index = data.rows("comments").indexOfFirst { it.long("id") == focusCommentId }
        if (focusCommentId > 0 && index >= 0) {
            reviewScroll.animateScrollToItem(index + 3 + if (commentSuccess != null) 1 else 0)
        }
    }
    LazyColumn(
        modifier, state = reviewScroll,
        contentPadding = PaddingValues(18.dp, 12.dp, 18.dp, 30.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            if (offline || detailIssue != null) {
                FeedbackBanner(
                    title = if (offline) "You’re offline. Showing previously loaded reviews."
                    else "Couldn’t refresh comments and ratings.",
                    failure = if (offline) FeedbackFailure.OFFLINE else detailIssue,
                    actionLabel = if (offline) null else "Retry",
                    enabled = !loading && !busy,
                    onAction = { vm.loadDetail(currentPostId, keepVisible = true) }
                )
                Spacer(Modifier.height(12.dp))
            }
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
                            IconButton(onClick = { rating = value; ratingIssue = null; ratingSuccess = null }, enabled = !busy && !loading) {
                                Icon(
                                    if (value <= (if (rating > 0) rating else myRating)) Icons.Default.Star else Icons.Default.StarBorder,
                                    "$value stars",
                                    tint = Color(0xFFF5B921),
                                    modifier = Modifier.size(31.dp)
                                )
                            }
                        }
                    }
                    ratingIssue?.let { (message, failure) ->
                        FeedbackBanner(message, failure = failure, actionFailed = failure != FeedbackFailure.OFFLINE)
                    }
                    ratingSuccess?.let { FeedbackBanner(it, success = true) }
                    if (rating == 0 && ratingSuccess == null) {
                        Text("Select a star rating to submit.", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                    }
                    Button(
                        onClick = {
                            ratingIssue = null
                            ratingSuccess = null
                            vm.submitReview(ReviewAction.RATE, currentPostId, buildJsonObject { put("value", rating) },
                                onFailure = { message, failure -> ratingIssue = message to failure }
                            ) {
                                ratingSuccess = if (myRating > 0) "Rating updated." else "Rating submitted."
                            }
                        },
                        enabled = rating in 1..5 && !busy && !loading && ratingSuccess == null,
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
                TextButton(onClick = {
                    commentId = 0
                    text = ""
                    commentLimitReached = false
                    commentIssue = null
                    commentSuccess = null
                    commentRequest = UUID.randomUUID().toString()
                    editor = true
                }, enabled = !busy && !loading) {
                    Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                    Text("Comment")
                }
            }
        }
        commentSuccess?.let { message -> item { FeedbackBanner(message, success = true) } }
        if (!offline && detailIssue == null && !loading && data.rows("comments").isEmpty()) item {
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
                                likeIssue = null
                                vm.submitReview(
                                    ReviewAction.LIKE,
                                    currentPostId,
                                    buildJsonObject { put("commentId", row.long("id")); put("enabled", !row.flag("liked")) },
                                    onFailure = { message, failure -> likeIssue = Triple(row.long("id"), message, failure) }
                                )
                            },
                            enabled = !busy && !loading,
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
                        if (vm.userId.isNotBlank()) Box {
                            IconButton(onClick = { menuOpen = true }, enabled = !busy) {
                                Icon(Icons.Default.MoreVert, "Comment options", Modifier.size(20.dp))
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                if (row.str("owner") == vm.userId) {
                                    DropdownMenuItem(text = { Text("Edit") }, onClick = {
                                        menuOpen = false
                                        commentId = row.long("id")
                                        commentIssue = null
                                        commentSuccess = null
                                        text = row.str("text")
                                        commentLimitReached = text.length >= 1000
                                        editor = true
                                    })
                                    DropdownMenuItem(text = { Text("Delete") }, onClick = {
                                        menuOpen = false
                                        deleteIssue = null
                                        deleteId = row.long("id")
                                    })
                                } else {
                                    DropdownMenuItem(text = { Text("Report review") }, enabled = !offline && !reporting, onClick = {
                                        menuOpen = false
                                        reportId = row.long("id")
                                        reportReason = "Spam"
                                        reportDescription = ""
                                        reportError = null
                                    })
                                }
                            }
                        }
                    }
                    ReadableText(row.str("text"))
                    likeIssue?.takeIf { it.first == row.long("id") }?.let { (_, message, failure) ->
                        FeedbackBanner(message, failure = failure, actionFailed = failure != FeedbackFailure.OFFLINE)
                    }
                }
            }
        }
    }
    if (reportSuccess) AlertDialog(onDismissRequest = { reportSuccess = false }, title = { Text("Report submitted") }, text = { Text("An administrator will review your report.") }, confirmButton = { TextButton(onClick = { reportSuccess = false }) { Text("OK") } })
    if (reportId != 0L) AlertDialog(
        onDismissRequest = { if (!reporting) reportId = 0L },
        title = { Text("Report review") },
        text = { Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            listOf("Spam", "Offensive language", "Harassment", "Misleading information", "Other").forEach { reason ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = reportReason == reason, onClick = { reportReason = reason }, enabled = !reporting)
                    Text(reason)
                }
            }
            OutlinedTextField(reportDescription, { if (it.length <= 500) reportDescription = it }, label = { Text("Explanation (optional except Other)") }, enabled = !reporting)
            reportError?.let { Text(it, color = c.error) }
            if (reporting) LinearProgressIndicator(Modifier.fillMaxWidth())
        } },
        dismissButton = { TextButton(onClick = { reportId = 0L }, enabled = !reporting) { Text("Cancel") } },
        confirmButton = { TextButton(enabled = !reporting && !offline && (reportReason != "Other" || reportDescription.isNotBlank()), onClick = {
            reporting = true; reportError = null
            reportScope.launch {
                try {
                    supabase.postgrest.rpc("report_recipe_review", buildJsonObject { put("target", reportId); put("reason", reportReason); put("description", reportDescription.trim()) })
                    reportId = 0L; reportSuccess = true
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (e: Exception) { reportError = if (e.message.orEmpty().contains("already reported", true)) "You already reported this review." else "Could not submit report. Please try again." }
                finally { reporting = false }
            }
        }) { Text("Submit report") } }
    )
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
                onValueChange = {
                    val cleaned = cleanInput(it, 1000, 6)
                    commentLimitReached = cleaned.length == 1000
                    text = if (cleaned.lastOrNull()?.isHighSurrogate() == true) cleaned.dropLast(1) else cleaned
                    commentIssue = null
                },
                placeholder = { Text("Share a cooking tip or your experience…") },
                supportingText = {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            when {
                                text.isBlank() -> if (commentId == 0L) "Enter a comment to post." else "Enter a comment to save."
                                commentLimitReached -> "1,000-character limit reached."
                                else -> ""
                            },
                            modifier = Modifier.weight(1f)
                        )
                        Text("${text.length}/1000")
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                minLines = 4,
                maxLines = 6,
                shape = RoundedCornerShape(14.dp)
            )
            commentIssue?.let { (message, failure) ->
                FeedbackBanner(message, failure = failure, actionFailed = failure != FeedbackFailure.OFFLINE)
            }
            Button(
                onClick = {
                    val action = if (commentId == 0L) ReviewAction.POST else ReviewAction.EDIT
                    commentIssue = null
                    vm.submitReview(
                        action,
                        currentPostId,
                        buildJsonObject {
                            put("commentId", commentId)
                            put("text", text.trim())
                            put("requestId", commentRequest)
                        },
                        onFailure = { message, failure -> commentIssue = message to failure }
                    ) {
                        commentSuccess = action.confirmation
                        editor = false
                        text = ""
                        commentRequest = UUID.randomUUID().toString()
                    }
                },
                enabled = text.isNotBlank() && !busy && !loading,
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
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("The comment and its likes will be removed.")
                deleteIssue?.let { (message, failure) ->
                    FeedbackBanner(message, failure = failure, actionFailed = failure != FeedbackFailure.OFFLINE)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    deleteIssue = null
                    vm.submitReview(ReviewAction.DELETE, currentPostId, buildJsonObject { put("commentId", deleteId) },
                        onFailure = { message, failure -> deleteIssue = message to failure }
                    ) {
                        commentSuccess = ReviewAction.DELETE.confirmation
                        deleteId = 0
                    }
                },
                enabled = !busy && !loading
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

@Composable
internal fun SpRecipeStyleSnackbar(
    data: SnackbarData,
    palette: SpSemanticPalette,
    modifier: Modifier = Modifier
) {
    SpRecipeStyleSnackbar(
        message = data.visuals.message,
        actionLabel = data.visuals.actionLabel,
        onAction = { data.performAction() },
        onDismiss = { data.dismiss() },
        palette = palette,
        modifier = modifier
    )
}

@Composable
internal fun SpRecipeStyleSnackbar(
    message: String,
    palette: SpSemanticPalette,
    onDismiss: () -> Unit,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = palette.toastCardBg,
        border = BorderStroke(1.dp, palette.toastCardBorder),
        shadowElevation = 8.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = message,
                color = palette.toastCardFg,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            actionLabel?.let { label ->
                TextButton(
                    onClick = onAction,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = label,
                        color = palette.toastActionFg,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(30.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Dismiss",
                    tint = palette.toastCardFg,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}