package com.example.smartpantry.Screen.FoodLog

import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.smartpantry.model.FoodLog
import com.example.smartpantry.model.base
import com.example.smartpantry.model.costText
import com.example.smartpantry.model.totalText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

class FoodLogViewModel : ViewModel() {
    // history
    var month by mutableStateOf(YearMonth.now()); private set
    var records by mutableStateOf<List<FoodLog>>(emptyList()); private set
    var typeFilter by mutableStateOf("All"); private set           // All / Consumed / Wasted
    var error by mutableStateOf<String?>(null); private set
    var editing by mutableStateOf<FoodLog?>(null)       // record being edited (null = adding)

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
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        week = FoodLogRepository.between(monday, today.plusDays(1))
        weekSnapshotDate = today
    }

    val shown get() = records.filter { typeFilter == "All" || it.type == typeFilter }

    init { loadMonth() }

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
            val monday = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            FoodLogRepository.between(monday, LocalDate.now().plusDays(1))      // Mon to today
        } else {
            FoodLogRepository.between(month.atDay(1), month.plusMonths(1).atDay(1))
                .filter { it.date.startsWith(month.toString()) }
        }
    }

    fun loadMonth() = run { fetchMonth() }

    fun refresh() = run {
        refreshing = true
        try {
            FoodLogRepository.syncExpired()   // also picks up newly expired items
            fetchMonth()
            loadWeek()
        } finally { refreshing = false }
    }

    fun save(r: FoodLog, done: () -> Unit) = run {
        if (r.id == null) FoodLogRepository.add(r) else FoodLogRepository.update(r.id, r)
        loadMonth(); done()
    }
    fun delete(r: FoodLog) = run { r.id?.let { FoodLogRepository.delete(it) }; loadMonth() }
    fun syncExpired() = run(onFailure = { weekFailure = it }) {
        weekFailure = null
        FoodLogRepository.syncExpired()
        loadMonth()
        loadWeek()
    }

    fun loadAnalysis(d: Int = days) = run {
        days = d
        analysis = FoodLogRepository.between(LocalDate.now().minusDays(d - 1L), LocalDate.now().plusDays(1))
    }


    // analysis data
    fun consumed() = analysis.filter { it.type == "Consumed" }
    fun wasted() = analysis.filter { it.type == "Wasted" }
    fun wasteByCategory() = wasted().groupBy { it.category }.mapValues { e -> e.value.sumOf { it.base() } }.toList()
    fun weekly() = analysis.groupBy { LocalDate.parse(it.date).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }
        .toSortedMap().map { (week, l) -> Triple(week, l.filter { it.type == "Consumed" }.sumOf { it.base() }, l.filter { it.type == "Wasted" }.sumOf { it.base() }) }
    fun monthly() = analysis
        .groupBy { YearMonth.from(LocalDate.parse(it.date)) }
        .toSortedMap()
        .map { (m, l) ->
            Triple(
                m,
                l.filter { it.type == "Consumed" }.sumOf { it.base() },
                l.filter { it.type == "Wasted" }.sumOf { it.base() }
            )
        }

    fun pdfBytes(): ByteArray = FoodReportPdf.build(
        FoodReportPdf.Input(
            periodLabel = "Last $days days",
            consumedText = consumed().totalText(),
            wastedText = wasted().totalText(),
            wastedCost = wasted().costText(),
            categories = wasteByCategory(),
            weeks = weekly().map { Triple(it.first.toString(), it.second, it.third) },
            months = monthly().map { Triple(it.first.month.name.take(3), it.second, it.third) }
        )
    )
}