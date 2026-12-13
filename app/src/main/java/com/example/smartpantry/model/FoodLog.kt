package com.example.smartpantry.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.util.Locale

@Serializable
data class FoodLog(
    @SerialName("food_log_id") val id: Long? = null,
    @SerialName("record_type") val type: String,                 // Consumed / Wasted
    @SerialName("food_name") val foodName: String,
    @SerialName("food_category") val category: String,
    @SerialName("food_quantity") val quantity: Double,
    val unit: String,
    @SerialName("record_date") val date: String,                 // yyyy-MM-dd
    @SerialName("food_log_notes") val notes: String? = null,
    @SerialName("wasted_cost") val wastedCost: Double? = null,
    @SerialName("food_log_cost_source") val foodLogCostSource: String = "auto",
    @SerialName("ingredient_user_id") val ingredientUserId: Long? = null,
    @SerialName("is_auto") val isAuto: Boolean = false,
    @SerialName("food_log_created_at") val createdAt: String? = null,
    @SerialName("food_log_event_id") val foodLogEventId: String? = null
)

val UNITS = listOf("g", "kg", "mL", "L", "pcs", "bag", "carton", "bunch")
fun normaliseFoodLogUnit(unit: String): String {
    return when (unit.trim().lowercase(Locale.ROOT)) {
        "g" -> "g"
        "kg" -> "kg"
        "ml" -> "mL"
        "l" -> "L"
        "pc", "pcs", "piece", "pieces" -> "pcs"
        "bag" -> "bag"
        "carton" -> "carton"
        "bunch" -> "bunch"
        else -> unit.trim()
    }
}
val CATEGORIES = listOf(
    "Vegetable", "Fruit", "Meat", "Poultry", "Seafood", "Dairy & Eggs",
    "Grains & Noodles", "Legumes & Nuts", "Oils & Fats", "Spices & Herbs",
    "Condiments & Sauces", "Baking & Sweeteners", "Canned & Jarred",
    "Frozen Foods", "Beverages", "Other"
)


fun allowedUnitsForCategory(category: String): List<String> {
    return when (category.trim()) {

        "Vegetable", "Fruit" ->
            listOf("g", "kg", "pcs", "bag", "bunch")

        "Meat", "Poultry", "Seafood" ->
            listOf("g", "kg", "pcs")

        "Dairy & Eggs" ->
            listOf("g", "kg", "mL", "L", "pcs", "carton")

        "Grains & Noodles", "Legumes & Nuts" ->
            listOf("g", "kg", "bag")

        "Oils & Fats" ->
            listOf("g", "kg", "mL", "L")

        "Spices & Herbs" ->
            listOf("g", "kg", "bunch")

        "Condiments & Sauces" ->
            listOf("g", "kg", "mL", "L")

        "Baking & Sweeteners" ->
            listOf("g", "kg", "mL", "L", "bag")

        "Canned & Jarred" ->
            listOf("g", "kg", "mL", "L", "pcs")

        "Frozen Foods" ->
            listOf("g", "kg", "pcs", "bag")

        "Beverages" ->
            listOf("mL", "L", "pcs", "carton")

        "Other" -> UNITS

        else -> emptyList()
    }
}


/** quantity in g / mL / pcs so kg and L can be added to g and mL */
fun FoodLog.base() = if (unit == "kg" || unit == "L") quantity * 1000 else quantity

/** e.g. "1200 g · 500 mL · 3 pcs · 2 bag" (g/kg and mL/L are added together, count units stay separate) */
private fun num(v: Double): String =
    if (v % 1.0 == 0.0) v.toLong().toString()
    else "%.1f".format(Locale.US, v).trimEnd('0').trimEnd('.')

// 15500 -> 15.5k, 2_300_000 -> 2.3M; small numbers stay plain
private fun compact(v: Double): String = when {
    v >= 1_000_000 -> num(v / 1_000_000) + "M"
    v >= 10_000 -> num(v / 1_000) + "k"
    else -> num(v)
}

fun List<FoodLog>.totalText(): String {
    val parts = mutableListOf<String>()

    // weight: g -> kg (>= 1000 g) -> t (>= 1000 kg)
    val g = filter { it.unit == "g" || it.unit == "kg" }
        .sumOf { if (it.unit == "kg") it.quantity * 1000 else it.quantity }
    if (g > 0) parts += when {
        g >= 1_000_000 -> "${compact(g / 1_000_000)} t"
        g >= 1_000 -> "${compact(g / 1_000)} kg"
        else -> "${num(g)} g"
    }

    // volume: mL -> L (>= 1000 mL)
    val ml = filter { it.unit == "mL" || it.unit == "L" }
        .sumOf { if (it.unit == "L") it.quantity * 1000 else it.quantity }
    if (ml > 0) parts += if (ml >= 1_000) "${compact(ml / 1_000)} L" else "${num(ml)} mL"

    // pcs, carton, bag, bunch
    filter { it.unit !in setOf("g", "kg", "mL", "L") }
        .groupBy { it.unit }
        .forEach { (u, l) -> parts += "${compact(l.sumOf { it.quantity })} $u" }

    return if (parts.isEmpty()) "0 g" else parts.joinToString(" · ")
}


fun List<FoodLog>.costText(): String {
    val wastedRecords = filter { it.type == "Wasted" }

    if (wastedRecords.isEmpty())
        return "RM 0.00"

    val knownCosts = wastedRecords.mapNotNull { it.wastedCost }

    if (knownCosts.isEmpty())
        return "Unknown"

    val totalCost = knownCosts.sum()

    return "RM %.2f".format(Locale.US, totalCost)
}


fun List<FoodLog>.knownCostCount(): Int =
    count {
        it.type == "Wasted" && it.wastedCost != null
    }

fun List<FoodLog>.unknownCostCount(): Int =
    count {
        it.type == "Wasted" && it.wastedCost == null
    }


fun validate(
    type: String,
    name: String,
    cat: String,
    qty: String,
    unit: String,
    date: String
): String? {

    val d = runCatching {
        LocalDate.parse(date)
    }.getOrNull()

    val foodLogQuantity = qty.toDoubleOrNull()

    return when {

        type !in listOf("Consumed", "Wasted") ->
            "Select record type"

        name.isBlank() ->
            "Enter food name"

        cat !in CATEGORIES ->
            "Select food category"

        foodLogQuantity == null ||
                !foodLogQuantity.isFinite() ||
                foodLogQuantity <= 0.0 ->
            "Quantity must be greater than 0.00"

        unit !in UNITS ->
            "Select a unit"

        unit !in allowedUnitsForCategory(cat) ->
            "Select a valid unit for $cat"

        d == null ->
            "Date must be yyyy-MM-dd"

        d.isAfter(LocalDate.now()) ->
            "Date cannot be in the future"

        else -> null
    }
}
