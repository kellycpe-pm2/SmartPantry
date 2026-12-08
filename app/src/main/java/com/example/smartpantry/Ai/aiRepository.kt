package com.example.smartpantry.Ai

import com.example.smartpantry.storage.remote.SUPABASE_PUBLISHABLE_KEY
import com.example.smartpantry.storage.remote.SUPABASE_URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

data class IngredientAiSuggestion(
    val normalizedName: String,
    val category: String,
    val unit: String,
    val unitQuantity: Double,
    val minExpiryDays: Int,
    val maxExpiryDays: Int,
    val description: String,
    val estimatedPurchaseCost: Double? = null
)
data class IngredientAiChatMessage(
    val role: String,
    val text: String
)

object IngredientAiRepository {

    private const val FUNCTION_NAME = "ingredient-assistant"
    private const val MAX_INGREDIENT_NAME_CHARS = 50
    private const val MAX_CHAT_MESSAGE_CHARS = 1000
    private const val MAX_HISTORY_ITEMS = 20
    private const val MAX_REQUEST_BYTES = 64 * 1024

    suspend fun suggest(
        accessToken: String,
        ingredientName: String
    ): IngredientAiSuggestion = withContext(Dispatchers.IO) {
        require(accessToken.isNotBlank()) {
            "Your session has expired. Please sign in again."
        }
        val cleanName = ingredientName.trim()
        require(cleanName.isNotEmpty()) {
            "Please enter an ingredient name first."
        }
        require(cleanName.length <= MAX_INGREDIENT_NAME_CHARS) {
            "Ingredient name must be $MAX_INGREDIENT_NAME_CHARS characters or fewer."
        }

        val request = JSONObject().apply {
            put("action", "suggest")
            put("ingredientName", cleanName)
        }

        val response = post(accessToken, request)
        val suggestion = response.optJSONObject("suggestion")
            ?: throw IllegalStateException("AI suggestion response is incomplete. Please try again.")
        val parsedUnitQty = suggestion.optDouble("unitQuantity", 1.0)
            .takeIf { it.isFinite() && it > 0.0 } ?: 1.0
        val parsedPurchaseCost =
            suggestion.optDouble("estimatedPurchaseCost")
                .takeIf { it.isFinite() && it > 0.0 }

        val descriptionText = suggestion.optString("description")
            .ifBlank { suggestion.optString("storageAdvice") }

        IngredientAiSuggestion(
            normalizedName = suggestion.optString("normalizedName"),
            category = suggestion.optString("category"),
            unit = suggestion.optString("unit"),
            unitQuantity = parsedUnitQty,
            minExpiryDays = suggestion.optInt("minExpiryDays"),
            maxExpiryDays = suggestion.optInt("maxExpiryDays"),
            description = descriptionText,
            estimatedPurchaseCost = parsedPurchaseCost
        )
    }


    suspend fun estimateWasteCost(
        accessToken: String,
        foodName: String,
        quantity: Double,
        unit: String
    ): Double? = withContext(Dispatchers.IO) {

        require(accessToken.isNotBlank()) {
            "Your session has expired. Please sign in again."
        }

        val cleanName = foodName.trim()

        require(cleanName.isNotEmpty()) {
            "Please enter a food name first."
        }

        require(cleanName.length <= MAX_INGREDIENT_NAME_CHARS) {
            "Food name must be $MAX_INGREDIENT_NAME_CHARS characters or fewer."
        }

        require(quantity.isFinite() && quantity > 0.0) {
            "Please enter a valid positive quantity."
        }

        val allowedWasteUnits = listOf(
            "g", "kg", "mL", "L",
            "pcs", "bag", "carton", "bunch"
        )

        require(unit in allowedWasteUnits) {
            "Please select a valid quantity unit."
        }

        val request = JSONObject().apply {
            put("action", "estimate_waste_cost")
            put("ingredientName", cleanName)
            put("quantity", quantity)
            put("unit", unit)
        }

        val response = post(accessToken, request)

        response.optDouble("estimatedWastedCost")
            .takeIf { it.isFinite() && it > 0.0 }
    }

    suspend fun chat(
        accessToken: String,
        ingredientName: String,
        message: String,
        history: List<IngredientAiChatMessage>
    ): String = withContext(Dispatchers.IO) {
        require(accessToken.isNotBlank()) {
            "Your session has expired. Please sign in again."
        }
        val cleanName = ingredientName.trim()
        require(cleanName.isNotEmpty()) {
            "Please enter an ingredient name first."
        }
        require(cleanName.length <= MAX_INGREDIENT_NAME_CHARS) {
            "Ingredient name must be $MAX_INGREDIENT_NAME_CHARS characters or fewer."
        }
        val cleanMessage = message.trim()
        require(cleanMessage.isNotEmpty()) {
            "Please enter a question before sending."
        }
        require(cleanMessage.length <= MAX_CHAT_MESSAGE_CHARS) {
            "Message must be $MAX_CHAT_MESSAGE_CHARS characters or fewer."
        }

        val historyArray = JSONArray()
        history.takeLast(MAX_HISTORY_ITEMS).forEach { item ->
            val role = item.role.trim().ifBlank { "user" }
            val text = item.text.trim().take(MAX_CHAT_MESSAGE_CHARS)
            if (text.isNotEmpty()) {
                historyArray.put(
                    JSONObject().apply {
                        put("role", role)
                        put("text", text)
                    }
                )
            }
        }

        val request = JSONObject().apply {
            put("action", "chat")
            put("ingredientName", cleanName)
            put("message", cleanMessage)
            put("history", historyArray)
        }

        val response = post(accessToken, request)
        response.optString("reply").ifBlank {
            throw IllegalStateException("AI returned an empty reply. Please try again.")
        }
    }

    private fun post(
        accessToken: String,
        body: JSONObject
    ): JSONObject {
        require(accessToken.isNotBlank()) {
            "Your session has expired. Please sign in again."
        }
        require(SUPABASE_URL.isNotBlank()) {
            "App configuration is incomplete. Please try again later."
        }
        require(SUPABASE_PUBLISHABLE_KEY.isNotBlank()) {
            "App configuration is incomplete. Please try again later."
        }

        val payloadBytes = body.toString().toByteArray(Charsets.UTF_8)
        require(payloadBytes.size <= MAX_REQUEST_BYTES) {
            "Request is too large. Shorten your message or start a new chat and try again."
        }

        val endpoint = "${SUPABASE_URL.trimEnd('/')}/functions/v1/$FUNCTION_NAME"
        val connection = URL(endpoint).openConnection() as HttpURLConnection

        try {
            connection.apply {
                requestMethod = "POST"
                connectTimeout = 30000
                readTimeout = 60000
                doOutput = true
                instanceFollowRedirects = false
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("apikey", SUPABASE_PUBLISHABLE_KEY)
                setRequestProperty("Authorization", "Bearer $accessToken")
                setRequestProperty("Accept", "application/json")
            }

            try {
                connection.outputStream.use { output ->
                    output.write(payloadBytes)
                    output.flush()
                }
            } catch (e: UnknownHostException) {
                throw IllegalStateException("No internet connection. Check your connection and try again.", e)
            } catch (e: SocketTimeoutException) {
                throw IllegalStateException("Request timed out. Please try again in a moment.", e)
            } catch (e: Exception) {
                throw IllegalStateException("Request failed due to a connection error. Please try again.", e)
            }

            val statusCode = try {
                connection.responseCode
            } catch (e: SocketTimeoutException) {
                throw IllegalStateException("Request timed out while waiting for AI response.", e)
            } catch (e: Exception) {
                throw IllegalStateException("Request failed while connecting to the server.", e)
            }

            if (statusCode in 300..399) {
                throw IllegalStateException("Request failed unexpectedly ($statusCode). Please try again.")
            }

            val responseStream = if (statusCode in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val responseText = responseStream?.use { stream ->
                BufferedReader(InputStreamReader(stream)).readText()
            }.orEmpty()

            if (statusCode !in 200..299) {
                val rawErr = try {
                    val errorJson = JSONObject(responseText)
                    errorJson.optString(
                        "message",
                        errorJson.optString(
                            "error",
                            errorJson.optString("msg", "")
                        )
                    )
                } catch (_: Exception) {
                    responseText
                }
                val combinedLower = "$statusCode $rawErr".lowercase()

                when {
                    statusCode == 429 ||
                            "rate limit" in combinedLower ||
                            "quota" in combinedLower ||
                            "limit reached" in combinedLower ||
                            "too many requests" in combinedLower ->
                        throw IllegalStateException("AI request limit reached. Please wait a moment and try again.")

                    statusCode == 401 || "jwt" in combinedLower || "unauthorized" in combinedLower ->
                        throw IllegalStateException("Your session has expired. Please sign in again.")

                    statusCode == 403 || "permission denied" in combinedLower || "forbidden" in combinedLower ->
                        throw IllegalStateException("You do not have permission to use AI assistant on this account.")

                    statusCode >= 500 ->
                        throw IllegalStateException("AI service is temporarily unavailable ($statusCode). Please try again.")

                    else ->
                        throw IllegalStateException(
                            if (rawErr.isNotBlank()) "Request failed ($statusCode): ${rawErr.take(180)}"
                            else "Request failed ($statusCode). Please try again."
                        )
                }
            }

            return try {
                JSONObject(responseText)
            } catch (e: Exception) {
                throw IllegalStateException("Request failed: invalid response from AI service.", e)
            }
        } finally {
            connection.disconnect()
        }
    }
}