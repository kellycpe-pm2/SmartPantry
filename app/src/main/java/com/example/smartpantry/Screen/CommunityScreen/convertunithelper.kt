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

        // Discrete count units
        "pcs" to NormalizedUnit("pcs", UnitFamily.COUNT, BigDecimal.ONE),
        "pc" to NormalizedUnit("pcs", UnitFamily.COUNT, BigDecimal.ONE),
        "piece" to NormalizedUnit("pcs", UnitFamily.COUNT, BigDecimal.ONE),
        "pieces" to NormalizedUnit("pcs", UnitFamily.COUNT, BigDecimal.ONE),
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

    fun convert(amount: Double, fromUnit: String, toUnit: String): Double? {
        if (!amount.isFinite()) return null
        return convert(BigDecimal.valueOf(amount), fromUnit, toUnit)?.toDouble()
    }

    fun convert(amount: BigDecimal, fromUnit: String, toUnit: String): BigDecimal? {
        val src = normalizeUnit(fromUnit)
        val dst = normalizeUnit(toUnit)
        if (src.canonical == dst.canonical) return amount.stripTrailingZeros()

        return when {
            src.family == UnitFamily.MASS && dst.family == UnitFamily.MASS -> {
                val inBase = amount.multiply(src.factorToBase, MathContext.DECIMAL64)
                inBase.divide(dst.factorToBase, 6, RoundingMode.HALF_UP).stripTrailingZeros()
            }
            src.family == UnitFamily.VOLUME && dst.family == UnitFamily.VOLUME -> {
                val inBase = amount.multiply(src.factorToBase, MathContext.DECIMAL64)
                inBase.divide(dst.factorToBase, 6, RoundingMode.HALF_UP).stripTrailingZeros()
            }
            else -> null
        }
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
        defaultUnitQuantity: Double? = null
    ): StockEvaluation {
        val reqNorm = normalizeUnit(requiredUnit)
        val invNorm = normalizeUnit(inventoryUnit)
        val defQty = defaultUnitQuantity?.takeIf { it > 0.0 } ?: 1.0

        // 1. Convert recipe quantity -> inventory unit (e.g., 200 g -> 0.2 kg)
        val requiredInInvUnit = convert(requiredQty, requiredUnit, inventoryUnit)
        if (requiredInInvUnit != null) {
            val missingInInvUnit = (requiredInInvUnit - inventoryQty).coerceAtLeast(0.0)
            val remainingInInvUnit = (inventoryQty - requiredInInvUnit).coerceAtLeast(0.0)
            val missingInReqUnit = convert(missingInInvUnit, inventoryUnit, requiredUnit) ?: missingInInvUnit
            return StockEvaluation(
                comparable = true,
                sufficient = missingInInvUnit <= 1e-6,
                requiredInReqUnit = requiredQty,
                requiredInStockUnit = requiredInInvUnit,
                availableInReqUnit = convert(inventoryQty, inventoryUnit, requiredUnit) ?: inventoryQty,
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
        inventoryUnit: String
    ): Double? {
        val requiredInInvUnit = convert(requiredQty, requiredUnit, inventoryUnit) ?: return null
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