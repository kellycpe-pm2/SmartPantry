package com.example.smartpantry.Screen.CommunityScreen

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
        // Mass -> base = grams ("g")
        "g" to NormalizedUnit("g", UnitFamily.MASS, BigDecimal.ONE),
        "gram" to NormalizedUnit("g", UnitFamily.MASS, BigDecimal.ONE),
        "grams" to NormalizedUnit("g", UnitFamily.MASS, BigDecimal.ONE),
        "kg" to NormalizedUnit("kg", UnitFamily.MASS, BigDecimal("1000")),
        "kilogram" to NormalizedUnit("kg", UnitFamily.MASS, BigDecimal("1000")),
        "kilograms" to NormalizedUnit("kg", UnitFamily.MASS, BigDecimal("1000")),

        // Volume -> base = milliliters ("ml")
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

        // Discrete count / packaging units
        "pcs" to NormalizedUnit("pcs", UnitFamily.COUNT, BigDecimal.ONE),
        "pc" to NormalizedUnit("pcs", UnitFamily.COUNT, BigDecimal.ONE),
        "piece" to NormalizedUnit("pcs", UnitFamily.COUNT, BigDecimal.ONE),
        "pieces" to NormalizedUnit("pcs", UnitFamily.COUNT, BigDecimal.ONE),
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
        val cleaned = rawUnit.trim().lowercase()
            .replace(".", "")
            .replace(Regex("\\s+"), " ")
        return aliasMap[cleaned] ?: NormalizedUnit(
            canonical = cleaned.ifBlank { "pcs" },
            family = UnitFamily.OTHER,
            factorToBase = BigDecimal.ONE
        )
    }

    fun canonicalUnitName(rawUnit: String): String = normalizeUnit(rawUnit).canonical

    fun convert(
        amount: Double,
        fromUnit: String,
        toUnit: String,
        unitWeight: Double? = null,
        unitWeightUnit: String? = null
    ): Double? {
        if (!amount.isFinite()) return null
        val weightBd = unitWeight?.takeIf { it.isFinite() && it > 0.0 }?.let { BigDecimal.valueOf(it) }
        return convert(
            amount = BigDecimal.valueOf(amount),
            fromUnit = fromUnit,
            toUnit = toUnit,
            unitWeight = weightBd,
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
        if (src.canonical == dst.canonical) return amount.stripTrailingZeros()

        // 1. Same family conversions (MASS <-> MASS, VOLUME <-> VOLUME)
        if (src.family == dst.family && (src.family == UnitFamily.MASS || src.family == UnitFamily.VOLUME)) {
            val inBase = amount.multiply(src.factorToBase, MathContext.DECIMAL64)
            return inBase.divide(dst.factorToBase, 6, RoundingMode.HALF_UP).stripTrailingZeros()
        }

        // 2. COUNT / OTHER <-> COUNT / OTHER
        if (src.family == UnitFamily.COUNT && dst.family == UnitFamily.COUNT) {
            return amount.stripTrailingZeros()
        }

        // 3. Cross-family via unitWeight + unitWeightUnit (e.g., 1 pcs = 130 g)
        val validWeight = unitWeight?.takeIf { it > BigDecimal.ZERO }
        val refUnitRaw = unitWeightUnit?.trim().orEmpty()
        if (validWeight != null && refUnitRaw.isNotBlank()) {
            val refNorm = normalizeUnit(refUnitRaw)

            // From COUNT/OTHER -> MASS/VOLUME
            if ((src.family == UnitFamily.COUNT || src.family == UnitFamily.OTHER) &&
                (dst.family == UnitFamily.MASS || dst.family == UnitFamily.VOLUME)
            ) {
                val totalInRefUnit = amount.multiply(validWeight, MathContext.DECIMAL64)
                if (refNorm.family == dst.family) {
                    val inBase = totalInRefUnit.multiply(refNorm.factorToBase, MathContext.DECIMAL64)
                    return inBase.divide(dst.factorToBase, 6, RoundingMode.HALF_UP).stripTrailingZeros()
                }
            }

            // From MASS/VOLUME -> COUNT/OTHER
            if ((src.family == UnitFamily.MASS || src.family == UnitFamily.VOLUME) &&
                (dst.family == UnitFamily.COUNT || dst.family == UnitFamily.OTHER)
            ) {
                if (refNorm.family == src.family) {
                    val srcInBase = amount.multiply(src.factorToBase, MathContext.DECIMAL64)
                    val perUnitInBase = validWeight.multiply(refNorm.factorToBase, MathContext.DECIMAL64)
                    if (perUnitInBase > BigDecimal.ZERO) {
                        return srcInBase.divide(perUnitInBase, 6, RoundingMode.HALF_UP).stripTrailingZeros()
                    }
                }
            }

            // From COUNT/OTHER -> another COUNT/OTHER or OTHER via refUnit
            if (src.canonical == refNorm.canonical && (dst.family == UnitFamily.COUNT || dst.family == UnitFamily.OTHER)) {
                return amount.divide(validWeight, 6, RoundingMode.HALF_UP).stripTrailingZeros()
            }
            if (dst.canonical == refNorm.canonical && (src.family == UnitFamily.COUNT || src.family == UnitFamily.OTHER)) {
                return amount.multiply(validWeight, MathContext.DECIMAL64).stripTrailingZeros()
            }
        }

        return null
    }

    /**
     * Converts a recipe ingredient requirement into the inventory/pantry unit,
     * checks availability in stock unit, and returns remaining/missing values.
     */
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
        val defQty = defaultUnitQuantity?.takeIf { it > 0.0 } ?: 1.0

        // 1. Direct or unit-weight-bridged conversion: requiredUnit -> inventoryUnit
        val requiredInInvUnit = convert(
            amount = requiredQty,
            fromUnit = requiredUnit,
            toUnit = inventoryUnit,
            unitWeight = defaultUnitQuantity,
            unitWeightUnit = defaultUnitQuantityUnit
        )
        if (requiredInInvUnit != null) {
            val missingInInvUnit = (requiredInInvUnit - inventoryQty).coerceAtLeast(0.0)
            val remainingInInvUnit = (inventoryQty - requiredInInvUnit).coerceAtLeast(0.0)
            val missingInReqUnit = convert(
                amount = missingInInvUnit,
                fromUnit = inventoryUnit,
                toUnit = requiredUnit,
                unitWeight = defaultUnitQuantity,
                unitWeightUnit = defaultUnitQuantityUnit
            ) ?: missingInInvUnit
            val availableInReqUnit = convert(
                amount = inventoryQty,
                fromUnit = inventoryUnit,
                toUnit = requiredUnit,
                unitWeight = defaultUnitQuantity,
                unitWeightUnit = defaultUnitQuantityUnit
            ) ?: inventoryQty

            return StockEvaluation(
                comparable = true,
                sufficient = missingInInvUnit <= 1e-6,
                requiredInReqUnit = requiredQty,
                requiredInStockUnit = requiredInInvUnit,
                availableInReqUnit = availableInReqUnit,
                missingInReqUnit = missingInReqUnit,
                missingInStockUnit = missingInInvUnit,
                remainingStockInStockUnit = remainingInInvUnit,
                displayUnit = reqNorm.canonical,
                stockDisplayUnit = invNorm.canonical
            )
        }

        // 2. Count family fallback
        if (reqNorm.family == UnitFamily.COUNT && invNorm.family == UnitFamily.COUNT) {
            val effectiveStockItems = inventoryQty * defQty
            val missingItems = (requiredQty - effectiveStockItems).coerceAtLeast(0.0)
            val remainingItems = (effectiveStockItems - requiredQty).coerceAtLeast(0.0)
            return StockEvaluation(
                comparable = true,
                sufficient = missingItems <= 1e-6,
                requiredInReqUnit = requiredQty,
                requiredInStockUnit = requiredQty / defQty,
                availableInReqUnit = effectiveStockItems,
                missingInReqUnit = missingItems,
                missingInStockUnit = missingItems / defQty,
                remainingStockInStockUnit = remainingItems / defQty,
                displayUnit = reqNorm.canonical,
                stockDisplayUnit = invNorm.canonical
            )
        }

        return StockEvaluation(
            comparable = false,
            sufficient = false,
            requiredInReqUnit = requiredQty,
            requiredInStockUnit = requiredQty,
            availableInReqUnit = 0.0,
            missingInReqUnit = requiredQty,
            missingInStockUnit = requiredQty,
            remainingStockInStockUnit = inventoryQty,
            displayUnit = reqNorm.canonical,
            stockDisplayUnit = invNorm.canonical
        )
    }

    /**
     * Converts recipe requirement into inventory unit and subtracts it from inventory stock.
     * Returns null if units are incompatible or stock is insufficient.
     */
    fun deductFromInventory(
        requiredQty: Double,
        requiredUnit: String,
        inventoryQty: Double,
        inventoryUnit: String,
        unitWeight: Double? = null,
        unitWeightUnit: String? = null
    ): Double? {
        val requiredInInvUnit = convert(
            amount = requiredQty,
            fromUnit = requiredUnit,
            toUnit = inventoryUnit,
            unitWeight = unitWeight,
            unitWeightUnit = unitWeightUnit
        ) ?: return null
        if (inventoryQty + 1e-6 < requiredInInvUnit) return null
        return (inventoryQty - requiredInInvUnit).coerceAtLeast(0.0)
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