package com.example.smartpantry.storage.remote

import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

/** Sends the original notifications_api request and guards the account before and after it. */
internal class NotificationRemoteDataSource(
    private val owner: String,
    private val currentAccount: () -> String? = { supabase.auth.currentUserOrNull()?.id }
) {
    suspend fun call(operation: String, values: JsonObject = JsonObject(emptyMap())): JsonObject =
        withContext(Dispatchers.IO) {
            check(currentAccount() == owner) { "Account changed." }
            val response = supabase.postgrest.rpc("notifications_api", buildJsonObject {
                put("p_action", operation)
                put("p_payload", JsonObject(values + ("owner_id" to JsonPrimitive(owner))))
            })
            check(currentAccount() == owner) { "Account changed." }
            Json.parseToJsonElement(response.data).jsonObject
        }
}
