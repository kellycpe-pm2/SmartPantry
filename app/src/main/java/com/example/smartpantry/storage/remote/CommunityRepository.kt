package com.example.smartpantry.storage.remote

import android.content.Context
import android.net.Uri
import com.example.smartpantry.storage.remote.supabase
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.storage.storage
import io.ktor.http.ContentType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.io.File
import java.util.UUID

internal class CommunityRepository {
    fun userId(): String = supabase.auth.currentUserOrNull()?.id ?: error("Please sign in again.")
    suspend fun call(action: String, payload: JsonObject = buildJsonObject {}): JsonObject = withContext(Dispatchers.IO) {
        supabase.auth.sessionStatus.first { it !is SessionStatus.Initializing }
        userId()
        val response = supabase.postgrest.rpc(if(action in setOf("feed","draft","save_recipe","catalog","detail","add_missing","personal_needs","shopping_items")) "community_meals_v1" else "community_api", buildJsonObject {
            put("p_action", action); put("p_payload", payload)
        })
        Json.parseToJsonElement(response.data) as? JsonObject ?: error("The server returned an unexpected response.")
    }
    suspend fun v5(action:String,payload:JsonObject=buildJsonObject{}):JsonObject=withContext(Dispatchers.IO) {
        supabase.auth.sessionStatus.first { it !is SessionStatus.Initializing }; userId()
        Json.parseToJsonElement(supabase.postgrest.rpc("community_meals_v1",buildJsonObject { put("p_action",action);put("p_payload",payload) }).data).jsonObject
    }
    suspend fun recommendations(search:String="",page:Int=0,mealTypes:List<String> = emptyList(),preferCurrentMeal:Boolean=false):JsonObject=withContext(Dispatchers.IO) {
        supabase.auth.sessionStatus.first { it !is SessionStatus.Initializing }; userId()
        Json.parseToJsonElement(supabase.postgrest.rpc("community_meals_for_you",buildJsonObject { put("p_search",search);put("p_page",page);put("p_meal_types",buildJsonArray{mealTypes.forEach{add(it)}});put("p_prefer_current",preferCurrentMeal) }).data).jsonObject
    }
    suspend fun importImage(context: Context, uri: Uri): String =
        com.example.smartpantry.storage.local.CommunityImageStorage.importImage(context, uri)
    suspend fun uploadImage(path: String): String = withContext(Dispatchers.IO) {
        if (path.isBlank() || path.startsWith("https://")) return@withContext path
        val file = File(path)
        require(file.exists() && file.length() <= 5 * 1024 * 1024) { "Choose a photo smaller than 5 MB." }
        val objectPath = "${userId()}/${UUID.randomUUID()}.jpg"
        val bucket = supabase.storage.from("community-images")
        bucket.upload(objectPath, file.readBytes()) { contentType = ContentType.Image.JPEG }
        bucket.publicUrl(objectPath)
    }
}