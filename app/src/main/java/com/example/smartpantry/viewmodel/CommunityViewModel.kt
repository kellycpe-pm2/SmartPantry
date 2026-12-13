package com.example.smartpantry.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.example.smartpantry.Screen.CommunityScreen.cleanInput
import com.example.smartpantry.core.FeedbackFailure
import com.example.smartpantry.core.feedbackFailure
import com.example.smartpantry.core.isDeviceOffline
import com.example.smartpantry.model.DraftIngredient
import com.example.smartpantry.model.Ingredient
import com.example.smartpantry.model.RecipeDraft
import com.example.smartpantry.model.flag
import com.example.smartpantry.model.normalizedUnit
import com.example.smartpantry.model.number
import com.example.smartpantry.model.quantityText
import com.example.smartpantry.model.rows
import com.example.smartpantry.model.str
import com.example.smartpantry.model.words
import com.example.smartpantry.storage.local.AppDatabase
import com.example.smartpantry.storage.remote.CommunityRepository
import com.example.smartpantry.storage.remote.createIngredient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import java.util.UUID

internal enum class ReviewAction(val rpc: String, val instruction: String, val confirmation: String) {
    POST("comment", "post your comment", "Comment posted."),
    EDIT("comment", "save your comment", "Comment updated."),
    DELETE("delete_comment", "delete this comment", "Comment deleted."),
    RATE("rating", "submit your rating", "Rating updated."),
    LIKE("like", "update this like", "")
}

class CommunityViewModel(
    application: Application,
    private val saved: SavedStateHandle
) : AndroidViewModel(application) {
    private class ReadCache(val owner: String) {
        val feeds = mutableMapOf<String, List<JsonObject>>()
        val lastFeeds = mutableMapOf<String, List<JsonObject>>()
        val details = LinkedHashMap<Long, JsonObject>()
    }

    private companion object {
        // Shared by the Community, Home and notification entry points for the current session.
        var currentReadCache: ReadCache? = null
    }

    private val readCache: ReadCache
        get() {
            val owner = userId
            return currentReadCache?.takeIf { it.owner == owner } ?: ReadCache(owner).also { currentReadCache = it }
        }

    private val repo = CommunityRepository()
    private val codec = Json { ignoreUnknownKeys = true }
    private val draftPreferences = application.getSharedPreferences("recipe_editor_drafts", android.content.Context.MODE_PRIVATE)

    private val _posts = MutableStateFlow<List<JsonObject>>(emptyList())
    val posts = _posts.asStateFlow()

    private val _catalog = MutableStateFlow<List<JsonObject>>(emptyList())
    val catalog = _catalog.asStateFlow()

    private val _mine = MutableStateFlow<List<JsonObject>>(emptyList())
    val mine = _mine.asStateFlow()

    private val _detail = MutableStateFlow<JsonObject?>(null)
    val detail = _detail.asStateFlow()

    private val _draft = MutableStateFlow(
        runCatching { codec.decodeFromString<RecipeDraft>(saved["draft"] ?: "") }
            .getOrDefault(RecipeDraft())
    )
    val draft = _draft.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading = _loading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice = _notice.asStateFlow()

    private val _more = MutableStateFlow(false)
    val more = _more.asStateFlow()

    private val _recommendations = MutableStateFlow<List<JsonObject>>(emptyList())
    val recommendations = _recommendations.asStateFlow()

    private val _recommendationLoading = MutableStateFlow(false)
    val recommendationLoading = _recommendationLoading.asStateFlow()

    private val _recommendationIssue = MutableStateFlow<FeedbackFailure?>(null)
    internal val recommendationIssue = _recommendationIssue.asStateFlow()

    private val _pantryEmpty = MutableStateFlow(false)
    val pantryEmpty = _pantryEmpty.asStateFlow()

    private val _recommendationMore = MutableStateFlow(false)
    val recommendationMore = _recommendationMore.asStateFlow()

    private val _feedIssue = MutableStateFlow<FeedbackFailure?>(null)
    internal val feedIssue = _feedIssue.asStateFlow()
    private val _catalogIssue = MutableStateFlow<FeedbackFailure?>(null)
    internal val catalogIssue = _catalogIssue.asStateFlow()
    private val _publishIssue = MutableStateFlow<FeedbackFailure?>(null)
    internal val publishIssue = _publishIssue.asStateFlow()

    internal fun clearPublishIssue() { _publishIssue.value = null }

    private fun presentationFailure(t: Throwable, operation: String): FeedbackFailure {
        val issue = feedbackFailure(t, isDeviceOffline(getApplication<Application>()))
        android.util.Log.e("Community", "$operation failed", t)
        return issue
    }

    private var recommendationJob: Job? = null
    private var recommendationPage = 0
    private val _offlineFeedMessage = MutableStateFlow<String?>(null)
    internal val offlineFeedMessage = _offlineFeedMessage.asStateFlow()
    private val _detailIssue = MutableStateFlow<FeedbackFailure?>(null)
    internal val detailIssue = _detailIssue.asStateFlow()

    private var activeFilters: JsonObject = buildJsonObject {}
    private var recommendationMeals: List<String> = emptyList()

    // Reused across retries for the same recipeId until a publish succeeds
    private var activePublishRecipeId: Long? = null
    private var activePublishRequestId: String? = null

    fun loadRecommendations(search: String = "", append: Boolean = false, mealTypes: List<String>? = null) {
        recommendationJob?.cancel()
        if (mealTypes != null) recommendationMeals = mealTypes
        val requestedMeals = recommendationMeals
        val target = if (append) recommendationPage + 1 else 0
        recommendationJob = viewModelScope.launch {
            _recommendationLoading.value = true
            _recommendationIssue.value = null
            try {
                if (isDeviceOffline(getApplication<Application>())) {
                    _recommendationIssue.value = FeedbackFailure.OFFLINE
                    return@launch
                }
                val data = repo.recommendations(search.trim(), target, requestedMeals)
                _recommendations.value = if (append) {
                    (_recommendations.value + data.rows("posts")).distinctBy { it.long("recipeId") }
                } else {
                    data.rows("posts")
                }
                _pantryEmpty.value = data.flag("pantryEmpty")
                _recommendationMore.value = data.flag("hasMore")
                recommendationPage = target
            } catch (t: Throwable) {
                _recommendationIssue.value = presentationFailure(t, "Recommendations")
            } finally {
                if (kotlin.coroutines.coroutineContext[Job]?.isActive == true) {
                    _recommendationLoading.value = false
                }
            }
        }
    }

    private var loadJob: Job? = null
    private var detailJob: Job? = null
    private val _privateNeeds = MutableStateFlow<List<JsonObject>>(emptyList())
    val privateNeeds = _privateNeeds.asStateFlow()
    private var privateNeedsJob: Job? = null

    internal fun clearPrivateNeeds() {
        privateNeedsJob?.cancel()
        _privateNeeds.value = emptyList()
    }

    fun loadPrivateNeeds(recipeId: Long, keepVisible: Boolean = false) {
        if (keepVisible) privateNeedsJob?.cancel() else clearPrivateNeeds()
        privateNeedsJob = viewModelScope.launch {
            try {
                if (!isDeviceOnline(getApplication<Application>())) {
                    loadCatalogFromLocalDb()
                    return@launch
                }
                val owner = repo.userId()
                val result = repo.call("personal_needs", buildJsonObject { put("recipeId", recipeId) })
                if (repo.userId() == owner) _privateNeeds.value = result.rows("ingredients")
            } catch (t: Throwable) {
                if (!isDeviceOnline(getApplication<Application>())) {
                    runCatching { loadCatalogFromLocalDb() }
                } else {
                    failure(t)
                }
            }
        }
    }

    private var page = 0
    private var activeMode = "feed"
    private var activeSearch = ""
    private var activeCategory = "All"
    private var boundUser: String? = null
    val userId: String get() = runCatching { repo.userId() }.getOrDefault("")

    fun clearError() { _error.value = null }
    fun clearNotice() { _notice.value = null }

    private fun failure(t: Throwable) {
        if (t is CancellationException) throw t
        android.util.Log.e("Community", "Operation failed", t)
        _error.value = com.example.smartpantry.core.userMessage(t)
    }

    fun bindUser() {
        val id = userId
        if (id.isBlank()) return
        if (boundUser != id) {
            val savedOwner: String? = saved["draftOwner"]
            if (savedOwner != null && savedOwner != id) editDraft(RecipeDraft())
            saved["draftOwner"] = id
            clearRecipePreview()
            loadJob?.cancel()
            detailJob?.cancel()
            if (currentReadCache?.owner != id) currentReadCache = ReadCache(id)
            _offlineFeedMessage.value = null
            _detailIssue.value = null
            _posts.value = emptyList()
            _catalog.value = emptyList()
            _mine.value = emptyList()
            _detail.value = null
            _privateNeeds.value = emptyList()
            _recommendations.value = emptyList()
            recommendationMeals = emptyList()
            _recommendationIssue.value = null
            clearPublishIssue()
            _pantryEmpty.value = false
            _feedIssue.value = null
            _catalogIssue.value = null
            activePublishRecipeId = null
            activePublishRequestId = null
            boundUser = id
        }
    }

    internal suspend fun loadCatalogFromLocalDb() {
        val ctx = getApplication<Application>()
        val dao = AppDatabase.get(ctx).ingredientDao()
        val uid = userId
        val rows = withContext(Dispatchers.IO) {
            if (uid.isNotBlank()) dao.getAllForUser(uid) else emptyList()
        }
        if (uid != userId) return
        _catalog.value = rows.mapNotNull { item ->
            val id = item.ingredientId ?: return@mapNotNull null
            buildJsonObject {
                put("id", id)
                put("name", item.ingredientName)
                put("unit", item.unit.orEmpty().ifBlank { "pcs" })
                put("image", (item.localImagePath ?: item.image).orEmpty())
                put("category", item.category.orEmpty())
                item.weight?.let { put("unitQuantity", it); put("unitQuantityUnit", item.unit.orEmpty()) }
            }
        }.distinctBy { it.long("id") }
    }

    internal fun reloadIngredientPicker() {
        viewModelScope.launch {
            try {
                val remote = _catalog.value.filter { it.long("id") > 0L }
                loadCatalogFromLocalDb()
                _catalog.value = (_catalog.value + remote).distinctBy { it.long("id") }
            } catch (e: Exception) {
                failure(e)
            }
        }
    }

    fun feed(
        mode: String = activeMode,
        search: String = activeSearch,
        category: String = activeCategory,
        append: Boolean = false,
        keepVisible: Boolean = false,
        filters: JsonObject = activeFilters
    ) {
        bindUser()
        val owner = userId
        if (owner.isBlank()) return
        val modeChanged = activeMode != mode
        activeFilters = filters
        activeMode = mode
        activeSearch = search.trim()
        activeCategory = category
        loadJob?.cancel()
        if (!append) {
            page = 0
            if (modeChanged) _posts.value = readCache.lastFeeds[mode].orEmpty()
            if (!keepVisible || modeChanged) _more.value = false
        }
        val targetPage = if (append) page + 1 else 0
        loadJob = viewModelScope.launch {
            _loading.value = true
            _feedIssue.value = null
            _catalogIssue.value = null
            _offlineFeedMessage.value = null
            var readingCatalog = false
            try {
                if (isDeviceOffline(getApplication<Application>())) {
                    showOfflineFeed(mode, search, category, filters)
                    readingCatalog = true
                    loadCatalogFromLocalDb()
                    return@launch
                }
                val result = repo.call("feed", buildJsonObject {
                    put("mode", mode)
                    put("search", search.trim())
                    put("category", category)
                    put("page", targetPage)
                    filters.forEach { (k, v) -> put(k, v) }
                    if (category in listOf("Malaysian", "Malay", "Chinese", "Indian", "Asian", "Western")) {
                        put("cuisine", category)
                    }
                    if (category in listOf("Vegan", "Halal")) put("dietary", category)
                })
                if (owner != userId) return@launch
                val rows = result.rows("posts")
                _posts.value = if (append) (_posts.value + rows).distinctBy { it.long("id") } else rows
                readCache.lastFeeds[mode] = _posts.value
                if (search.isBlank() && category == "All" && filters.isEmpty()) readCache.feeds[mode] = _posts.value
                page = targetPage
                _more.value = rows.size == 30
                readingCatalog = true
                val data = repo.call("catalog")
                if (owner != userId) return@launch
                _catalog.value = data.rows("ingredients")
                _mine.value = data.rows("recipes")
            } catch (t: Exception) {
                if (t is CancellationException) throw t
                if (owner != userId) return@launch
                val issue = presentationFailure(t, if (readingCatalog) "Recipe catalogue" else "Community feed")
                if (readingCatalog) {
                    _catalogIssue.value = issue
                } else if (issue == FeedbackFailure.OFFLINE) {
                    showOfflineFeed(mode, search, category, filters)
                } else {
                    _feedIssue.value = issue
                }
            } finally {
                if (kotlin.coroutines.coroutineContext[Job]?.isActive == true) {
                    _loading.value = false
                }
            }
        }
    }

    private fun showOfflineFeed(mode: String, search: String, category: String, filters: JsonObject) {
        val cached = readCache.feeds[mode] ?: readCache.lastFeeds[mode].orEmpty()
        val filtered = filterLoadedCommunityPosts(cached, search, category, filters)
        _posts.value = filtered.rows
        _offlineFeedMessage.value = when {
            cached.isEmpty() && mode == "saved" -> "Connect to the internet to load your favourites."
            cached.isEmpty() -> "Connect to the internet to load community recipes."
            filtered.requiresNetwork -> "Connect to the internet to use this filter. Showing loaded recipes."
            _posts.value.isEmpty() -> "No matches in loaded recipes. Connect to the internet to see all recipes."
            else -> "Showing loaded recipes."
        }
        _feedIssue.value = FeedbackFailure.OFFLINE
        _more.value = false
    }

    fun loadDetail(id: Long, keepVisible: Boolean = false) {
        bindUser()
        val owner = userId
        if (owner.isBlank() || id <= 0L) return
        detailJob?.cancel()
        if (!keepVisible) _detail.value = null
        _detailIssue.value = null
        detailJob = viewModelScope.launch {
            _loading.value = true
            try {
                if (isDeviceOffline(getApplication<Application>())) {
                    _detail.value = readCache.details[id]
                    if (_detail.value == null) _detailIssue.value = FeedbackFailure.OFFLINE
                } else {
                    val result = repo.call("detail", buildJsonObject { put("postId", id) })
                    if (owner != userId) return@launch
                    if ((result["post"] as? JsonObject)?.long("id") != id) {
                        _detailIssue.value = FeedbackFailure.UNAVAILABLE
                    } else {
                        readCache.details[id] = result
                        if (readCache.details.size > 20) readCache.details.remove(readCache.details.keys.first())
                        _detail.value = result
                    }
                }
            } catch (t: Exception) {
                if (t is CancellationException) throw t
                if (owner != userId) return@launch
                _detailIssue.value = presentationFailure(t, "Recipe details")
                if (_detailIssue.value == FeedbackFailure.OFFLINE) _detail.value = readCache.details[id]
                if (_detailIssue.value == FeedbackFailure.UNAVAILABLE || _detailIssue.value == FeedbackFailure.PERMISSION) {
                    readCache.details.remove(id)
                    _detail.value = null
                }
            } finally {
                if (kotlin.coroutines.coroutineContext[Job]?.isActive == true) _loading.value = false
            }
        }
    }

    fun editDraft(value: RecipeDraft) {
        val sanitized = value.copy(
            description = cleanInput(value.description, 5000, 8),
            steps = value.steps.map { cleanInput(it, 500, 2) }
        )
        val next = if (sanitized != _draft.value && sanitized.requestId == _draft.value.requestId) {
            sanitized.copy(requestId = UUID.randomUUID().toString())
        } else {
            sanitized
        }
        val previous = _draft.value
        _draft.value = next
        saved["draft"] = codec.encodeToString(next)
        if (userId.isNotBlank()) saved["draftOwner"] = userId
        persistEditorDraft(previous)
    }

    private fun persistEditorDraft(previous: RecipeDraft) {
        val owner = userId.takeIf { it.isNotBlank() } ?: return
        val baseline = saved.get<String>("recipeDraftBaseline") ?: codec.encodeToString(RecipeDraft())
        if (hasDraftChanges()) {
            draftPreferences.edit()
                .putString(owner, codec.encodeToString(_draft.value))
                .putString("$owner.baseline", baseline)
                .apply()
        } else if (draftPreferences.getString(owner, null) == codec.encodeToString(previous)) {
            draftPreferences.edit().remove(owner).remove("$owner.baseline").apply()
        }
    }

    internal fun hasDraftChanges(value: RecipeDraft = _draft.value): Boolean {
        val baseline = saved.get<String>("recipeDraftBaseline")?.let {
            runCatching { codec.decodeFromString<RecipeDraft>(it) }.getOrNull()
        } ?: RecipeDraft()
        return value.copy(requestId = baseline.requestId) != baseline
    }

    internal fun setEditorDraft(value: RecipeDraft) {
        val encoded = codec.encodeToString(value)
        _draft.value = value
        saved["draft"] = encoded
        saved["recipeDraftBaseline"] = encoded
        if (userId.isNotBlank()) saved["draftOwner"] = userId
    }

    fun startNew(): Boolean {
        bindUser()
        val owner = userId
        val encoded = draftPreferences.getString(owner, null) ?: return false
        val value = runCatching { codec.decodeFromString<RecipeDraft>(encoded) }.getOrNull() ?: return false
        _draft.value = value
        saved["draft"] = encoded
        saved["recipeDraftBaseline"] = draftPreferences.getString("$owner.baseline", null)
        return hasDraftChanges()
    }

    fun resetDraft() {
        activePublishRecipeId = null
        activePublishRequestId = null
        _error.value = null
        setEditorDraft(RecipeDraft(requestId = UUID.randomUUID().toString()))
        val owner = userId
        if (owner.isNotBlank()) draftPreferences.edit().remove(owner).remove("$owner.baseline").apply()
    }

    private fun mutate(block: suspend () -> Unit) {
        if (_busy.value) return
        _busy.value = true
        _error.value = null
        viewModelScope.launch {
            try {
                block()
            } catch (t: Throwable) {
                failure(t)
            } finally {
                _busy.value = false
            }
        }
    }

    private suspend fun refreshCatalog() {
        if (!isDeviceOnline(getApplication<Application>())) {
            loadCatalogFromLocalDb()
            return
        }
        try {
            val data = repo.call("catalog")
            _catalog.value = data.rows("ingredients")
            _mine.value = data.rows("recipes")
        } catch (t: Throwable) {
            if (!isDeviceOnline(getApplication<Application>())) {
                loadCatalogFromLocalDb()
            } else {
                throw t
            }
        }
    }

    fun createRecipeIngredient(
        name: String,
        unit: String,
        category: String,
        imagePath: String = "",
        done: (DraftIngredient) -> Unit
    ) = mutate {
        val owner = repo.userId()
        val trimmed = name.trim()
        require(trimmed.length in 1..50 && trimmed.none { it.isISOControl() }) {
            "Enter an ingredient name with 1–50 characters on one line."
        }
        require(unit !in  com.example.smartpantry.model.recipeUnits) { "Choose a supported unit." }

        refreshCatalog()
        check(repo.userId() == owner) { "Please reopen this page after switching accounts." }

        val uploadedImage = repo.uploadImage(imagePath)
        check(repo.userId() == owner) { "Please reopen this page after switching accounts." }
        val now = System.currentTimeMillis()

        val created = createIngredient(
            Ingredient(
                ingredientName = trimmed,
                unit = unit,
                category = category,
                userId = owner,
                image = uploadedImage.takeIf { it.isNotBlank() },
                isPublish = false,
                createAt = now,
                updateAt = now
            )
        )
        check(repo.userId() == owner) { "Please reopen this page after switching accounts." }

        val id = checkNotNull(created.ingredientId) {
            "The server did not return an ingredient ID. Refresh the catalogue before retrying."
        }

        _catalog.value = (_catalog.value + buildJsonObject {
            put("id", id)
            put("name", created.ingredientName)
            put("unit", unit)
            put("image", created.image.orEmpty())
        }).distinctBy { it.long("id") }

        done(DraftIngredient(id, created.ingredientName, unit = unit, image = created.image.orEmpty()))
    }

    fun resolveUnresolvedIngredient(
        item: com.example.smartpantry.model.UnresolvedIngredient,
        category: String = "Other",
        imagePath: String = ""
    ) {
        val targetUnit = normalizedUnit(item.unit)
        val targetQty = item.quantity.trim().ifBlank { "1" }

        createRecipeIngredient(
            name = item.name,
            unit = targetUnit,
            category = category,
            imagePath = imagePath
        ) { created ->
            val current = _draft.value
            val resolvedItem = created.copy(quantity = targetQty, unit = targetUnit)
            val remainingUnresolved = current.unresolved.filterNot { candidate ->
                candidate.name.trim().equals(item.name.trim(), ignoreCase = true) &&
                        candidate.quantity == item.quantity &&
                        candidate.unit == item.unit
            }
            val updatedIngredients = (current.ingredients + resolvedItem)
                .distinctBy { "${it.id}_${it.name.trim().lowercase()}_${it.unit.lowercase()}" }

            editDraft(current.copy(ingredients = updatedIngredients, unresolved = remainingUnresolved))
        }
    }

    fun matchUnresolvedToCatalog(
        item: com.example.smartpantry.model.UnresolvedIngredient,
        catalogItem: JsonObject
    ) {
        val catalogId = catalogItem.long("id")
        if (catalogId <= 0L) return

        val catalogName = catalogItem.str("name").trim().ifBlank { item.name }
        val targetUnit = normalizedUnit(item.unit.ifBlank { catalogItem.str("unit") })
        val matchedItem = DraftIngredient(
            id = catalogId,
            name = catalogName,
            quantity = item.quantity.trim().ifBlank { "1" },
            unit = targetUnit,
            image = catalogItem.str("image")
        )

        val current = _draft.value
        val remainingUnresolved = current.unresolved.filterNot { candidate ->
            candidate.name.trim().equals(item.name.trim(), ignoreCase = true) &&
                    candidate.quantity == item.quantity &&
                    candidate.unit == item.unit
        }
        val updatedIngredients = (current.ingredients + matchedItem)
            .distinctBy { "${it.id}_${it.name.trim().lowercase()}_${it.unit.lowercase()}" }

        editDraft(current.copy(ingredients = updatedIngredients, unresolved = remainingUnresolved))
    }

    suspend fun syncDraftToCommunitySuspend(draft: RecipeDraft) {
        val owner = repo.userId()
        check(owner.isNotBlank()) { "Please sign in again." }
        draft.problem()?.let { throw IllegalArgumentException(it) }
        if (draft.unresolved.isNotEmpty()) {
            throw IllegalStateException("Please match or create all unresolved ingredients before saving.")
        }

        var value = draft
        val image = if (value.image.startsWith("https://")) {
            value.image
        } else {
            repo.uploadImage(value.image)
        }
        value = value.copy(image = image)
        val result = repo.call("save_recipe", buildJsonObject {
            put("requestId", value.requestId)
            put("recipeId", value.recipeId)
            put("title", value.title.trim())
            put("category", value.category)
            put("mealTypes", JsonArray(value.mealTypes.map { JsonPrimitive(it) }))
            put("publish", value.publish)
            put("cuisine", value.cuisine)
            put("dishType", value.dishType)
            put("dietary", if (value.vegan) "Vegan" else value.dietary)
            put("videoUrl", value.videoUrl.trim())
            put("description", value.description.trim())
            put("image", image)
            put("vegan", value.vegan)
            put("steps", JsonArray(value.steps.map { JsonPrimitive(it.trim()) }))
            put("stepTimers", JsonArray(value.steps.indices.map {
                value.stepTimers.getOrNull(it)?.let { seconds -> JsonPrimitive(seconds) } ?: JsonNull
            }))
            put("ingredients", JsonArray(value.ingredients.map {
                buildJsonObject {
                    put("id", it.id)
                    put("quantity", it.quantity.toDouble())
                    put("unit", it.unit)
                }
            }))
        })

        val communityId = result.long("recipeId")
        check(communityId > 0) { "Recipe could not be saved to Community." }

        _notice.value = if (value.publish) {
            "Recipe saved and published to Community."
        } else {
            "Recipe saved to My Recipes and Community."
        }
        feed(keepVisible = true)
    }

    suspend fun deleteCommunityRecipeOnly(communityRecipeId: Long) {
        val owner = repo.userId()
        check(owner.isNotBlank()) { "Please sign in again." }
        repo.v5("delete_recipe", buildJsonObject { put("recipeId", communityRecipeId) })
        if (_draft.value.recipeId == communityRecipeId) {
            resetDraft()
        }
        refreshCatalog()
        loadRecommendations()
    }

    fun openDraft(id: Long, ready: () -> Unit) = mutate {
        setEditorDraft(fetchRecipeDraft(id))
        ready()
    }

    internal suspend fun fetchRecipeDraft(id: Long): RecipeDraft {
        val r = repo.call("draft", buildJsonObject { put("recipeId", id) })
        return RecipeDraft(
            recipeId = id,
            title = r.str("title"),
            category = r.str("category", "Malaysian"),
            description = cleanInput(r.str("description"), 5000),
            videoUrl = r.str("videoUrl"),
            mealTypes = r.words("mealTypes"),
            stepTimers = (r["stepTimers"] as? JsonArray)?.map { it.jsonPrimitive.intOrNull }.orEmpty(),
            image = r.str("image"),
            vegan = r.flag("vegan"),
            cuisine = r.str("cuisine"),
            dishType = r.str("dishType"),
            dietary = r.str("dietary", "Unspecified"),
            publish = r.flag("published"),
            wasPublished = r.flag("published"),
            ingredients = r.rows("ingredients").map {
                DraftIngredient(
                    it.long("id"),
                    it.str("name"),
                    quantityText(it.number("quantity")),
                    normalizedUnit(it.str("unit")),
                    it.str("image")
                )
            },
            steps = r.words("steps").map { cleanInput(it, 500) }.ifEmpty { listOf("") }
        )
    }

    fun ingredientPhoto(uri: android.net.Uri, done: (String) -> Unit) = mutate {
        try {
            done(repo.importImage(getApplication(), uri))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            throw IllegalStateException(
                "Could not read this ingredient photo. Choose another image smaller than 20 MB, or continue without a photo."
            )
        }
    }

    fun photo(uri: android.net.Uri) = mutate {
        val path = repo.importImage(getApplication(), uri)
        editDraft(_draft.value.copy(image = path))
    }

    fun deletePersonal(id: Long, done: () -> Unit) = mutate {
        repo.v5("delete_recipe", buildJsonObject { put("recipeId", id) })
        refreshCatalog()
        loadRecommendations()
        _notice.value = "Recipe deleted, including its linked community post if it was published."
        done()
    }

    internal suspend fun saveVisibilityOnly(value: RecipeDraft): Boolean {
        if (value.recipeId <= 0 || value.publish == value.wasPublished ||
            hasDraftChanges(value.copy(publish = value.wasPublished))) return false
        if (value.publish) {
            repo.call("publish", buildJsonObject {
                put("recipeId", value.recipeId)
                put("requestId", value.requestId)
            })
        } else {
            val postId = _mine.value.firstOrNull { it.long("id") == value.recipeId }
                ?.long("postId")?.takeIf { it > 0 }
                ?: repo.call("catalog").rows("recipes")
                    .firstOrNull { it.long("id") == value.recipeId }?.long("postId")
            check(postId != null && postId > 0) { "Couldn’t find the published post. Refresh and try again." }
            repo.call("unpublish", buildJsonObject { put("postId", postId) })
            forgetDeletedRecipe(value.recipeId, keepDraft = true)
        }
        return true
    }

    fun publish(recipeId: Long, done: (Long) -> Unit) = mutate {
        val requestId = if (
            recipeId > 0L &&
            activePublishRecipeId == recipeId &&
            !activePublishRequestId.isNullOrBlank()
        ) {
            activePublishRequestId!!
        } else {
            UUID.randomUUID().toString().also {
                if (recipeId > 0L) {
                    activePublishRecipeId = recipeId
                    activePublishRequestId = it
                }
            }
        }

        clearPublishIssue()
        val result = try {
            repo.call(
                "publish",
                buildJsonObject {
                    put("recipeId", recipeId)
                    put("requestId", requestId)
                }
            )
        } catch (t: Throwable) {
            _publishIssue.value = presentationFailure(t, "Publish recipe")
            return@mutate
        }

        if (activePublishRecipeId == recipeId) {
            activePublishRecipeId = null
            activePublishRequestId = null
        }
        try {
            refreshCatalog()
        } catch (t: Throwable) {
            _catalogIssue.value = presentationFailure(t, "Refresh recipes after publishing")
        }
        _notice.value = "Recipe published to the community."
        done(result.long("postId"))
    }

    internal fun forgetDeletedRecipe(recipeId: Long, keepDraft: Boolean = false) {
        _mine.update { rows -> rows.filterNot { it.long("id") == recipeId } }
        _posts.update { rows -> rows.filterNot { it.long("recipeId") == recipeId } }
        readCache.feeds.replaceAll { _, rows -> rows.filterNot { it.long("recipeId") == recipeId } }
        readCache.lastFeeds.replaceAll { _, rows -> rows.filterNot { it.long("recipeId") == recipeId } }
        readCache.details.entries.removeAll { (_, data) ->
            (data["post"] as? JsonObject)?.long("recipeId") == recipeId
        }
        if ((_detail.value?.get("post") as? JsonObject)?.long("recipeId") == recipeId) {
            _detail.value = null
        }
        if (!keepDraft && _draft.value.recipeId == recipeId) resetDraft()
    }

    fun unpublish(postId: Long, done: () -> Unit) = mutate {
        repo.call("unpublish", buildJsonObject { put("postId", postId) })
        readCache.details.remove(postId)
        readCache.feeds.replaceAll { _, rows -> rows.filterNot { it.long("id") == postId } }
        readCache.lastFeeds.replaceAll { _, rows -> rows.filterNot { it.long("id") == postId } }
        _posts.value = _posts.value.filterNot { it.long("id") == postId }
        refreshCatalog()
        _notice.value = "Removed from community. Your personal recipe is kept."
        done()
    }

    internal fun submitReview(
        action: ReviewAction,
        postId: Long,
        payload: JsonObject,
        onFailure: (String, FeedbackFailure) -> Unit,
        onSuccess: () -> Unit = {}
    ) {
        if (_busy.value) return
        if (isDeviceOffline(getApplication<Application>())) {
            onFailure("Go online to ${action.instruction}.", FeedbackFailure.OFFLINE)
            return
        }
        val owner = userId
        val validation = when {
            owner.isBlank() -> "Sign in to continue."
            postId <= 0L -> "This community post is no longer available."
            action == ReviewAction.RATE && payload.long("value") !in 1L..5L -> "Select a star rating to submit."
            action in setOf(ReviewAction.POST, ReviewAction.EDIT) && payload.str("text").isBlank() -> "Enter a comment."
            action in setOf(ReviewAction.POST, ReviewAction.EDIT) && payload.str("text").length > 1000 ->
                "Keep your comment within 1,000 characters."
            else -> null
        }
        if (validation != null) {
            onFailure(validation, FeedbackFailure.OTHER)
            return
        }
        _busy.value = true
        viewModelScope.launch {
            try {
                repo.call(action.rpc, JsonObject(payload + ("postId" to JsonPrimitive(postId))))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (owner == userId) {
                    val issue = presentationFailure(error, "Review ${action.name}")
                    val reason = error.message.orEmpty()
                    val message = when {
                        issue == FeedbackFailure.OFFLINE -> "Go online to ${action.instruction}."
                        issue == FeedbackFailure.SIGN_IN -> "Sign in to continue."
                        reason.contains("This community post is no longer available", ignoreCase = true) ->
                            "This community post is no longer available."
                        reason.contains("comment no longer exists", ignoreCase = true) ||
                            reason.contains("Only the comment author", ignoreCase = true) ->
                            "This comment is unavailable or can only be changed by its author."
                        else -> "Couldn’t ${action.instruction}. Try again."
                    }
                    onFailure(message, issue)
                }
                return@launch
            } finally {
                _busy.value = false
            }
            if (owner != userId) return@launch
            onSuccess()
            if (_detail.value?.get("post")?.jsonObject?.long("id") == postId) {
                loadDetail(postId, keepVisible = true)
            }
        }
    }

    fun action(action: String, postId: Long, extra: JsonObject = buildJsonObject {}, done: () -> Unit = {}) = mutate {
        val data = repo.call(action, buildJsonObject {
            put("postId", postId)
            extra.forEach { (key, value) -> put(key, value) }
        })
        if (action == "add_missing") {
            _notice.value = if (data.long("added") == 0L) "Everything needed is already in your pantry or shopping list."
            else "${data.long("added")} missing ingredients added to your shopping list."
        }
        if (action == "favourite") {
            val enabled = extra.flag("enabled")
            fun updateRows(mode: String, rows: List<JsonObject>): List<JsonObject> = rows.mapNotNull { row ->
                when {
                    row.long("id") != postId -> row
                    mode == "saved" && !enabled -> null
                    else -> JsonObject(row + ("favourite" to JsonPrimitive(enabled)))
                }
            }
            val selected = _posts.value.firstOrNull { it.long("id") == postId }
            readCache.feeds.replaceAll { mode, rows -> updateRows(mode, rows) }
            readCache.lastFeeds.replaceAll { mode, rows -> updateRows(mode, rows) }
            if (enabled && selected != null) {
                val updated = JsonObject(selected + ("favourite" to JsonPrimitive(true)))
                readCache.feeds["saved"] = (listOf(updated) + readCache.feeds["saved"].orEmpty()).distinctBy { it.long("id") }
            }
            _posts.value = updateRows(activeMode, _posts.value)
            readCache.details.remove(postId)
        }
        val showingPost = postId > 0 && _detail.value?.get("post")?.jsonObject?.long("id") == postId
        done()
        if (showingPost) loadDetail(postId, keepVisible = true)
        if (action == "add_missing" && postId == 0L) loadPrivateNeeds(extra.long("recipeId"), keepVisible = true)
    }

    private val _preparing = MutableStateFlow(false)
    val preparing = _preparing.asStateFlow()

    private val _preview = MutableStateFlow<RecipeDraft?>(null)
    val preview = _preview.asStateFlow()

    private var prepareJob: Job? = null
    fun cancelPrepare() { prepareJob?.cancel() }
    fun clearRecipePreview() { _preview.value = null }

    fun applyRecipePreview() {
        val generated = _preview.value ?: return
        val original = _draft.value
        editDraft(generated.copy(recipeId = original.recipeId, publish = original.publish, wasPublished = original.wasPublished))
        clearRecipePreview()
    }

    private fun JsonObject.long(key: String): Long = this[key]?.jsonPrimitive?.long ?: 0L
}

private fun isDeviceOnline(context: android.content.Context): Boolean {
    val cm = context.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager ?: return true
    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false
    return caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}