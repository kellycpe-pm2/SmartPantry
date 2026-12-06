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
import com.example.smartpantry.model.DraftIngredient
import com.example.smartpantry.model.RecipeDraft
import com.example.smartpantry.model.UnresolvedIngredient
import com.example.smartpantry.model.recipeUnits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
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

private class ScanLimitReachedException(message: String) : IllegalStateException(message)
private class ScanRequestFailedException(message: String) : IllegalStateException(message)
private class NotTargetImageException(message: String) : IllegalStateException(message)
private class ImageTooLargeException(message: String) : IllegalArgumentException(message)

object GeminiScanHelper {

    private const val GROQ_CHAT_COMPLETIONS_URL = "https://api.groq.com/openai/v1/chat/completions"
    private const val GROQ_VISION_MODEL = "qwen/qwen3.8-27b"
    private const val MAX_INGREDIENTS = 50
    private const val MAX_QUANTITY = 1_000_000.0
    const val MAX_IMAGE_BYTES: Long = 5L * 1024L * 1024L // 5 MB

    private val INGREDIENT_CATEGORIES = listOf(
        "Vegetable", "Fruit", "Meat", "Poultry", "Seafood",
        "Dairy & Eggs", "Grains & Noodles", "Legumes & Nuts",
        "Oils & Fats", "Spices & Herbs", "Condiments & Sauces",
        "Baking & Sweeteners", "Canned & Jarred", "Frozen Foods",
        "Beverages", "Other"
    )

    private val PIECE_UNIT_TOKENS = setOf(
        "pc", "pcs", "piece", "pieces", "count", "unit", "units", "item", "items"
    )

    fun isOnline(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    fun validateImageSize(context: Context, uri: Uri, maxBytes: Long = MAX_IMAGE_BYTES): Result<Unit> {
        return runCatching {
            val sizeBytes: Long? = when (uri.scheme?.lowercase()) {
                "file" -> uri.path?.let { File(it) }?.takeIf { it.exists() }?.length()
                "content" -> context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                    afd.length.takeIf { it > 0L }
                } ?: context.contentResolver.openInputStream(uri)?.use { input ->
                    var count = 0L
                    val buf = ByteArray(8192)
                    while (true) {
                        val read = input.read(buf)
                        if (read < 0) break
                        count += read
                        if (count > maxBytes) break
                    }
                    count
                }
                else -> uri.path?.let { File(it) }?.takeIf { it.exists() }?.length()
            }
            if (sizeBytes != null && sizeBytes > maxBytes) {
                val maxMb = maxBytes / (1024L * 1024L)
                throw ImageTooLargeException("Image is too large (max ${maxMb} MB). Choose a smaller photo and try again.")
            }
        }
    }

    private fun sanitizeIngredientScanUnit(raw: String?): String {
        val cleaned = raw?.trim()?.lowercase().orEmpty()
        if (cleaned in PIECE_UNIT_TOKENS) return "g"
        return when (cleaned) {
            "kg", "kilogram", "kilograms" -> "kg"
            "ml", "milliliter", "milliliters", "millilitre", "millilitres" -> "mL"
            "l", "liter", "liters", "litre", "litres" -> "L"
            "g", "gram", "grams" -> "g"
            else -> "g"
        }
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

    private fun extractApiErrorDetail(body: String): String {
        if (body.isBlank()) return ""
        return try {
            val root = JSONObject(body)
            val errObj = root.optJSONObject("error")
            errObj?.optString("message").orEmpty().ifBlank {
                root.optString("message").orEmpty().ifBlank {
                    root.optString("error").orEmpty()
                }
            }
        } catch (_: Exception) {
            body.take(240)
        }
    }

    private fun callGroqVisionJson(bitmap: Bitmap, prompt: String): String {
        val apiKey = BuildConfig.GEMINI_API_KEY.trim()
        require(apiKey.isNotEmpty()) { "AI scan service is not configured." }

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
                val detail = extractApiErrorDetail(body)
                val lower = "$code$detail".lowercase()
                if (
                    code == 429 ||
                    "rate limit" in lower ||
                    "quota" in lower ||
                    "limit reached" in lower ||
                    "too many requests" in lower
                ) {
                    throw ScanLimitReachedException("AI scan limit reached. Please wait a moment and try again.")
                }
                throw ScanRequestFailedException(
                    if (detail.isNotBlank()) "Scan request failed ($code):$detail"
                    else "Scan request failed ($code). Please try again."
                )
            }

            val root = JSONObject(body)
            val choices = root.optJSONArray("choices") ?: JSONArray()
            val messageObj = choices.optJSONObject(0)?.optJSONObject("message")
            val text = messageObj?.optString("content").orEmpty().cleanJsonFence()
            if (text.isBlank()) {
                throw ScanRequestFailedException("Scan request failed: empty response from AI service.")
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
        validateImageSize(context, uri).getOrElse { return@withContext Result.failure(it) }

        if (!isOnline(context)) {
            return@withContext Result.failure(
                IllegalStateException("No internet connection. Connect to Wi-Fi or mobile data to scan an ingredient with AI.")
            )
        }
        val bitmap = loadFullBitmap(context, uri)
            ?: return@withContext Result.failure(IllegalStateException("Could not read the uploaded image."))

        runCatching {
            val allowedUnitsText = "\"g\", \"kg\", \"mL\", \"L\""
            val categoriesText = INGREDIENT_CATEGORIES.joinToString(", ") { "\"$it\"" }
            val prompt = """
                Check whether this image shows a food ingredient (raw or packaged food ingredient, not random non-food objects, selfies, landscapes, or full multi-step recipes).
                If the image is NOT a food ingredient, set "isIngredient" to false and explain briefly in "reason".
                If it IS a food ingredient, set "isIngredient" to true and follow these rules:
                1. "name" is REQUIRED: short, clean ingredient name (1-50 characters, no control characters).
                2. "unit" MUST be one of: $allowedUnitsText. Never use "pcs", "piece", "count", "bag", "carton", or "bunch". If the ingredient is shown or given by piece or count, set "unit" to "g" and estimate its realistic weight in grams in "quantity".
                3. "quantity" must be a positive number (> 0 and <= 1000000).
                4. "category" must be one of: $categoriesText.
                5. "minExpiredDays" and "maxExpiredDays" (if estimated) must be non-negative integers with maxExpiredDays >= minExpiredDays, or null.
                6. "description" is REQUIRED and MUST contain BOTH: (a) a brief description of what the ingredient is, AND (b) practical storage advice (where to store such as pantry, fridge, or freezer, how to keep it sealed/fresh, and what to avoid) in 1–2 concise sentences.
                Return ONLY a valid JSON object with these exact keys:
                {
                  "isIngredient": true,
                  "reason": "",
                  "name": "Ingredient name",
                  "quantity": 100,
                  "unit": "g",
                  "category": "Other",
                  "minExpiredDays": null,
                  "maxExpiredDays": null,
                  "description": "Fresh ingredient description. Store in an airtight container in a cool, dry pantry or fridge as appropriate and keep away from moisture."
                }
            """.trimIndent()

            val rawText = callGroqVisionJson(bitmap, prompt)
            val json = JSONObject(rawText)

            val isIngredient = if (json.has("isIngredient")) json.optBoolean("isIngredient", true) else true
            if (!isIngredient) {
                val reason = cleanInput(json.optString("reason"), 160, 0).trim()
                throw NotTargetImageException(
                    if (reason.isNotBlank()) "This image is not a food ingredient ($reason). Choose an ingredient photo and try again."
                    else "This image is not a food ingredient. Choose an ingredient photo and try again."
                )
            }

            val rawName = cleanInput(json.optString("name"), 50, 0).trim()
            val cleanFallback = cleanInput(fallbackName, 50, 0).trim()
            val finalName = rawName.ifBlank { cleanFallback }
            if (finalName.isEmpty() || finalName.any { it.isISOControl() }) {
                throw NotTargetImageException("This image is not a food ingredient or no ingredient could be recognized.")
            }

            val parsedQty = json.optDouble("quantity", -1.0)
            val finalQty = if (parsedQty.isFinite() && parsedQty > 0.0 && parsedQty <= MAX_QUANTITY) {
                parsedQty
            } else {
                100.0
            }

            val rawUnit = json.optString("unit").trim().ifBlank { fallbackUnit }
            val finalUnit = sanitizeIngredientScanUnit(rawUnit)
            val finalCategory = sanitizeIngredientCategory(json.optString("category"))
            val rawDescription = if (json.isNull("description")) "" else json.optString("description")
            val cleanedDescription = cleanInput(rawDescription, 500, 0).trim()
            val finalDescription = cleanedDescription.ifBlank {
                "$finalName is a food ingredient. Keep it sealed in a cool, dry pantry or in the fridge/freezer as appropriate and avoid excess moisture or heat."
            }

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
        validateImageSize(context, uri).getOrElse { return@withContext Result.failure(it) }

        if (!isOnline(context)) {
            return@withContext Result.failure(
                IllegalStateException("No internet connection. Connect to Wi-Fi or mobile data to scan a recipe with AI.")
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
                Check whether this image shows a recipe (a recipe card/page, cooking instructions/steps with ingredients, or a dish from which a recipe can be extracted; NOT random non-food photos like screenshots/selfies/unrelated objects).
                If the image is NOT a recipe, set "isRecipe" to false and explain briefly in "reason".
                If it IS a recipe, set "isRecipe" to true and follow these rules:
                1. Never fabricate ingredient IDs. If an ingredient matches the catalogue [id, exact name, usual unit], include its id and exact name; if not in the catalogue, set id to 0 and keep its real name.
                2. Cooking steps are REQUIRED: always provide at least 1 clear, non-empty cooking step in order in "steps". Never return an empty "steps" list.
                3. Each ingredient must have a positive quantity (> 0 and <= 1000000) and a unit from: $allowedUnitsText.
                4. "stepTimers" must have the exact same length as "steps" (positive integer seconds or null).
                Return ONLY a valid JSON object with these exact keys:
                {
                  "isRecipe": true,
                  "reason": "",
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

            val isRecipe = if (json.has("isRecipe")) json.optBoolean("isRecipe", true) else true
            if (!isRecipe) {
                val reason = cleanInput(json.optString("reason"), 160, 0).trim()
                throw NotTargetImageException(
                    if (reason.isNotBlank()) "This image is not a recipe ($reason). Choose a recipe photo and try again."
                    else "This image is not a recipe. Choose a recipe photo and try again."
                )
            }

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

            val scannedSteps = json.optJSONArray("steps")?.toStringList()
                .orEmpty()
                .map { cleanInput(it, 500, 2).trim() }
                .filter { it.isNotEmpty() }
            val fallbackSteps = baseDraft.steps
                .map { cleanInput(it, 500, 2).trim() }
                .filter { it.isNotEmpty() }
            val steps = scannedSteps.ifEmpty { fallbackSteps }

            if (combinedIngredients.isEmpty() && steps.isEmpty()) {
                throw NotTargetImageException("This image does not appear to contain a valid recipe. Choose a recipe photo and try again.")
            }
            if (combinedIngredients.isEmpty()) {
                throw NotTargetImageException("No valid recipe ingredients could be detected from this image.")
            }
            if (steps.isEmpty()) {
                throw NotTargetImageException("No cooking steps could be detected from this image.")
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
        val chain = generateSequence(err) { it.cause }.take(8).toList()
        if (chain.any { it is ImageTooLargeException }) {
            return chain.first { it is ImageTooLargeException }.message.orEmpty()
        }
        if (chain.any { it is ScanLimitReachedException }) {
            return chain.first { it is ScanLimitReachedException }.message.orEmpty()
        }
        if (chain.any { it is NotTargetImageException }) {
            return chain.first { it is NotTargetImageException }.message.orEmpty()
        }
        if (chain.any { it is UnknownHostException || it is SocketTimeoutException }) {
            return "No internet connection or request timed out. Check your connection and try again."
        }
        val msg = chain.mapNotNull { it.message }.joinToString(" ")
        val lower = msg.lowercase()
        return when {
            "unable to resolve host" in lower ||
                    "network" in lower ||
                    "offline" in lower ||
                    "timeout" in lower ||
                    "timed out" in lower ||
                    "failed to connect" in lower ->
                "No internet connection or request timed out. Check your connection and try again."

            "429" in lower ||
                    "rate limit" in lower ||
                    "quota" in lower ||
                    "limit reached" in lower ||
                    "too many requests" in lower ->
                "AI scan limit reached. Please wait a moment and try again."

            "not a food ingredient" in lower ||
                    "not a recipe" in lower ||
                    "no valid recipe ingredients" in lower ||
                    "no cooking steps" in lower ->
                err.message.orEmpty()

            else ->
                msg.ifBlank { "Unable to scan image. Please try again." }
        }
    }
}