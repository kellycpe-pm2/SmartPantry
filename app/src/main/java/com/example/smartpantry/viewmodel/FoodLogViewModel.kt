package com.example.smartpantry.Screen.FoodLog

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import com.example.smartpantry.model.FoodLog
import com.example.smartpantry.model.base
import com.example.smartpantry.model.costText
import com.example.smartpantry.model.knownCostCount
import com.example.smartpantry.model.totalText
import com.example.smartpantry.model.unknownCostCount
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters
import com.example.smartpantry.Ai.IngredientAiRepository
import com.example.smartpantry.core.isDeviceOffline
import com.example.smartpantry.storage.remote.supabase
import io.github.jan.supabase.auth.auth
import com.example.smartpantry.model.UNITS
import kotlinx.coroutines.Job

class FoodLogViewModel(
    application: Application
) : AndroidViewModel(application) {

    var foodLogIsOffline by mutableStateOf(false)
        private set

    private var foodLogActiveSyncs by mutableStateOf(0)

    val foodLogIsSyncing: Boolean
        get() = foodLogActiveSyncs > 0

    var foodLogLastSynced by mutableStateOf<Long?>(null)
        private set

    // history
    var month by mutableStateOf(YearMonth.now()); private set
    var records by mutableStateOf<List<FoodLog>>(emptyList()); private set
    var typeFilter by mutableStateOf("All"); private set           // All / Consumed / Wasted
    var error by mutableStateOf<String?>(null); private set
    var editing by mutableStateOf<FoodLog?>(null)       // record being edited (null = adding)

    var foodLogAiEstimating by mutableStateOf(false)
        private set

    var foodLogAiError by mutableStateOf<String?>(null)
        private set

    private var foodLogAiJob: Job? = null

    private var foodLogAiRequestId = 0L


    // analysis
    var days by mutableStateOf(30); private set
    var analysis by mutableStateOf<List<FoodLog>>(emptyList()); private set

    // this week's records (Mon to today) for the home dashboard
    var week by mutableStateOf<List<FoodLog>>(emptyList()); private set
    internal var weekFailure by mutableStateOf<Throwable?>(null); private set
    internal var weekSnapshotDate by mutableStateOf<LocalDate?>(null); private set
    fun loadWeek() = run(onFailure = { weekFailure = it }) {

        weekFailure = null

        val today = LocalDate.now()

        val monday = today.with(
            TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)
        )

        week = FoodLogRepository.cachedBetween(
            monday,
            today.plusDays(1)
        )

        syncFoodLog()

        week = FoodLogRepository.cachedBetween(
            monday,
            today.plusDays(1)
        )

        weekSnapshotDate = today
    }

    val shown get() = records.filter { typeFilter == "All" || it.type == typeFilter }

    init {
        FoodLogRepository.initialise(application)
        loadMonth()
    }

    private fun run(onFailure: (Exception) -> Unit = {}, block: suspend () -> Unit) {
        viewModelScope.launch {
            error = null
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "Something went wrong"; onFailure(e) }
        }
    }

    fun changeMonth(delta: Long) { month = month.plusMonths(delta); loadMonth() }   // one month at a time
    fun changeType(v: String) { typeFilter = v }
    var refreshing by mutableStateOf(false); private set

    var period by mutableStateOf("Month"); private set       // "Week" or "Month"
    fun changePeriod(p: String) { period = p; typeFilter = "All"; loadMonth() }
    fun showWeek() = changePeriod("Week")                      // used by the Home card

    private suspend fun fetchMonth() {

        records = if (period == "Week") {

            val monday = LocalDate.now().with(
                TemporalAdjusters.previousOrSame(
                    DayOfWeek.MONDAY
                )
            )

            FoodLogRepository.cachedBetween(
                monday,
                LocalDate.now().plusDays(1)
            )

        } else {

            FoodLogRepository.cachedBetween(
                month.atDay(1),
                month.plusMonths(1).atDay(1)
            )
        }
    }

    fun loadMonth() = run {
        foodLogActiveSyncs++
        try {

            // Display cached records immediately
            fetchMonth()

            // Fetch the latest records from Supabase
            syncFoodLog()

            // Display updated local records
            fetchMonth()
        } finally { foodLogActiveSyncs-- }
    }


    fun refresh() = run {

        refreshing = true

        try {

            // Display cached records first
            fetchMonth()

            try {
                if (!isDeviceOffline(getApplication<Application>())) FoodLogRepository.syncExpired()

            } catch (e: CancellationException) {
                throw e

            } catch (e: Exception) {
                android.util.Log.w(
                    "FoodLog",
                    "Expiry synchronisation failed",
                    e
                )
            }

            syncFoodLog()

            fetchMonth()

            loadWeek()

        } finally {
            refreshing = false
        }
    }



    fun cancelWasteCostEstimate() {
        foodLogAiRequestId++
        foodLogAiJob?.cancel()
        foodLogAiJob = null
        foodLogAiEstimating = false
        foodLogAiError = null
    }

    fun estimateWasteCost(
        foodName: String,
        quantity: String,
        unit: String,
        onEstimated: (Double) -> Unit
    ) {
        cancelWasteCostEstimate()

        val cleanName = foodName.trim()
        val parsedQuantity = quantity.toDoubleOrNull()

        if (cleanName.isBlank()) {
            foodLogAiError = "Please enter a food name first."
            return
        }

        if (
            parsedQuantity == null ||
            !parsedQuantity.isFinite() ||
            parsedQuantity <= 0.0
        ) {
            foodLogAiError = "Please enter a valid quantity."
            return
        }

        if (unit !in UNITS) {
            foodLogAiError = "Please select a valid unit."
            return
        }

        val requestId = foodLogAiRequestId

        foodLogAiEstimating = true

        foodLogAiJob = viewModelScope.launch {
            try {
                val accessToken =
                    supabase.auth.currentSessionOrNull()?.accessToken
                        ?: throw IllegalStateException(
                            "Your session has expired. Please sign in again."
                        )

                val estimatedCost =
                    IngredientAiRepository.estimateWasteCost(
                        accessToken = accessToken,
                        foodName = cleanName,
                        quantity = parsedQuantity,
                        unit = unit
                    )

                if (requestId != foodLogAiRequestId) {
                    return@launch
                }

                if (estimatedCost == null) {
                    foodLogAiError =
                        "AI could not estimate the cost. Please enter it manually."
                } else {
                    onEstimated(estimatedCost)
                }

            } catch (e: CancellationException) {
                throw e

            } catch (e: Exception) {
                if (requestId == foodLogAiRequestId) {
                    foodLogAiError =
                        e.message ?: "Unable to estimate waste cost."
                }

            } finally {
                if (requestId == foodLogAiRequestId) {
                    foodLogAiEstimating = false
                    foodLogAiJob = null
                }
            }
        }
    }


    private fun validateWasteCost(r: FoodLog): String? {

        if (r.type != "Wasted" || r.isAuto) {
            return null
        }

        return when (r.foodLogCostSource) {

            "auto", "unknown" -> null

            "manual", "ai" -> {
                val cost = r.wastedCost

                if (
                    cost == null ||
                    !cost.isFinite() ||
                    cost < 0.0
                ) {
                    "Please enter a valid non-negative wasted cost."
                } else {
                    null
                }
            }

            else -> "Please select a valid cost option."
        }
    }



    fun save(r: FoodLog, done: () -> Unit) = run {

        val validationError = validateWasteCost(r)

        if (validationError != null) {
            error = validationError
            return@run
        }

        val foodLogToSave = when {

            r.type != "Wasted" -> r.copy(
                wastedCost = 0.0,
                foodLogCostSource = "auto"
            )

            r.isAuto -> r.copy(
                foodLogCostSource = "auto"
            )

            r.foodLogCostSource == "unknown" -> r.copy(
                wastedCost = null
            )

            r.foodLogCostSource == "auto" -> r.copy(
                wastedCost = null
            )

            else -> r
        }

        val recordId = foodLogToSave.id

        if (recordId == null) {
            FoodLogRepository.add(foodLogToSave)
        } else {
            FoodLogRepository.update(
                recordId,
                foodLogToSave
            )
        }

        cancelWasteCostEstimate()

        loadMonth()
        done()
    }

    fun delete(r: FoodLog) = run { r.id?.let { FoodLogRepository.delete(it) }; loadMonth() }

    fun syncExpired() = run {

        weekFailure = null

        // Display cached records first
        fetchMonth()

        try {
            if (!isDeviceOffline(getApplication<Application>())) FoodLogRepository.syncExpired()

        } catch (e: CancellationException) {
            throw e

        } catch (e: Exception) {
            android.util.Log.w(
                "FoodLog",
                "Expiry synchronisation failed",
                e
            )
        }

        syncFoodLog()

        fetchMonth()

        loadWeek()
    }


    fun loadAnalysis(d: Int = days) = run {
        foodLogActiveSyncs++
        try {

            days = d

            val from = LocalDate.now().minusDays(d - 1L)
            val toExclusive = LocalDate.now().plusDays(1)

            // Display cached analytics first
            analysis = FoodLogRepository.cachedBetween(
                from,
                toExclusive
            )

            // Update cache
            syncFoodLog()

            // Display latest available analytics
            if (days == d) {
                analysis = FoodLogRepository.cachedBetween(
                    from,
                    toExclusive
                )
            }
        } finally { foodLogActiveSyncs-- }
    }


    // analysis data
    fun consumed() = analysis.filter { it.type == "Consumed" }
    fun wasted() = analysis.filter { it.type == "Wasted" }
    fun wasteByCategory() = wasted().groupBy { it.category }.mapValues { e -> e.value.size.toDouble() }.toList()
    fun weekly() = analysis.groupBy { LocalDate.parse(it.date).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }
        .toSortedMap().map { (week, l) -> Triple(week, l.count { it.type == "Consumed" }.toDouble(), l.count { it.type == "Wasted" }.toDouble()) }
    fun monthly() = analysis
        .groupBy { YearMonth.from(LocalDate.parse(it.date)) }
        .toSortedMap()
        .map { (m, l) ->
            Triple(
                m,
                l.count { it.type == "Consumed" }.toDouble(),
                l.count { it.type == "Wasted" }.toDouble()
            )
        }


    fun pdfBytes(): ByteArray = FoodReportPdf.build(
        FoodReportPdf.Input(
            periodLabel = "Last $days days",
            consumedText = consumed().totalText(),
            wastedText = wasted().totalText(),
            wastedCost = wasted().costText(),
            categories = wasteByCategory(),
            weeks = weekly().map {
                Triple(it.first.toString(), it.second, it.third)
            },
            months = monthly().map {
                Triple(
                    it.first.month.name.take(3),
                    it.second,
                    it.third
                )
            },
            knownCostCount = wasted().knownCostCount(),
            unknownCostCount = wasted().unknownCostCount()
        )
    )



    private suspend fun syncFoodLog(): Boolean {

        if (isDeviceOffline(getApplication<Application>())) {
            foodLogIsOffline = true
            return false
        }

        foodLogActiveSyncs++

        try {

            val foodLogSyncSuccessful =
                FoodLogRepository.sync()

            foodLogIsOffline = !foodLogSyncSuccessful

            if (foodLogSyncSuccessful) {
                foodLogLastSynced =
                    System.currentTimeMillis()
            }

            return foodLogSyncSuccessful

        } finally {
            foodLogActiveSyncs--
        }
    }

}