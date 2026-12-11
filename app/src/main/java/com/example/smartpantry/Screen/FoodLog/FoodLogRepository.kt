
package com.example.smartpantry.Screen.FoodLog

import android.content.Context
import androidx.room.withTransaction
import com.example.smartpantry.model.FoodLog
import com.example.smartpantry.storage.local.AppDatabase
import com.example.smartpantry.storage.local.FoodLogDao
import com.example.smartpantry.storage.local.toEntity
import com.example.smartpantry.storage.local.toModel
import com.example.smartpantry.storage.remote.supabase
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.LocalDate

object FoodLogRepository {

    private val table get() = supabase.postgrest["food_log"]

    private lateinit var foodLogDao: FoodLogDao
    private lateinit var database: AppDatabase

    private val foodLogSyncMutex = Mutex()

    fun initialise(context: Context) {
        database = AppDatabase.get(context.applicationContext)
        foodLogDao = database.foodLogDao()
    }

    private fun currentUserId(): String {
        return supabase.auth.currentUserOrNull()?.id
            ?: throw IllegalStateException("User not logged in")
    }

    // Download complete FoodLog history
    suspend fun sync(): Boolean =
        foodLogSyncMutex.withLock {

            val userId = currentUserId()

            try {
                val pendingDao = database.pendingConsumptionDao()
                val pending = pendingDao.getAll(userId)
                for (event in pending) {
                    check(currentUserId() == userId)
                    try {
                        supabase.postgrest.rpc("sync_food_consumption", buildJsonObject {
                            put("p_event_id", event.foodLogEventId)
                            put("p_name", event.foodName)
                            put("p_category", event.foodCategory)
                            put("p_qty", event.foodQuantity)
                            put("p_unit", event.unit)
                            put("p_date", event.recordDate)
                        })
                    } catch (e: CancellationException) { throw e }
                    catch (e: Exception) { android.util.Log.w("FoodLog", "Pending consumption retained", e) }
                }
                val foodLogs = mutableListOf<FoodLog>()
                val pageSize = 500
                var offset = 0L

                while (true) {

                    val page = table.select {
                        filter {
                            eq("user_id", userId)
                        }

                        order("food_log_id", Order.ASCENDING)

                        range(
                            offset,
                            offset + pageSize - 1
                        )
                    }.decodeList<FoodLog>()

                    foodLogs.addAll(page)

                    if (page.size < pageSize) break

                    offset += pageSize
                }

                check(currentUserId() == userId)

                database.withTransaction {
                    foodLogDao.replaceAll(userId, foodLogs.map { it.toEntity(userId) })
                    val confirmed = foodLogs.mapNotNull { it.foodLogEventId }.toSet()
                    pending.filter { it.foodLogEventId in confirmed }.forEach {
                        pendingDao.delete(it.foodLogEventId, userId)
                    }
                    pendingDao.getAll(userId).isEmpty()
                }

            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                false
            }
        }

    // Retrieve records from local Room database
    suspend fun cachedBetween(
        from: LocalDate,
        toExclusive: LocalDate
    ): List<FoodLog> {

        val uid = currentUserId()
        return database.withTransaction {
            val saved = foodLogDao.between(uid, from.toString(), toExclusive.toString()).map { it.toModel() }
            val ids = saved.mapNotNull { it.foodLogEventId }.toSet()
            val pending = database.pendingConsumptionDao().between(uid, from.toString(), toExclusive.toString())
                .filterNot { it.foodLogEventId in ids }.map { it.toModel() }
            (saved + pending).sortedWith(compareByDescending<FoodLog> { it.date }.thenByDescending { it.createdAt.orEmpty() })
        }
    }

    // Synchronise online, then read local records
    suspend fun between(
        from: LocalDate,
        toExclusive: LocalDate
    ): List<FoodLog> {

        val userId = currentUserId()

        sync()

        check(currentUserId() == userId)

        return cachedBetween(from, toExclusive)
    }

    // Add record online

    suspend fun add(r: FoodLog) {
        table.insert(buildJsonObject {
            put("record_type", r.type)
            put("food_name", r.foodName)
            put("food_category", r.category)
            put("food_quantity", r.quantity)
            put("unit", r.unit)
            put("record_date", r.date)
            put("food_log_notes", r.notes)
            put("wasted_cost", r.wastedCost)
            put("food_log_cost_source", r.foodLogCostSource)
            put("ingredient_user_id", r.ingredientUserId)
            put("is_auto", r.isAuto)
            put("user_id", currentUserId())
        })
    }


    // Update record online

    suspend fun update(id: Long, r: FoodLog) {

        table.update(buildJsonObject {
            put("food_name", r.foodName)
            put("food_category", r.category)
            put("food_quantity", r.quantity)
            put("unit", r.unit)
            put("record_date", r.date)
            put("food_log_notes", r.notes)
            put("wasted_cost", r.wastedCost)
            put("food_log_cost_source", r.foodLogCostSource)
        }) {
            filter {
                eq("food_log_id", id)
                eq("user_id", currentUserId())
            }
        }
    }
    // Delete record online
    suspend fun delete(id: Long) {

        table.delete {
            filter {
                eq("food_log_id", id)
                eq("user_id", currentUserId())
            }
        }
    }

    // Synchronise expired pantry ingredients
    suspend fun syncExpired() {
        supabase.postgrest.rpc("sync_expired_waste")
    }
}


