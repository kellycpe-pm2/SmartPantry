package com.example.smartpantry.core

import com.example.smartpantry.model.recipeUnits

internal val measuredUnits = recipeUnits.filterNot { it == "pcs" }.toSet()
private val decimal = Regex("[0-9]+(?:[.,][0-9]+)?")

internal fun numericInputProblem(
    raw: String,
    decimalPlaces: Int,
    allowZero: Boolean,
    maximum: Double,
    rangeMessage: String,
    requiredMessage: String
): String? {
    val value = raw.trim()
    if (value.isEmpty()) return requiredMessage
    if (value.startsWith('-') && decimal.matches(value.drop(1))) return rangeMessage
    if (!decimal.matches(value)) return "Enter a number with a decimal point if needed."
    val normalized = value.replace(',', '.')
    val places = normalized.substringAfter('.', "").length
    val amount = normalized.toDoubleOrNull()
    if (amount == null || !amount.isFinite() || amount > maximum || (!allowZero && amount == 0.0)) {
        return rangeMessage
    }
    if (places > decimalPlaces) {
        return if (decimalPlaces == 0) "Use a whole number." else "Use up to $decimalPlaces decimal places."
    }
    return null
}

internal fun validShoppingQuantity(value: Double, unit: String): Boolean =
    value.isFinite() && value > 0 && value <= 999 &&
        if (unit in measuredUnits) java.math.BigDecimal.valueOf(value).stripTrailingZeros().scale() <= 3
        else unit == "pcs" && value % 1.0 == 0.0

internal fun shoppingQuantityHint(unit: String): String = if (unit in measuredUnits)
    "More than 0, up to 999; up to 3 decimal places."
else "Whole number from 1 to 999."

internal fun quantityInputProblem(raw: String, unit: String, maximum: Double): String? {
    if (unit !in recipeUnits) return "Choose a supported unit."
    val range = if (maximum == 999.0) shoppingQuantityHint(unit)
        else "Enter a positive quantity up to 1,000,000."
    return numericInputProblem(raw, if (unit in measuredUnits) 3 else 0, false, maximum, range, "Enter a quantity.")
}
