package com.example.smartpantry.storage.local

import android.content.Context
import com.example.smartpantry.model.RemoteShoppingItem
import com.example.smartpantry.model.ShoppingPending
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*

/** Account-scoped disk state only. Existing preference names and atomic queue writes are retained. */
internal class ShoppingLocalDataSource(context: Context, owner: String) {
    val prefs = context.applicationContext.getSharedPreferences("shopping_offline_$owner", Context.MODE_PRIVATE)
    val codec = Json { ignoreUnknownKeys = true }
    val hasCache: Boolean get() = prefs.contains("items")
    val hasPantryCache: Boolean get() = prefs.contains("pantry")
    val pantryUpdatedAt: Long get() = prefs.getLong("updated_pantry", 0L)
    fun reviewDecision(id: Long): String? = prefs.getString("review_$id", null)
    fun rememberReview(id: Long, fingerprint: String) {
        check(prefs.edit().putString("review_$id", fingerprint).commit()) { "Could not save your review decision. Please retry." }
    }
    fun resolvedId(id: Long): Long = prefs.getLong("resolved_$id", id)
    fun nextLocalItemId(rows: List<RemoteShoppingItem>, queue: List<ShoppingPending>): Long {
        val used = rows.map { it.id } + queue.map { it.item.id } +
            prefs.all.keys.mapNotNull { key -> key.removePrefix("resolved_").takeIf { key.startsWith("resolved_") }?.toLongOrNull() }
        return (used.minOrNull()?.coerceAtMost(0L) ?: 0L) - 1L
    }

    inline fun <reified T> cached(key: String, fallback: T): T =
        prefs.getString(key, null)?.let { codec.decodeFromJsonElement<T>(upgradeShoppingCache(Json.parseToJsonElement(it), legacyMappings(), legacyNames())) } ?: fallback
    inline fun <reified T> store(key: String, value: T) {
        val editor=prefs.edit().putString(key, codec.encodeToString(value))
        if(key=="pantry") editor.putLong("updated_pantry",System.currentTimeMillis())
        check(editor.commit()) { "Could not save on this device. Free up storage and retry." }
    }
    fun legacyMappings(): Map<Long,Long> = runCatching {
        Json.parseToJsonElement(prefs.getString("ingredient_legacy_map","{}")!!).jsonObject.mapNotNull { (k,v) ->
            val old=k.toLongOrNull();val target=v.jsonPrimitive.longOrNull
            if(old!=null && target!=null)old to target else null
        }.toMap()
    }.getOrDefault(emptyMap())
    fun legacyNames(): Map<Long,JsonObject> = runCatching {
        Json.parseToJsonElement(prefs.getString("custom","[]")!!).jsonArray.map { it.jsonObject }.associateBy { it["id"]!!.jsonPrimitive.long }
    }.getOrDefault(emptyMap())
    fun upgradeLegacyCache(result: JsonObject) {
        val mapping=result.map { (k,v)->k.toLong() to v.jsonPrimitive.long }.toMap()
        val editor=prefs.edit().putString("ingredient_legacy_map",result.toString())
        for(key in listOf("items","pending","local_catalog")) {
            val raw=prefs.getString(key,null) ?: continue
            if(!prefs.contains("before_ingredient_unification_$key"))editor.putString("before_ingredient_unification_$key",raw)
            editor.putString(key,upgradeShoppingCache(Json.parseToJsonElement(raw),mapping,legacyNames()).toString())
        }
        check(editor.commit()) { "Could not upgrade the shopping cache. Free up storage and retry." }
    }
    fun pending(): List<ShoppingPending> = cached("pending", emptyList())
    fun commit(rows: List<RemoteShoppingItem>, queue: List<ShoppingPending>, resolved: Pair<Long,Long>? = null, localCatalog: List<RemoteShoppingItem>? = null) {
        val editor=prefs.edit().putString("items",codec.encodeToString(rows)).putString("pending",codec.encodeToString(queue))
        localCatalog?.let { editor.putString("local_catalog",codec.encodeToString(it)) }
        resolved?.let {
            editor.putLong("resolved_${it.first}",it.second)
            prefs.getString("review_${it.first}",null)?.let { decision -> editor.putString("review_${it.second}",decision).remove("review_${it.first}") }
        }
        check(editor.commit()) { "Could not save on this device. Free up storage and retry." }
    }
}
