package com.example.smartpantry.Screen.IngredientUI

import com.example.smartpantry.Screen.CommunityScreen.UnitConversionHelper
import com.example.smartpantry.Screen.CommunityScreen.cleanInput
import com.example.smartpantry.viewmodel.IngredientUserViewModel
import java.math.BigDecimal
import java.util.Locale

data class IngredientValidationOutput(
    val isValid: Boolean,
    val name: String = "",
    val quantityText: String = "",
    val quantityValue: Double? = null,
    val unit: String = "pcs",
    val description: String = "",
    val nameError: String? = null,
    val quantityError: String? = null,
    val descriptionError: String? = null
)

object CommunityAlignedIngredientValidator {
    private val threeDecimalUnits = setOf("pcs", "bag", "carton", "bunch")
    private val maxQuantity = BigDecimal("1000000")

    fun sanitizeName(raw: String): String =
        cleanInput(raw, limit = 50, maxBreaks = 0).trimStart()

    fun sanitizeDescription(raw: String): String =
        cleanInput(raw, limit = 5000, maxBreaks = 12)

    fun formatQuantity(value: Double, canonicalUnit: String): String {
        val bd = if (canonicalUnit in threeDecimalUnits) {
            BigDecimal(String.format(Locale.US, "%.3f", value))
        } else {
            BigDecimal(java.lang.Double.toString(value))
        }
        return bd.stripTrailingZeros().toPlainString()
    }

    fun validate(
        rawName: String,
        rawQuantity: String?,
        rawUnit: String,
        rawDescription: String,
        allowZero: Boolean = false
    ): IngredientValidationOutput {
        val cleanName = sanitizeName(rawName).trim()
        val cleanDescription = sanitizeDescription(rawDescription)
        val canonicalUnit = UnitConversionHelper.canonicalUnitName(rawUnit).ifBlank { "pcs" }

        val nameError = when {
            cleanName.isBlank() -> "Ingredient name is required."
            cleanName.length > 50 -> "Ingredient name must be 50 characters or fewer."
            else -> null
        }

        val descriptionError = if (cleanDescription.length > 5000) {
            "Description must be 5000 characters or fewer."
        } else {
            null
        }

        val parsedDouble = rawQuantity.orEmpty().trim().toDoubleOrNull()
        val processedDouble = if (parsedDouble != null && parsedDouble.isFinite()) {
            if (canonicalUnit in threeDecimalUnits) {
                String.format(Locale.US, "%.3f", parsedDouble).toDouble()
            } else {
                parsedDouble
            }
        } else {
            null
        }

        val quantityError = when {
            processedDouble == null -> "Enter a valid number up to 1,000,000."
            allowZero && (processedDouble < 0.0 || BigDecimal(java.lang.Double.toString(processedDouble)) > maxQuantity) ->
                "Quantity must be between 0 and 1,000,000."
            !allowZero && (processedDouble <= 0.0 || BigDecimal(java.lang.Double.toString(processedDouble)) > maxQuantity) ->
                "Quantity must be greater than 0 and up to 1,000,000."
            else -> null
        }

        val formattedQty = if (processedDouble != null && quantityError == null) {
            formatQuantity(processedDouble, canonicalUnit)
        } else {
            rawQuantity.orEmpty().trim()
        }

        return IngredientValidationOutput(
            isValid = nameError == null && quantityError == null && descriptionError == null,
            name = cleanName,
            quantityText = formattedQty,
            quantityValue = processedDouble,
            unit = canonicalUnit,
            description = cleanDescription,
            nameError = nameError,
            quantityError = quantityError,
            descriptionError = descriptionError
        )
    }
}

fun IngredientUserViewModel.addInventoryIngredientWithValidation(
    rawName: String,
    rawQuantity: String,
    rawUnit: String,
    category: String,
    location: String,
    expiredDate: Long,
    rawDescription: String,
    onValidationError: (IngredientValidationOutput) -> Unit,
    onSuccess: (String) -> Unit
) {
    val result = CommunityAlignedIngredientValidator.validate(
        rawName = rawName,
        rawQuantity = rawQuantity,
        rawUnit = rawUnit,
        rawDescription = rawDescription,
        allowZero = false
    )
    if (!result.isValid) {
        onValidationError(result)
        return
    }

    val qty = result.quantityValue ?: return
    createNewIngredient(
        name = result.name,
        category = category.ifBlank { "Other" },
        weight = qty,
        unit = result.unit,
        onError = { err ->
            onValidationError(result.copy(nameError = err))
        },
        callback = { createdIngredient ->
            val newId = createdIngredient.ingredientId
            if (newId != null && newId > 0L) {
                addOrMergeInventoryBatch(
                    ingredientId = newId,
                    quantity = qty,
                    unit = result.unit,
                    location = location.ifBlank { "Pantry" },
                    expiredDate = expiredDate,
                    onResult = { msg, _ -> onSuccess(msg) }
                )
            } else {
                onSuccess("Created \"${result.name}\" in catalogue.")
            }
        }
    )
}