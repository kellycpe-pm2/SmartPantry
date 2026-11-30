package com.example.smartpantry.Screen.RecipeUI

import android.graphics.*
import android.graphics.pdf.PdfDocument
import com.example.smartpantry.Screen.CommunityScreen.cleanDisplay
import com.example.smartpantry.model.Ingredient
import com.example.smartpantry.model.IngredientUser
import com.example.smartpantry.model.Recipe
import com.example.smartpantry.viewmodel.RecipeDetailIngredient
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class IngredientExportBatchInfo(
    val location: String,
    val quantity: Double,
    val unit: String,
    val expiryMillis: Long = 0L,
    val isAvailable: Boolean = true
)

/** Creates a shareable recipe poster locally; no network/image-generation service is required. */
internal fun buildRecipeShareImage(
    recipe: Recipe,
    ingredients: List<RecipeDetailIngredient>,
    steps: List<String> = emptyList()
): Bitmap {
    val width = 1080
    val height = 1440
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val background = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(241, 250, 248) }
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), background)

    val dark = Color.rgb(30, 65, 61)
    val muted = Color.rgb(91, 116, 111)
    val green = Color.rgb(61, 139, 111)
    val white = Color.WHITE
    val panel = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = white }
    val header = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(211, 239, 231) }
    canvas.drawRoundRect(RectF(42f, 42f, 1038f, 1398f), 42f, 42f, panel)
    canvas.drawRoundRect(RectF(42f, 42f, 1038f, 360f), 42f, 42f, header)

    fun textPaint(size: Float, color: Int, bold: Boolean = false) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        typeface = if (bold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
    }
    val brandPaint = textPaint(32f, green, true)
    val titlePaint = textPaint(54f, dark, true)
    val subtitlePaint = textPaint(26f, muted)
    val headingPaint = textPaint(32f, dark, true)
    val itemPaint = textPaint(26f, dark)
    val statusPaint = textPaint(22f, green, true)
    val missingPaint = textPaint(22f, Color.rgb(183, 73, 65), true)

    canvas.drawText("SMARTPANTRY  •  RECIPE CARD", 88f, 106f, brandPaint)
    val titleLines = wrapCanvasText(recipe.recipeName, titlePaint, 900f).take(2)
    var y = 192f
    titleLines.forEach {
        canvas.drawText(it, 88f, y, titlePaint)
        y += 62f
    }
    val category = buildString {
        append(recipe.recipeCategory?.takeIf { it.isNotBlank() } ?: "Recipe")
        if (recipe.isVegan == true) append("   •   Vegan")
    }
    canvas.drawText(category.take(60), 90f, 326f, subtitlePaint)

    var currentY = 420f
    recipe.description?.takeIf { it.isNotBlank() }?.let { desc ->
        canvas.drawText("DESCRIPTION", 88f, currentY, headingPaint)
        currentY += 42f
        wrapCanvasText(desc, subtitlePaint, 896f).take(2).forEach { line ->
            canvas.drawText(line, 92f, currentY, subtitlePaint)
            currentY += 36f
        }
        currentY += 12f
    }

    canvas.drawText("INGREDIENTS NEEDED", 88f, currentY, headingPaint)
    currentY += 44f
    val maxIngredientY = if (steps.isNotEmpty()) 940f else 1170f
    val shownIngredients = ingredients.take(5)
    for (ingredient in shownIngredients) {
        if (currentY > maxIngredientY) break
        val isAvailable = ingredient.isAvailable
        val line = "${ingredient.ingredientName}: ${ingredient.requiredQuantity} ${ingredient.requiredUnit}".trim()
        wrapCanvasText(line, itemPaint, 710f).take(1).forEach {
            canvas.drawText(it, 92f, currentY, itemPaint)
        }
        val status = if (isAvailable) "AVAILABLE" else "MISSING"
        canvas.drawText(status, 790f, currentY, if (isAvailable) statusPaint else missingPaint)
        currentY += 40f
    }
    if (ingredients.size > shownIngredients.size && currentY <= maxIngredientY) {
        canvas.drawText("+ ${ingredients.size - shownIngredients.size} more ingredients", 92f, currentY, subtitlePaint)
        currentY += 42f
    }

    val resolvedSteps = steps.map { it.trim() }.filter { it.isNotEmpty() }
    if (resolvedSteps.isNotEmpty() && currentY < 1180f) {
        currentY += 10f
        canvas.drawText("COOKING STEPS", 88f, currentY, headingPaint)
        currentY += 44f
        resolvedSteps.take(3).forEachIndexed { idx, stepText ->
            if (currentY > 1220f) return@forEachIndexed
            val stepLine = "${idx + 1}. $stepText"
            wrapCanvasText(stepLine, itemPaint, 896f).take(2).forEach { wrapped ->
                if (currentY <= 1225f) {
                    canvas.drawText(wrapped, 92f, currentY, itemPaint)
                    currentY += 36f
                }
            }
            currentY += 6f
        }
    }

    val available = ingredients.count { it.isAvailable }
    val summary = if (steps.isNotEmpty()) {
        "$available/${ingredients.size} ingredients ready • ${resolvedSteps.size} cooking steps"
    } else {
        "$available / ${ingredients.size} ingredients available"
    }
    canvas.drawRoundRect(RectF(82f, 1270f, 998f, 1345f), 24f, 24f, header)
    canvas.drawText(summary, 112f, 1318f, headingPaint)
    canvas.drawText("Made with SmartPantry", 88f, 1375f, textPaint(22f, muted))
    return bitmap
}

internal fun buildIngredientShareImage(
    ingredient: Ingredient,
    batches: List<IngredientUser>,
    shelfLifeLabel: String?,
    totalStockText: String
): Bitmap {
    val width = 1080
    val height = 1440
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val background = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(241, 250, 248) }
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), background)

    val dark = Color.rgb(30, 65, 61)
    val muted = Color.rgb(91, 116, 111)
    val green = Color.rgb(61, 139, 111)
    val panel = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    val header = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(211, 239, 231) }
    canvas.drawRoundRect(RectF(42f, 42f, 1038f, 1398f), 42f, 42f, panel)
    canvas.drawRoundRect(RectF(42f, 42f, 1038f, 360f), 42f, 42f, header)

    fun textPaint(size: Float, color: Int, bold: Boolean = false) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        typeface = if (bold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
    }

    val brandPaint = textPaint(32f, green, true)
    val titlePaint = textPaint(54f, dark, true)
    val subtitlePaint = textPaint(26f, muted)
    val headingPaint = textPaint(32f, dark, true)
    val itemPaint = textPaint(26f, dark)
    val chipPaint = textPaint(23f, green, true)

    val categoryLabel = ingredient.category?.takeIf { it.isNotBlank() } ?: "Uncategorized"
    val primaryUnit = batches.firstOrNull()?.quantityUnit.orEmpty().ifBlank { ingredient.unit.orEmpty().ifBlank { "pcs" } }
    val dateFmt = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())

    canvas.drawText("SMARTPANTRY  •  INGREDIENT & BATCH INFO", 88f, 106f, brandPaint)
    val titleLines = wrapCanvasText(ingredient.ingredientName, titlePaint, 900f).take(2)
    var y = 192f
    titleLines.forEach {
        canvas.drawText(it, 88f, y, titlePaint)
        y += 62f
    }
    val metaLine = buildString {
        append("Category: $categoryLabel")
        if (!shelfLifeLabel.isNullOrBlank()) append("   •   Shelf life: $shelfLifeLabel")
    }
    canvas.drawText(metaLine.take(64), 90f, 326f, subtitlePaint)

    var currentY = 420f
    canvas.drawText("INGREDIENT INFORMATION", 88f, currentY, headingPaint)
    currentY += 44f
    val infoSummary = buildString {
        append("Default unit: ${ingredient.unit.orEmpty().ifBlank { primaryUnit }}.")
        if (!shelfLifeLabel.isNullOrBlank()) append(" Recommended shelf life: $shelfLifeLabel.")
        ingredient.description?.takeIf { it.isNotBlank() }?.let { append(" $it") }
    }
    wrapCanvasText(infoSummary, itemPaint, 896f).take(5).forEach { line ->
        canvas.drawText(line, 92f, currentY, itemPaint)
        currentY += 38f
    }

    currentY += 18f
    canvas.drawText("PANTRY BATCHES & LOCATIONS", 88f, currentY, headingPaint)
    currentY += 46f

    if (batches.isEmpty()) {
        canvas.drawText("No active batches currently in pantry ($totalStockText $primaryUnit).", 92f, currentY, subtitlePaint)
        currentY += 44f
    } else {
        batches.take(6).forEachIndexed { index, batch ->
            if (currentY > 1180f) return@forEachIndexed
            val loc = batch.locationStorage.orEmpty().ifBlank { "Pantry" }
            val qtyStr = batch.quantity?.let { q ->
                if (q % 1.0 == 0.0) q.toInt().toString() else String.format(Locale.getDefault(), "%.2f", q).trimEnd('0').trimEnd('.')
            } ?: "0"
            val unitStr = batch.quantityUnit.orEmpty().ifBlank { primaryUnit }
            val expStr = if (batch.expiredDate > 0L) "Exp ${dateFmt.format(Date(batch.expiredDate))}" else "No expiry set"

            canvas.drawText("#${index + 1} $loc — $qtyStr $unitStr", 92f, currentY, itemPaint)
            canvas.drawText(expStr, 740f, currentY, chipPaint)
            currentY += 44f
        }
        if (batches.size > 6) {
            canvas.drawText("+ ${batches.size - 6} more batches in pantry", 92f, minOf(currentY, 1215f), subtitlePaint)
        }
    }

    val summary = "Total Stock: $totalStockText $primaryUnit  •  ${batches.size} ${if (batches.size == 1) "Batch" else "Batches"}"
    canvas.drawRoundRect(RectF(82f, 1270f, 998f, 1345f), 24f, 24f, header)
    canvas.drawText(summary, 112f, 1318f, headingPaint)
    canvas.drawText("Made with SmartPantry", 88f, 1375f, textPaint(22f, muted))
    return bitmap
}

private fun wrapCanvasText(text: String, paint: Paint, maxWidth: Float): List<String> {
    val lines = mutableListOf<String>()
    for (paragraph in cleanDisplay(text).split('\n')) {
        if (paragraph.isEmpty()) {
            lines += ""
            continue
        }
        var line = ""
        for (character in paragraph) {
            if (line.isNotEmpty() && paint.measureText(line + character) > maxWidth) {
                lines += line
                line = ""
            }
            line += character
        }
        if (line.isNotEmpty()) lines += line
    }
    return lines.ifEmpty { listOf("") }
}

internal fun buildRecipePdf(
    recipe: Recipe,
    ingredients: List<RecipeDetailIngredient>,
    steps: List<String> = emptyList()
): ByteArray {
    val pdf = PdfDocument()
    val pageWidth = 595
    val pageHeight = 842
    val margin = 42f
    val titlePaint = Paint().apply { textSize = 22f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); isAntiAlias = true }
    val headingPaint = Paint().apply { textSize = 14f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); isAntiAlias = true }
    val bodyPaint = Paint().apply { textSize = 11f; isAntiAlias = true }
    val mutedPaint = Paint().apply { textSize = 9f; color = Color.DKGRAY; isAntiAlias = true }

    val lines = mutableListOf<Pair<String, Paint>>()
    lines += recipe.recipeName to titlePaint
    lines += (recipe.recipeCategory ?: "Recipe") to mutedPaint
    if (recipe.isVegan == true) lines += "Vegan" to mutedPaint
    lines += "" to bodyPaint

    recipe.description?.takeIf { it.isNotBlank() }?.let {
        lines += "DESCRIPTION" to headingPaint
        lines += it to bodyPaint
        lines += "" to bodyPaint
    }

    lines += "INGREDIENTS NEEDED" to headingPaint
    ingredients.forEach {
        val status = if (it.isAvailable) "Available" else "Missing / insufficient"
        lines += "• ${it.ingredientName} — ${it.requiredQuantity} ${it.requiredUnit} ($status)" to bodyPaint
        lines += "  Pantry: ${it.availableQuantity} ${it.availableUnit}" to mutedPaint
        it.description?.takeIf(String::isNotBlank)?.let { desc -> lines += "  $desc" to mutedPaint }
    }
    lines += "" to bodyPaint

    val resolvedSteps = steps.map { it.trim() }.filter { it.isNotEmpty() }
    if (resolvedSteps.isNotEmpty()) {
        lines += "COOKING STEPS" to headingPaint
        resolvedSteps.forEachIndexed { idx, step ->
            lines += "${idx + 1}. $step" to bodyPaint
        }
        lines += "" to bodyPaint
    }

    lines += "Created with SmartPantry" to mutedPaint

    var pageNumber = 1
    var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
    var canvas = page.canvas
    var y = 58f
    canvas.drawText("SmartPantry", margin, 30f, mutedPaint)
    for ((rawLine, paint) in lines) {
        for (line in wrapCanvasText(rawLine, paint, pageWidth - margin * 2)) {
            if (y > pageHeight - 55f) {
                pdf.finishPage(page)
                pageNumber++
                page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
                canvas = page.canvas
                y = 58f
                canvas.drawText("SmartPantry", margin, 30f, mutedPaint)
            }
            if (line.isNotEmpty()) canvas.drawText(line, margin, y, paint)
            y += if (paint === titlePaint) 34f else if (paint === headingPaint) 24f else 18f
        }
    }
    pdf.finishPage(page)
    val output = ByteArrayOutputStream()
    pdf.writeTo(output)
    pdf.close()
    return output.toByteArray()
}

internal fun buildIngredientPdf(
    ingredient: Ingredient,
    batches: List<IngredientUser>,
    shelfLifeLabel: String?,
    totalStockText: String
): ByteArray {
    val pdf = PdfDocument()
    val pageWidth = 595
    val pageHeight = 842
    val margin = 42f
    val titlePaint = Paint().apply { textSize = 22f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); isAntiAlias = true }
    val headingPaint = Paint().apply { textSize = 14f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); isAntiAlias = true }
    val bodyPaint = Paint().apply { textSize = 11f; isAntiAlias = true }
    val mutedPaint = Paint().apply { textSize = 9f; color = Color.DKGRAY; isAntiAlias = true }
    val dateFmt = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
    val primaryUnit = batches.firstOrNull()?.quantityUnit.orEmpty().ifBlank { ingredient.unit.orEmpty().ifBlank { "pcs" } }

    val lines = mutableListOf<Pair<String, Paint>>()
    lines += ingredient.ingredientName to titlePaint
    lines += "Category: ${ingredient.category?.takeIf { it.isNotBlank() } ?: "Uncategorized"}" to mutedPaint
    if (!shelfLifeLabel.isNullOrBlank()) {
        lines += "Recommended shelf life: $shelfLifeLabel" to mutedPaint
    }
    lines += "Total stock: $totalStockText $primaryUnit" to mutedPaint
    lines += "" to bodyPaint

    lines += "INGREDIENT INFORMATION" to headingPaint
    lines += "Default unit: ${ingredient.unit.orEmpty().ifBlank { primaryUnit }}" to bodyPaint
    ingredient.description?.takeIf { it.isNotBlank() }?.let { desc ->
        lines += desc to bodyPaint
    }
    lines += "" to bodyPaint

    lines += "PANTRY BATCHES" to headingPaint
    if (batches.isEmpty()) {
        lines += "No active batches currently stored." to mutedPaint
    } else {
        batches.forEachIndexed { index, batch ->
            val loc = batch.locationStorage.orEmpty().ifBlank { "Pantry" }
            val qtyStr = batch.quantity?.let { q ->
                if (q % 1.0 == 0.0) q.toInt().toString() else String.format(Locale.getDefault(), "%.2f", q).trimEnd('0').trimEnd('.')
            } ?: "0"
            val unitStr = batch.quantityUnit.orEmpty().ifBlank { primaryUnit }
            val expStr = if (batch.expiredDate > 0L) "Expires ${dateFmt.format(Date(batch.expiredDate))}" else "No expiry date"
            lines += "Batch ${index + 1} — $loc: $qtyStr $unitStr ($expStr)" to bodyPaint
        }
    }
    lines += "" to bodyPaint
    lines += "Created with SmartPantry" to mutedPaint

    var pageNumber = 1
    var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
    var canvas = page.canvas
    var y = 58f
    canvas.drawText("SmartPantry", margin, 30f, mutedPaint)
    for ((rawLine, paint) in lines) {
        for (line in wrapCanvasText(rawLine, paint, pageWidth - margin * 2)) {
            if (y > pageHeight - 55f) {
                pdf.finishPage(page)
                pageNumber++
                page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
                canvas = page.canvas
                y = 58f
                canvas.drawText("SmartPantry", margin, 30f, mutedPaint)
            }
            if (line.isNotEmpty()) canvas.drawText(line, margin, y, paint)
            y += if (paint === titlePaint) 34f else if (paint === headingPaint) 24f else 18f
        }
    }
    pdf.finishPage(page)
    val output = ByteArrayOutputStream()
    pdf.writeTo(output)
    pdf.close()
    return output.toByteArray()
}


