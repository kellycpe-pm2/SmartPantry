package com.example.smartpantry.Screen.FoodLog

import com.example.smartpantry.model.FoodLog
import com.example.smartpantry.storage.remote.supabase
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.LocalDate

object FoodLogRepository {
    private val table get() = supabase.postgrest["food_log"]

    suspend fun between(from: LocalDate, toExclusive: LocalDate): List<FoodLog> =
        table.select {
            filter { and { gte("record_date", from.toString()); lt("record_date", toExclusive.toString()) } }
            order("record_date", Order.DESCENDING)
        }.decodeList()

    suspend fun add(r: FoodLog) { table.insert(r) }

    /** record type and created date are never sent (also locked by a DB trigger) */
    suspend fun update(id: Long, r: FoodLog) {
        table.update(buildJsonObject {
            put("food_name", r.foodName); put("food_category", r.category)
            put("food_quantity", r.quantity); put("unit", r.unit)
            put("record_date", r.date); put("food_log_notes", r.notes)
        }) { filter { eq("food_log_id", id) } }
    }

    suspend fun delete(id: Long) { table.delete { filter { eq("food_log_id", id) } } }

    /** FN-F-P-1 / C-3 : call with the user's expired pantry items. The unique index
     *  (ingredient_user_id where is_auto) stops duplicates, so a second call is ignored. */
    suspend fun syncExpired() { supabase.postgrest.rpc("sync_expired_waste") }
}