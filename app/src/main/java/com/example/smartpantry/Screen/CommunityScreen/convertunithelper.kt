package com.example.smartpantry.Screen.CommunityScreen

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

enum class UnitFamily { MASS, VOLUME, COUNT, OTHER }

data class NormalizedUnit(
    val canonical: String,
    val family: UnitFamily,
    val factorToBase: BigDecimal
)

data class StockEvaluation(
    val comparable: Boolean,
    val sufficient: Boolean,
    val requiredInReqUnit: Double,
    val requiredInStockUnit: Double,
    val availableInReqUnit: Double,
    val missingInReqUnit: Double,
    val missingInStockUnit: Double,
    val remainingStockInStockUnit: Double,
    val displayUnit: String,
    val stockDisplayUnit: String
)

object UnitConversionHelper {

    private const val SCALE = 6
    private val EPSILON = 1e-6

    private val aliasMap: Map<String, NormalizedUnit> = mapOf(
        // Mass: base unit = g
        "g" to NormalizedUnit("g", UnitFamily.MASS, BigDecimal.ONE),
        "gram" to NormalizedUnit("g", UnitFamily.MASS, BigDecimal.ONE),
        "grams" to NormalizedUnit("g", UnitFamily.MASS, BigDecimal.ONE),
        "kg" to NormalizedUnit("kg", UnitFamily.MASS, BigDecimal("1000")),
        "kilogram" to NormalizedUnit("kg", UnitFamily.MASS, BigDecimal("1000")),
        "kilograms" to NormalizedUnit("kg", UnitFamily.MASS, BigDecimal("1000")),

        // Volume: base unit = ml
        "ml" to NormalizedUnit("ml", UnitFamily.VOLUME, BigDecimal.ONE),
        "milliliter" to NormalizedUnit("ml", UnitFamily.VOLUME, BigDecimal.ONE),
        "milliliters" to NormalizedUnit("ml", UnitFamily.VOLUME, BigDecimal.ONE),
        "millilitre" to NormalizedUnit("ml", UnitFamily.VOLUME, BigDecimal.ONE),
        "millilitres" to NormalizedUnit("ml", UnitFamily.VOLUME, BigDecimal.ONE),
        "l" to NormalizedUnit("l", UnitFamily.VOLUME, BigDecimal("1000")),
        "liter" to NormalizedUnit("l", UnitFamily.VOLUME, BigDecimal("1000")),
        "liters" to NormalizedUnit("l", UnitFamily.VOLUME, BigDecimal("1000")),
        "litre" to NormalizedUnit("l", UnitFamily.VOLUME, BigDecimal("1000")),
        "litres" to NormalizedUnit("l", UnitFamily.VOLUME, BigDecimal("1000")),

        // Individual pieces
        "pcs" to NormalizedUnit("pcs", UnitFamily.COUNT, BigDecimal.ONE),
        "pc" to NormalizedUnit("pcs", UnitFamily.COUNT, BigDecimal.ONE),
        "piece" to NormalizedUnit("pcs", UnitFamily.COUNT, BigDecimal.ONE),
        "pieces" to NormalizedUnit("pcs", UnitFamily.COUNT, BigDecimal.ONE),

        // Packaging units
        "pack" to NormalizedUnit("pack", UnitFamily.COUNT, BigDecimal.ONE),
        "packs" to NormalizedUnit("pack", UnitFamily.COUNT, BigDecimal.ONE),
        "bag" to NormalizedUnit("bag", UnitFamily.COUNT, BigDecimal.ONE),
        "bags" to NormalizedUnit("bag", UnitFamily.COUNT, BigDecimal.ONE),
        "carton" to NormalizedUnit("carton", UnitFamily.COUNT, BigDecimal.ONE),
        "cartons" to NormalizedUnit("carton", UnitFamily.COUNT, BigDecimal.ONE),
        "bunch" to NormalizedUnit("bunch", UnitFamily.COUNT, BigDecimal.ONE),
        "bunches" to NormalizedUnit("bunch", UnitFamily.COUNT, BigDecimal.ONE)
    )

    fun normalizeUnit(rawUnit: String): NormalizedUnit {
        val cleaned = rawUnit.trim()
            .lowercase()
            .replace(".", "")
            .replace(Regex("\\s+"), " ")
        return aliasMap[cleaned] ?: NormalizedUnit(
            canonical = cleaned,
            family = UnitFamily.OTHER,
            factorToBase = BigDecimal.ONE
        )
    }

    fun canonicalUnitName(rawUnit: String): String =
        normalizeUnit(rawUnit).canonical

    fun formatQuantity(value: Double): String {
        if (!value.isFinite()) return "0"
        if (value == 0.0) return "0"
        return BigDecimal.valueOf(value)
            .stripTrailingZeros()
            .toPlainString()
    }

    fun resolveUnitQuantity(
        catalogRow: JsonObject?,
        fallbackGramsPerPiece: Double = 0.0
    ): Pair<Double, String>? {
        if (catalogRow == null) {
            return fallbackGramsPerPiece
                .takeIf { it.isFinite() && it > 0.0 }
                ?.let { it to "g" }
        }

        val qty = catalogRow["unitQuantity"]?.jsonPrimitive?.doubleOrNull
            ?: catalogRow["unitWeight"]?.jsonPrimitive?.doubleOrNull
            ?: catalogRow["defaultUnitQuantity"]?.jsonPrimitive?.doubleOrNull
            ?: catalogRow["weight"]?.jsonPrimitive?.doubleOrNull

        val unit = catalogRow["unitQuantityUnit"]?.jsonPrimitive?.contentOrNull
            ?: catalogRow["unitWeightUnit"]?.jsonPrimitive?.contentOrNull
            ?: catalogRow["defaultUnitQuantityUnit"]?.jsonPrimitive?.contentOrNull
            ?: catalogRow["unit"]?.jsonPrimitive?.contentOrNull

        if (qty != null && qty.isFinite() && qty > 0.0 && !unit.isNullOrBlank()) {
            return qty to unit
        }

        return fallbackGramsPerPiece
            .takeIf { it.isFinite() && it > 0.0 }
            ?.let { it to "g" }
    }

    fun convert(
        amount: Double,
        fromUnit: String,
        toUnit: String,
        unitWeight: Double? = null,
        unitWeightUnit: String? = null,
        allowMassVolumeOneToOne: Boolean = true
    ): Double? {
        if (!amount.isFinite()) return null
        val weight = unitWeight
            ?.takeIf { it.isFinite() && it > 0.0 }
            ?.let { BigDecimal.valueOf(it) }
        return convert(
            amount = BigDecimal.valueOf(amount),
            fromUnit = fromUnit,
            toUnit = toUnit,
            unitWeight = weight,
            unitWeightUnit = unitWeightUnit,
            allowMassVolumeOneToOne = allowMassVolumeOneToOne
        )?.toDouble()
    }

    fun convert(
        amount: BigDecimal,
        fromUnit: String,
        toUnit: String,
        unitWeight: BigDecimal? = null,
        unitWeightUnit: String? = null,
        allowMassVolumeOneToOne: Boolean = true
    ): BigDecimal? {
        val src = normalizeUnit(fromUnit)
        val dst = normalizeUnit(toUnit)

        if (src.canonical.isBlank() || dst.canonical.isBlank()) return null
        if (src.canonical == dst.canonical) return amount.stripTrailingZeros()

        val isSrcMeasurable = src.family == UnitFamily.MASS || src.family == UnitFamily.VOLUME
        val isDstMeasurable = dst.family == UnitFamily.MASS || dst.family == UnitFamily.VOLUME

        if (isSrcMeasurable && isDstMeasurable) {
            if (src.family != dst.family && !allowMassVolumeOneToOne) return null
            val inBase = amount.multiply(src.factorToBase, MathContext.DECIMAL64)
            return inBase.divide(dst.factorToBase, SCALE, RoundingMode.HALF_UP)
                .stripTrailingZeros()
        }

        val validWeight = unitWeight?.takeIf { it > BigDecimal.ZERO } ?: return null
        val refUnitRaw = unitWeightUnit?.trim().orEmpty()
        if (refUnitRaw.isBlank()) return null
        val refNorm = normalizeUnit(refUnitRaw)
        val isRefMeasurable = refNorm.family == UnitFamily.MASS || refNorm.family == UnitFamily.VOLUME
        if (!isRefMeasurable) return null

        if (src.canonical == "pcs" && isDstMeasurable) {
            if (refNorm.family != dst.family && !allowMassVolumeOneToOne) return null
            val totalInRefUnit = amount.multiply(validWeight, MathContext.DECIMAL64)
            val inBase = totalInRefUnit.multiply(refNorm.factorToBase, MathContext.DECIMAL64)
            return inBase.divide(dst.factorToBase, SCALE, RoundingMode.HALF_UP)
                .stripTrailingZeros()
        }

        if (isSrcMeasurable && dst.canonical == "pcs") {
            if (refNorm.family != src.family && !allowMassVolumeOneToOne) return null
            val sourceInBase = amount.multiply(src.factorToBase, MathContext.DECIMAL64)
            val perPieceInBase = validWeight.multiply(refNorm.factorToBase, MathContext.DECIMAL64)
            if (perPieceInBase <= BigDecimal.ZERO) return null
            return sourceInBase.divide(perPieceInBase, SCALE, RoundingMode.HALF_UP)
                .stripTrailingZeros()
        }

        return null
    }

    fun convertQuantityText(
        currentQuantityText: String,
        previousUnit: String,
        targetUnit: String,
        catalogRow: JsonObject? = null,
        fallbackGramsPerPiece: Double = 0.0
    ): String? {
        val previous = canonicalUnitName(previousUnit)
        val target = canonicalUnitName(targetUnit)
        if (previous == target) return null

        val amount = currentQuantityText.trim().toDoubleOrNull()
            ?.takeIf { it.isFinite() }
            ?: return null

        val ref = resolveUnitQuantity(catalogRow, fallbackGramsPerPiece)

        val converted = convert(
            amount = amount,
            fromUnit = previous,
            toUnit = target,
            unitWeight = ref?.first,
            unitWeightUnit = ref?.second
        ) ?: return null

        return if (converted.isFinite()) formatQuantity(converted) else null
    }

    fun prepareInventorySave(
        inputQuantityText: String,
        selectedUnit: String,
        catalogRow: JsonObject? = null,
        storageUnit: String? = null,
        fallbackGramsPerPiece: Double = 0.0
    ): Pair<Double, String>? {
        val rawQty = inputQuantityText.trim().toDoubleOrNull() ?: return null
        if (!rawQty.isFinite() || rawQty <= 0.0) return null

        val selected = canonicalUnitName(selectedUnit)
        val target = storageUnit
            ?.takeIf { it.isNotBlank() }
            ?.let { canonicalUnitName(it) }
            ?: selected

        if (selected == target) return rawQty to selected

        val ref = resolveUnitQuantity(catalogRow, fallbackGramsPerPiece)

        val converted = convert(
            amount = rawQty,
            fromUnit = selected,
            toUnit = target,
            unitWeight = ref?.first,
            unitWeightUnit = ref?.second
        ) ?: return null

        if (!converted.isFinite() || converted <= 0.0) return null
        return converted to target
    }

    fun evaluateAgainstInventory(
        requiredQty: Double,
        requiredUnit: String,
        inventoryQty: Double,
        inventoryUnit: String,
        defaultUnitQuantity: Double? = null,
        defaultUnitQuantityUnit: String? = null
    ): StockEvaluation {

        val reqNorm = normalizeUnit(requiredUnit)
        val invNorm = normalizeUnit(inventoryUnit)

        fun failFallback(
            requiredInStock: Double = 0.0,
            missingInStock: Double = 0.0,
            remainingInStock: Double = inventoryQty.coerceAtLeast(0.0)
        ) = StockEvaluation(
            comparable = false,
            sufficient = false,
            requiredInReqUnit = requiredQty,
            requiredInStockUnit = requiredInStock,
            availableInReqUnit = 0.0,
            missingInReqUnit = requiredQty.coerceAtLeast(0.0),
            missingInStockUnit = missingInStock,
            remainingStockInStockUnit = remainingInStock,
            displayUnit = reqNorm.canonical,
            stockDisplayUnit = invNorm.canonical
        )

        val requiredInInventoryUnit = convert(
            amount = requiredQty,
            fromUnit = requiredUnit,
            toUnit = inventoryUnit,
            unitWeight = defaultUnitQuantity,
            unitWeightUnit = defaultUnitQuantityUnit
        )

        if (
            requiredInInventoryUnit == null ||
            !requiredInInventoryUnit.isFinite() ||
            !requiredQty.isFinite() ||
            !inventoryQty.isFinite()
        ) {
            return failFallback()
        }

        val missingInStockUnit =
            (requiredInInventoryUnit - inventoryQty).coerceAtLeast(0.0)
        val remainingInStockUnit =
            (inventoryQty - requiredInInventoryUnit).coerceAtLeast(0.0)

        val missingInRequiredUnit = convert(
            amount = missingInStockUnit,
            fromUnit = inventoryUnit,
            toUnit = requiredUnit,
            unitWeight = defaultUnitQuantity,
            unitWeightUnit = defaultUnitQuantityUnit
        ) ?: return failFallback(
            requiredInStock = requiredInInventoryUnit,
            missingInStock = missingInStockUnit,
            remainingInStock = remainingInStockUnit
        )

        val availableInRequiredUnit = convert(
            amount = inventoryQty,
            fromUnit = inventoryUnit,
            toUnit = requiredUnit,
            unitWeight = defaultUnitQuantity,
            unitWeightUnit = defaultUnitQuantityUnit
        ) ?: return failFallback(
            requiredInStock = requiredInInventoryUnit,
            missingInStock = missingInStockUnit,
            remainingInStock = remainingInStockUnit
        )

        return StockEvaluation(
            comparable = true,
            sufficient = missingInStockUnit <= EPSILON,
            requiredInReqUnit = requiredQty,
            requiredInStockUnit = requiredInInventoryUnit,
            availableInReqUnit = availableInRequiredUnit,
            missingInReqUnit = missingInRequiredUnit,
            missingInStockUnit = missingInStockUnit,
            remainingStockInStockUnit = remainingInStockUnit,
            displayUnit = reqNorm.canonical,
            stockDisplayUnit = invNorm.canonical
        )
    }

    fun deductFromInventory(
        requiredQty: Double,
        requiredUnit: String,
        inventoryQty: Double,
        inventoryUnit: String,
        unitWeight: Double? = null,
        unitWeightUnit: String? = null
    ): Double? {
        val requiredInInventoryUnit = convert(
            amount = requiredQty,
            fromUnit = requiredUnit,
            toUnit = inventoryUnit,
            unitWeight = unitWeight,
            unitWeightUnit = unitWeightUnit
        ) ?: return null

        if (inventoryQty + EPSILON < requiredInInventoryUnit) return null
        return (inventoryQty - requiredInInventoryUnit).coerceAtLeast(0.0)
    }

    /**
     * Converts [amountToUse] from [usedUnit] into [batchUnit] and computes remaining stock.
     * Returns `Pair(convertedUsedInBatchUnit, remainingInBatchUnit)` or `null` if incompatible.
     */
    fun deductWithInputUnit(
        amountToUse: Double,
        usedUnit: String,
        currentBatchQty: Double,
        batchUnit: String,
        unitWeight: Double? = null,
        unitWeightUnit: String? = null
    ): Pair<Double, Double>? {
        if (!amountToUse.isFinite() || amountToUse <= 0.0 || !currentBatchQty.isFinite()) return null
        val convertedUsed = convert(
            amount = amountToUse,
            fromUnit = usedUnit,
            toUnit = batchUnit,
            unitWeight = unitWeight,
            unitWeightUnit = unitWeightUnit
        ) ?: return null

        if (!convertedUsed.isFinite() || convertedUsed <= 0.0) return null
        if (currentBatchQty + EPSILON < convertedUsed) return null

        val remaining = (currentBatchQty - convertedUsed).coerceAtLeast(0.0)
        return convertedUsed to remaining
    }
}

fun convertQuantityTextForUi(
    currentText: String,
    fromUnit: String,
    toUnit: String,
    unitQuantity: Double? = null,
    unitQuantityUnit: String? = null
): String {
    if (fromUnit.trim().equals(toUnit.trim(), ignoreCase = true)) return currentText
    val amount = currentText.trim().toDoubleOrNull()
        ?.takeIf { it.isFinite() && it > 0.0 }
        ?: return currentText

    val converted = UnitConversionHelper.convert(
        amount = amount,
        fromUnit = fromUnit,
        toUnit = toUnit,
        unitWeight = unitQuantity,
        unitWeightUnit = unitQuantityUnit
    ) ?: return currentText

    return if (converted.isFinite()) {
        UnitConversionHelper.formatQuantity(converted)
    } else {
        currentText
    }
}

fun convertQuantityWithUnitWeight(
    currentText: String,
    fromUnit: String,
    toUnit: String,
    unitQuantity: Double?,
    unitQuantityUnit: String?,
    allowMassVolumeOneToOne: Boolean = true
): String? {
    val parsedAmount = currentText.trim()
        .replace(",", ".")
        .toBigDecimalOrNull() ?: return null

    val validWeight = unitQuantity
        ?.takeIf { it.isFinite() && it > 0.0 }
        ?.let { BigDecimal.valueOf(it) }

    val converted = UnitConversionHelper.convert(
        amount = parsedAmount,
        fromUnit = fromUnit,
        toUnit = toUnit,
        unitWeight = validWeight,
        unitWeightUnit = unitQuantityUnit,
        allowMassVolumeOneToOne = allowMassVolumeOneToOne
    ) ?: return null

    return converted
        .stripTrailingZeros()
        .toPlainString()
}
