package com.example.smartpantry.Ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.Base64
import androidx.core.net.toUri
import com.example.smartpantry.BuildConfig
import com.example.smartpantry.Screen.CommunityScreen.UnitConversionHelper
import com.example.smartpantry.Screen.CommunityScreen.cleanInput
import com.example.smartpantry.community.DraftIngredient
import com.example.smartpantry.community.RecipeDraft
import com.example.smartpantry.community.UnresolvedIngredient
import com.example.smartpantry.community.recipeUnits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.text.Normalizer

data class CatalogueIngredient(
    val id: Long,
    val name: String,
    val unit: String
)

data class ScannedRecipeResult(
    val draft: RecipeDraft,
    val unresolved: List<UnresolvedIngredient> = emptyList()
)

data class ScannedIngredientResult(
    val name: String,
    val quantity: Double = 100.0,
    val unit: String = "g",
    val category: String = "Other",
    val minExpiredDays: Int? = null,
    val maxExpiredDays: Int? = null,
    val description: String = ""
)

object GeminiScanHelper {

    private const val GROQ_CHAT_COMPLETIONS_URL = "https://api.groq.com/openai/v1/chat/completions"
    private const val GROQ_VISION_MODEL = "qwen/qwen3.8-27b"
    private const val MAX_INGREDIENTS = 50
    private const val MAX_QUANTITY = 1_000_000.0

    private val INGREDIENT_CATEGORIES = listOf(
        "Vegetable", "Fruit", "Meat", "Poultry", "Seafood",
        "Dairy & Eggs", "Grains & Noodles", "Legumes & Nuts",
        "Oils & Fats", "Spices & Herbs", "Condiments & Sauces",
        "Baking & Sweeteners", "Canned & Jarred", "Frozen Foods",
        "Beverages", "Other"
    )

    fun isOnline(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    fun sanitizeAllowedUnit(raw: String?): String {
        val cleaned = raw?.trim().orEmpty()
        val canonical = UnitConversionHelper.canonicalUnitName(cleaned)
        if (canonical in recipeUnits) return canonical

        val mapped = when (cleaned.lowercase()) {
            "ml", "milliliter", "milliliters", "millilitre", "millilitres" -> "mL"
            "l", "liter", "liters", "litre", "litres" -> "L"
            "kg", "kilogram", "kilograms" -> "kg"
            "g", "gram", "grams" -> "g"
            "pc", "pcs", "piece", "pieces" -> "pcs"
            "bag", "bags" -> "bag"
            "carton", "cartons" -> "carton"
            "bunch", "bunches" -> "bunch"
            else -> canonical
        }
        return if (mapped in recipeUnits) mapped else "g"
    }

    private fun sanitizeIngredientCategory(raw: String?): String {
        val cleaned = raw?.trim().orEmpty()
        if (cleaned.isBlank()) return "Other"
        INGREDIENT_CATEGORIES.firstOrNull { it.equals(cleaned, ignoreCase = true) }?.let { return it }
        return when (cleaned.lowercase()) {
            "vegetables", "veggie", "veggies", "produce" -> "Vegetable"
            "fruits" -> "Fruit"
            "beef", "pork", "lamb" -> "Meat"
            "chicken", "duck", "turkey" -> "Poultry"
            "fish", "shrimp", "prawn", "prawns", "crab" -> "Seafood"
            "dairy", "milk", "cheese", "egg", "eggs" -> "Dairy & Eggs"
            "grain", "grains", "rice", "noodle", "noodles", "pasta", "bread" -> "Grains & Noodles"
            "legume", "legumes", "nut", "nuts", "bean", "beans", "tofu" -> "Legumes & Nuts"
            "oil", "oils", "fat", "fats", "butter" -> "Oils & Fats"
            "spice", "spices", "herb", "herbs" -> "Spices & Herbs"
            "condiment", "condiments", "sauce", "sauces" -> "Condiments & Sauces"
            "baking", "sugar", "flour", "sweetener", "sweeteners" -> "Baking & Sweeteners"
            "canned", "jarred", "canned food", "jarred food" -> "Canned & Jarred"
            "frozen", "frozen food" -> "Frozen Foods"
            "beverage", "beverages", "drink", "drinks" -> "Beverages"
            else -> "Other"
        }
    }

    private fun keyName(value: String): String =
        Normalizer.normalize(value, Normalizer.Form.NFKC)
            .trim()
            .lowercase()
            .replace(Regex("\\s+"), " ")

    private fun convertQuantity(quantity: Double, src: String, dst: String): Double? {
        if (src == dst) return quantity
        val converted = UnitConversionHelper.convert(quantity, src, dst)
        if (converted != null && converted.isFinite()) return converted
        return when {
            (src == "kg" && dst == "g") || (src == "L" && dst == "mL") -> quantity * 1000.0
            (src == "g" && dst == "kg") || (src == "mL" && dst == "L") -> quantity / 1000.0
            else -> null
        }
    }

    private fun parseImageSource(imagePathOrUri: String): Uri? {
        val trimmed = imagePathOrUri.trim()
        if (trimmed.isBlank()) return null
        return if (trimmed.startsWith("/")) Uri.fromFile(File(trimmed)) else trimmed.toUri()
    }

    suspend fun loadFullBitmap(context: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val rawBitmap = context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input)
            } ?: return@withContext null

            val orientation = context.contentResolver.openInputStream(uri)?.use { exifInput ->
                ExifInterface(exifInput).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL

            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            }

            val rotated = if (!matrix.isIdentity) {
                Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true)
            } else {
                rawBitmap
            }

            val maxSide = maxOf(rotated.width, rotated.height)
            if (maxSide > 1600) {
                val scale = 1600f / maxSide.toFloat()
                Bitmap.createScaledBitmap(
                    rotated,
                    (rotated.width * scale).toInt().coerceAtLeast(1),
                    (rotated.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                rotated
            }
        }.getOrNull()
    }

    private fun bitmapToDataUrl(bitmap: Bitmap, quality: Int = 85): String {
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, stream)
        val base64 = Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
        return "data:image/jpeg;base64,$base64"
    }

    private fun callGroqVisionJson(bitmap: Bitmap, prompt: String): String {
        val apiKey = BuildConfig.GEMINI_API_KEY.trim()
        require(apiKey.isNotEmpty()) { "GEMINI_API_KEY (Groq key) is not configured." }

        val dataUrl = bitmapToDataUrl(bitmap)
        val contentArray = JSONArray().apply {
            put(
                JSONObject().apply {
                    put("type", "text")
                    put("text", prompt)
                }
            )
            put(
                JSONObject().apply {
                    put("type", "image_url")
                    put(
                        "image_url",
                        JSONObject().apply {
                            put("url", dataUrl)
                        }
                    )
                }
            )
        }

        val payload = JSONObject().apply {
            put("model", GROQ_VISION_MODEL)
            put(
                "messages",
                JSONArray().apply {
                    put(
                        JSONObject().apply {
                            put("role", "user")
                            put("content", contentArray)
                        }
                    )
                }
            )
            put("max_completion_tokens", 2048)
            put("response_format", JSONObject().apply { put("type", "json_object") })
        }

        val url = URL(GROQ_CHAT_COMPLETIONS_URL)
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 45_000
            doOutput = true
            setRequestProperty("Authorization", "Bearer $apiKey")
            setRequestProperty("Content-Type", "application/json")
        }

        return try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload.toString())
                writer.flush()
            }

            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }
                .orEmpty()

            if (code !in 200..299) {
                throw IllegalStateException("Groq API request failed ($code):$body")
            }

            val root = JSONObject(body)
            val choices = root.optJSONArray("choices") ?: JSONArray()
            val messageObj = choices.optJSONObject(0)?.optJSONObject("message")
            val text = messageObj?.optString("content").orEmpty().cleanJsonFence()
            if (text.isBlank()) {
                throw IllegalStateException("Groq returned an empty response.")
            }
            text
        } finally {
            conn.disconnect()
        }
    }

    suspend fun scanIngredientFromPath(
        context: Context,
        imagePathOrUri: String,
        fallbackName: String = "",
        fallbackUnit: String = "g"
    ): Result<ScannedIngredientResult> {
        val uri = parseImageSource(imagePathOrUri)
            ?: return Result.failure(IllegalArgumentException("Please choose or capture an ingredient image first."))
        return scanIngredientFromUri(context, uri, fallbackName, fallbackUnit)
    }

    suspend fun scanIngredientFromUri(
        context: Context,
        uri: Uri,
        fallbackName: String = "",
        fallbackUnit: String = "g"
    ): Result<ScannedIngredientResult> = withContext(Dispatchers.IO) {
        if (!isOnline(context)) {
            return@withContext Result.failure(
                IllegalStateException("No internet connection. Connect to Wi-Fi or mobile data to scan an ingredient with Groq AI.")
            )
        }
        val bitmap = loadFullBitmap(context, uri)
            ?: return@withContext Result.failure(IllegalStateException("Could not read the uploaded image."))

        runCatching {
            val allowedUnitsText = recipeUnits.joinToString(", ") { "\"$it\"" }
            val categoriesText = INGREDIENT_CATEGORIES.joinToString(", ") { "\"$it\"" }
            val prompt = """
                Identify the main food ingredient from this image following strict auto-fill rules.
                Rules:
                1. "name" is REQUIRED: short, clean ingredient name (1-50 characters, no control characters).
                2. "quantity" must be a positive number (> 0 and <= 1000000).
                3. "unit" must be one of: $allowedUnitsText.
                4. "category" must be one of: $categoriesText.
                5. "minExpiredDays" and "maxExpiredDays" (if estimated) must be non-negative integers with maxExpiredDays >= minExpiredDays, or null.
                Return ONLY a valid JSON object with these exact keys:
                {
                  "name": "Ingredient name",
                  "quantity": 100,
                  "unit": "g",
                  "category": "Other",
                  "minExpiredDays": null,
                  "maxExpiredDays": null,
                  "description": ""
                }
            """.trimIndent()

            val rawText = callGroqVisionJson(bitmap, prompt)
            val json = JSONObject(rawText)

            val rawName = cleanInput(json.optString("name"), 50, 0).trim()
            val cleanFallback = cleanInput(fallbackName, 50, 0).trim()
            val finalName = rawName.ifBlank { cleanFallback }
            require(finalName.isNotEmpty() && finalName.none { it.isISOControl() }) {
                "Could not identify a valid ingredient name from the image."
            }

            val parsedQty = json.optDouble("quantity", -1.0)
            val finalQty = if (parsedQty.isFinite() && parsedQty > 0.0 && parsedQty <= MAX_QUANTITY) {
                parsedQty
            } else {
                100.0
            }

            val rawUnit = json.optString("unit").trim().ifBlank { fallbackUnit }
            val finalUnit = sanitizeAllowedUnit(rawUnit)
            val finalCategory = sanitizeIngredientCategory(json.optString("category"))
            val finalDescription = cleanInput(json.optString("description"), 500, 2).trim()

            val rawMinDays = if (!json.isNull("minExpiredDays")) {
                json.optInt("minExpiredDays", -1).takeIf { it >= 0 }
            } else {
                null
            }
            val rawMaxDays = if (!json.isNull("maxExpiredDays")) {
                json.optInt("maxExpiredDays", -1).takeIf { it >= 0 }
            } else {
                null
            }
            val (minDays, maxDays) = when {
                rawMinDays != null && rawMaxDays != null && rawMaxDays < rawMinDays -> rawMaxDays to rawMinDays
                else -> rawMinDays to rawMaxDays
            }

            ScannedIngredientResult(
                name = finalName,
                quantity = finalQty,
                unit = finalUnit,
                category = finalCategory,
                minExpiredDays = minDays,
                maxExpiredDays = maxDays,
                description = finalDescription
            )
        }.recoverCatching { err ->
            throw IllegalStateException(friendlyScanError(err))
        }
    }

    suspend fun scanRecipeFromPath(
        context: Context,
        imagePathOrUri: String,
        baseDraft: RecipeDraft = RecipeDraft(),
        catalogue: List<CatalogueIngredient> = emptyList()
    ): Result<ScannedRecipeResult> {
        val uri = parseImageSource(imagePathOrUri)
            ?: return Result.failure(IllegalArgumentException("Please choose or capture a recipe image first."))
        return scanRecipeFromUri(context, uri, baseDraft, catalogue)
    }

    suspend fun scanRecipeFromUri(
        context: Context,
        uri: Uri,
        baseDraft: RecipeDraft = RecipeDraft(),
        catalogue: List<CatalogueIngredient> = emptyList()
    ): Result<ScannedRecipeResult> = withContext(Dispatchers.IO) {
        if (!isOnline(context)) {
            return@withContext Result.failure(
                IllegalStateException("No internet connection. Connect to Wi-Fi or mobile data to scan a recipe with Groq AI.")
            )
        }
        val bitmap = loadFullBitmap(context, uri)
            ?: return@withContext Result.failure(IllegalStateException("Could not read the uploaded image."))

        runCatching {
            val catalogueCompact = JSONArray().apply {
                catalogue.take(500).forEach { item ->
                    put(
                        JSONArray().apply {
                            put(item.id)
                            put(item.name)
                            put(item.unit)
                        }
                    )
                }
            }

            val allowedUnitsText = recipeUnits.joinToString(", ") { "\"$it\"" }
            val prompt = """
                Extract a structured recipe from this image following the same rules as auto-generated recipes.
                Rules:
                1. Never fabricate ingredient IDs. If an ingredient matches the catalogue [id, exact name, usual unit], include its id and exact name; if not in the catalogue, set id to 0 and keep its real name.
                2. Cooking steps are REQUIRED: always provide at least 1 clear, non-empty cooking step in order in "steps". Never return an empty "steps" list.
                3. Each ingredient must have a positive quantity (> 0 and <= 1000000) and a unit from: $allowedUnitsText.
                4. "stepTimers" must have the exact same length as "steps" (positive integer seconds or null).
                Return ONLY a valid JSON object with these exact keys:
                {
                  "title": "Recipe title",
                  "description": "Short description",
                  "category": "Unspecified",
                  "cuisine": "",
                  "dietary": "Unspecified",
                  "dishType": "",
                  "mealTypes": [],
                  "ingredients": [
                    { "id": 0, "name": "Ingredient name", "quantity": 100, "unit": "g" }
                  ],
                  "steps": [
                    "Step 1 instruction"
                  ],
                  "stepTimers": [null]
                }
                Catalogue [id, exact name, usual unit]: $catalogueCompact
            """.trimIndent()

            val rawText = callGroqVisionJson(bitmap, prompt)
            val json = JSONObject(rawText)

            val matchedById = mutableMapOf<Long, DraftIngredient>()
            val unresolvedDrafts = mutableListOf<DraftIngredient>()
            val ingArray = json.optJSONArray("ingredients") ?: JSONArray()

            for (i in 0 until ingArray.length()) {
                if (matchedById.size + unresolvedDrafts.size >= MAX_INGREDIENTS) break
                val item = ingArray.optJSONObject(i) ?: continue
                val rawName = cleanInput(item.optString("name"), 50, 0).trim()
                if (rawName.isBlank()) continue
                val qty = item.optDouble("quantity", -1.0)
                if (!qty.isFinite() || qty <= 0.0 || qty > MAX_QUANTITY) continue
                val unit = sanitizeAllowedUnit(item.optString("unit", "g"))
                val candidateId = item.optLong("id", 0L)

                val idMatch = if (candidateId > 0L) {
                    catalogue.firstOrNull { it.id == candidateId && keyName(it.name) == keyName(rawName) }
                } else {
                    null
                }
                val nameMatches = catalogue.filter { keyName(it.name) == keyName(rawName) }
                val known = idMatch ?: nameMatches.singleOrNull()

                if (known == null) {
                    unresolvedDrafts.add(
                        DraftIngredient(
                            id = 0L,
                            name = rawName,
                            quantity = qty.toString(),
                            unit = unit,
                            image = ""
                        )
                    )
                } else {
                    val existing = matchedById[known.id]
                    if (existing != null) {
                        val existingQty = existing.quantity.toDoubleOrNull()
                        val converted = convertQuantity(qty, unit, existing.unit)
                        if (existingQty != null && converted != null && existingQty + converted <= MAX_QUANTITY) {
                            matchedById[known.id] = existing.copy(
                                quantity = (existingQty + converted).toString()
                            )
                        } else if (matchedById.size + unresolvedDrafts.size < MAX_INGREDIENTS) {
                            unresolvedDrafts.add(
                                DraftIngredient(
                                    id = 0L,
                                    name = known.name,
                                    quantity = qty.toString(),
                                    unit = unit,
                                    image = ""
                                )
                            )
                        }
                    } else {
                        matchedById[known.id] = DraftIngredient(
                            id = known.id,
                            name = known.name,
                            quantity = qty.toString(),
                            unit = unit,
                            image = ""
                        )
                    }
                }
            }

            val unresolvedForDraft = unresolvedDrafts.map { item ->
                UnresolvedIngredient(
                    name = item.name,
                    quantity = item.quantity,
                    unit = item.unit
                )
            }

            val resolvedIngredients = matchedById.values.toList()
            val combinedIngredients = if (resolvedIngredients.isNotEmpty() || unresolvedDrafts.isNotEmpty()) {
                (resolvedIngredients + unresolvedDrafts).take(MAX_INGREDIENTS)
            } else {
                baseDraft.ingredients.filter { it.name.isNotBlank() }.take(MAX_INGREDIENTS)
            }
            require(combinedIngredients.isNotEmpty()) {
                "No valid ingredients could be detected from the scanned image."
            }

            val title = cleanInput(json.optString("title"), 150, 0).trim()
                .ifBlank { cleanInput(baseDraft.title, 150, 0).trim().ifBlank { "Scanned Recipe" } }
            val description = cleanInput(json.optString("description"), 5000, 8).trim()
                .ifBlank { cleanInput(baseDraft.description, 5000, 8) }
            val category = json.optString("category").trim().ifBlank { baseDraft.category.ifBlank { "Unspecified" } }
            val cuisine = json.optString("cuisine").trim().ifBlank { baseDraft.cuisine }
            val dietary = json.optString("dietary").trim().ifBlank { baseDraft.dietary.ifBlank { "Unspecified" } }
            val dishType = json.optString("dishType").trim().ifBlank { baseDraft.dishType }
            val mealTypes = json.optJSONArray("mealTypes")?.toStringList().orEmpty().ifEmpty { baseDraft.mealTypes }

            val scannedSteps = json.optJSONArray("steps")?.toStringList()
                .orEmpty()
                .map { cleanInput(it, 500, 2).trim() }
                .filter { it.isNotEmpty() }
            val fallbackSteps = baseDraft.steps
                .map { cleanInput(it, 500, 2).trim() }
                .filter { it.isNotEmpty() }
            val steps = scannedSteps.ifEmpty { fallbackSteps }
            require(steps.isNotEmpty()) {
                "Cooking steps must be provided. Please scan a clearer recipe with steps or enter cooking steps."
            }

            val timersArray = json.optJSONArray("stepTimers")
            val stepTimers = steps.indices.map { idx ->
                val fromScan = if (timersArray != null && idx < timersArray.length() && !timersArray.isNull(idx)) {
                    timersArray.optInt(idx, -1).takeIf { it > 0 }
                } else {
                    null
                }
                fromScan ?: baseDraft.stepTimers.getOrNull(idx)?.takeIf { it > 0 }
            }

            val draft = baseDraft.copy(
                title = title,
                description = description,
                category = category,
                cuisine = cuisine,
                dietary = dietary,
                vegan = baseDraft.vegan || dietary.equals("Vegan", ignoreCase = true),
                dishType = dishType,
                mealTypes = mealTypes,
                ingredients = combinedIngredients,
                unresolved = unresolvedForDraft,
                steps = steps,
                stepTimers = stepTimers,
                source = "Scanned with Groq AI"
            )

            ScannedRecipeResult(draft = draft, unresolved = unresolvedForDraft)
        }.recoverCatching { err ->
            throw IllegalStateException(friendlyScanError(err))
        }
    }

    private fun String.cleanJsonFence(): String {
        return this.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
    }

    private fun JSONArray.toStringList(): List<String> {
        val out = mutableListOf<String>()
        for (i in 0 until length()) {
            val s = optString(i).trim()
            if (s.isNotEmpty()) out.add(s)
        }
        return out
    }

    private fun friendlyScanError(err: Throwable): String {
        val msg = err.message.orEmpty()
        return if (
            msg.contains("unable to resolve host", ignoreCase = true) ||
            msg.contains("network", ignoreCase = true) ||
            msg.contains("offline", ignoreCase = true) ||
            msg.contains("timeout", ignoreCase = true) ||
            msg.contains("failed to connect", ignoreCase = true)
        ) {
            "No internet connection. Connect to Wi-Fi or mobile data and try scanning again."
        } else {
            msg.ifBlank { "Unable to scan image with Groq AI." }
        }
    }
}

