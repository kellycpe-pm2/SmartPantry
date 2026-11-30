
package com.example.smartpantry.Screen.CommunityScreen

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

enum class UnitFamily {
    MASS, VOLUME, COUNT, OTHER
}

data class NormalizedUnit(
    val canonical: String,
    val family: UnitFamily,
    val factorToBase: BigDecimal
)

object UnitConversionHelper {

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

        // Packaging units: never assume these are individual pieces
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
        return BigDecimal.valueOf(value)
            .stripTrailingZeros()
            .toPlainString()
    }

    /**
     * Reads the reference quantity and unit from the master ingredient.
     *
     * Example:
     * weight = 130
     * unit = "g"
     *
     * Means 1 pcs = 130 g when converting individual pieces.
     */
    fun resolveUnitQuantity(
        catalogRow: JsonObject?,
        fromUnit: String,
        toUnit: String,
        fallbackGramsPerPiece: Double = 0.0
    ): Pair<Double?, String?> {

        val qty = catalogRow?.get("unitQuantity")
            ?.jsonPrimitive?.doubleOrNull
            ?: catalogRow?.get("unitWeight")
                ?.jsonPrimitive?.doubleOrNull
            ?: catalogRow?.get("defaultUnitQuantity")
                ?.jsonPrimitive?.doubleOrNull
            ?: catalogRow?.get("weight")
                ?.jsonPrimitive?.doubleOrNull
            ?: fallbackGramsPerPiece.takeIf {
                it.isFinite() && it > 0.0
            }

        val unit = catalogRow?.get("unitQuantityUnit")
            ?.jsonPrimitive?.contentOrNull
            ?: catalogRow?.get("unitWeightUnit")
                ?.jsonPrimitive?.contentOrNull
            ?: catalogRow?.get("defaultUnitQuantityUnit")
                ?.jsonPrimitive?.contentOrNull
            ?: catalogRow?.get("unit")
                ?.jsonPrimitive?.contentOrNull

        return qty to unit
    }

    fun convert(
        amount: Double,
        fromUnit: String,
        toUnit: String,
        unitWeight: Double? = null,
        unitWeightUnit: String? = null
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
            unitWeightUnit = unitWeightUnit
        )?.toDouble()
    }

    fun convert(
        amount: BigDecimal,
        fromUnit: String,
        toUnit: String,
        unitWeight: BigDecimal? = null,
        unitWeightUnit: String? = null
    ): BigDecimal? {

        val src = normalizeUnit(fromUnit)
        val dst = normalizeUnit(toUnit)

        if (src.canonical.isBlank() || dst.canonical.isBlank()) {
            return null
        }

        // Same exact unit, including pack -> pack or pcs -> pcs.
        if (src.canonical == dst.canonical) {
            return amount.stripTrailingZeros()
        }

        // MASS -> MASS or VOLUME -> VOLUME
        if (
            src.family == dst.family &&
            (src.family == UnitFamily.MASS ||
                    src.family == UnitFamily.VOLUME)
        ) {
            val inBase = amount.multiply(
                src.factorToBase,
                MathContext.DECIMAL64
            )

            return inBase.divide(
                dst.factorToBase,
                6,
                RoundingMode.HALF_UP
            ).stripTrailingZeros()
        }

        val validWeight = unitWeight?.takeIf {
            it > BigDecimal.ZERO
        } ?: return null

        val refUnitRaw = unitWeightUnit?.trim().orEmpty()
        if (refUnitRaw.isBlank()) return null

        val refNorm = normalizeUnit(refUnitRaw)

        // Only individual pieces can use the ingredient reference weight.
        // pack, bag, carton and bunch are deliberately excluded.

        // pcs -> MASS / VOLUME
        if (
            src.canonical == "pcs" &&
            (dst.family == UnitFamily.MASS ||
                    dst.family == UnitFamily.VOLUME)
        ) {
            if (refNorm.family != dst.family) return null

            val totalInReferenceUnit = amount.multiply(
                validWeight,
                MathContext.DECIMAL64
            )

            val inBase = totalInReferenceUnit.multiply(
                refNorm.factorToBase,
                MathContext.DECIMAL64
            )

            return inBase.divide(
                dst.factorToBase,
                6,
                RoundingMode.HALF_UP
            ).stripTrailingZeros()
        }

        // MASS / VOLUME -> pcs
        if (
            (src.family == UnitFamily.MASS ||
                    src.family == UnitFamily.VOLUME) &&
            dst.canonical == "pcs"
        ) {
            if (refNorm.family != src.family) return null

            val sourceInBase = amount.multiply(
                src.factorToBase,
                MathContext.DECIMAL64
            )

            val perPieceInBase = validWeight.multiply(
                refNorm.factorToBase,
                MathContext.DECIMAL64
            )

            if (perPieceInBase <= BigDecimal.ZERO) return null

            return sourceInBase.divide(
                perPieceInBase,
                6,
                RoundingMode.HALF_UP
            ).stripTrailingZeros()
        }

        // No conversion for incompatible or unknown units.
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

        val (weight, weightUnit) = resolveUnitQuantity(
            catalogRow = catalogRow,
            fromUnit = previous,
            toUnit = target,
            fallbackGramsPerPiece = fallbackGramsPerPiece
        )

        val converted = convert(
            amount = amount,
            fromUnit = previous,
            toUnit = target,
            unitWeight = weight,
            unitWeightUnit = weightUnit
        ) ?: return null

        return if (converted.isFinite()) {
            formatQuantity(converted)
        } else {
            null
        }
    }

    fun prepareInventorySave(
        inputQuantityText: String,
        selectedUnit: String,
        catalogRow: JsonObject? = null,
        storageUnit: String? = null,
        fallbackGramsPerPiece: Double = 0.0
    ): Pair<Double, String>? {

        val rawQty = inputQuantityText.trim().toDoubleOrNull()
            ?: return null

        if (!rawQty.isFinite() || rawQty <= 0.0) return null

        val selected = canonicalUnitName(selectedUnit)

        val target = storageUnit
            ?.takeIf { it.isNotBlank() }
            ?.let { canonicalUnitName(it) }
            ?: selected

        if (selected == target) {
            return rawQty to selected
        }

        val (weight, weightUnit) = resolveUnitQuantity(
            catalogRow = catalogRow,
            fromUnit = selected,
            toUnit = target,
            fallbackGramsPerPiece = fallbackGramsPerPiece
        )

        val converted = convert(
            amount = rawQty,
            fromUnit = selected,
            toUnit = target,
            unitWeight = weight,
            unitWeightUnit = weightUnit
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
            return StockEvaluation(
                comparable = false,
                sufficient = false,
                requiredInReqUnit = requiredQty,
                requiredInStockUnit = 0.0,
                availableInReqUnit = 0.0,
                missingInReqUnit = requiredQty.coerceAtLeast(0.0),
                missingInStockUnit = 0.0,
                remainingStockInStockUnit = inventoryQty.coerceAtLeast(0.0),
                displayUnit = reqNorm.canonical,
                stockDisplayUnit = invNorm.canonical
            )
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
        ) ?: return StockEvaluation(
            comparable = false,
            sufficient = false,
            requiredInReqUnit = requiredQty,
            requiredInStockUnit = requiredInInventoryUnit,
            availableInReqUnit = 0.0,
            missingInReqUnit = requiredQty.coerceAtLeast(0.0),
            missingInStockUnit = missingInStockUnit,
            remainingStockInStockUnit = remainingInStockUnit,
            displayUnit = reqNorm.canonical,
            stockDisplayUnit = invNorm.canonical
        )

        val availableInRequiredUnit = convert(
            amount = inventoryQty,
            fromUnit = inventoryUnit,
            toUnit = requiredUnit,
            unitWeight = defaultUnitQuantity,
            unitWeightUnit = defaultUnitQuantityUnit
        ) ?: return StockEvaluation(
            comparable = false,
            sufficient = false,
            requiredInReqUnit = requiredQty,
            requiredInStockUnit = requiredInInventoryUnit,
            availableInReqUnit = 0.0,
            missingInReqUnit = requiredQty.coerceAtLeast(0.0),
            missingInStockUnit = missingInStockUnit,
            remainingStockInStockUnit = remainingInStockUnit,
            displayUnit = reqNorm.canonical,
            stockDisplayUnit = invNorm.canonical
        )

        return StockEvaluation(
            comparable = true,
            sufficient = missingInStockUnit <= 1e-6,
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

        if (inventoryQty + 1e-6 < requiredInInventoryUnit) return null

        return (inventoryQty - requiredInInventoryUnit).coerceAtLeast(0.0)
    }
}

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