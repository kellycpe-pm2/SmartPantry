package com.example.smartpantry.storage

import android.content.Context
import com.example.smartpantry.model.long
import com.example.smartpantry.storage.local.NotificationLocalDataSource
import com.example.smartpantry.storage.remote.NotificationRemoteDataSource
import com.example.smartpantry.storage.remote.supabase
import io.github.jan.supabase.auth.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

internal object NotificationBadge { val count = MutableStateFlow(0L) }

/** Coordinates local decisions, retry queues, remote calls and the shared badge. */
internal class NotificationRepository(
    context: Context,
    private val account: String? = supabase.auth.currentUserOrNull()?.id
) {
    private companion object {
        val requests = Mutex()
        val changes = MutableStateFlow(0L)
    }
    private val local = NotificationLocalDataSource(
        context, account, { supabase.auth.currentUserOrNull()?.id }, ::publish
    )
    val updates get() = changes
    fun owner(): String = checkNotNull(account) { "Please sign in again." }
    fun cached(): JsonObject = local.cached()
    fun settings(): JsonObject = local.settings()

    private fun publish() {
        if (account != null && account == supabase.auth.currentUserOrNull()?.id) {
            NotificationBadge.count.value = local.cached().long("unread")
        }
        changes.value++
    }

    fun updateShoppingIssue(hasPending: Boolean) = local.updateShoppingIssue(hasPending)
    fun recordTimer(token: String, title: String, body: String, recipeTarget: Long, ended: Long) =
        local.recordTimer(token, title, body, recipeTarget, ended)
    fun changeLocal(rows: List<JsonObject>, clear: Boolean) = local.changeLocal(rows, clear)
    fun claimDeviceAlert(row: JsonObject): Boolean = local.claimDeviceAlert(row)

    suspend fun call(action: String = "list", payload: JsonObject = JsonObject(emptyMap())): JsonObject =
        withContext(Dispatchers.IO) {
            requests.withLock {
                val uid = owner()
                local.requireStorage()
                val remote = NotificationRemoteDataSource(uid)
                if (action == "settings" || action == "save_settings") {
                    val result = remote.call(action, payload)
                    local.saveSettings(result)
                    return@withLock result
                }
                val (timers, decisions, oldReads) = local.pendingChanges()
                timers.values.forEach { remote.call("timer_complete", it.jsonObject) }
                oldReads.mapNotNull(String::toLongOrNull).forEach { id ->
                    remote.call("read", buildJsonObject { put("id", id) })
                }
                val result = if (decisions.isEmpty()) remote.call(action, payload)
                else remote.call("apply_decisions", buildJsonObject { put("decisions", JsonObject(decisions)) })
                local.applySnapshot(result, timers, decisions)
            }
        }
}
