package com.example.smartpantry.Screen.IngredientUI

import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.smartpantry.Screen.RecipeUI.buildIngredientPdf
import com.example.smartpantry.Screen.RecipeUI.buildIngredientShareImage
import com.example.smartpantry.model.Ingredient
import com.example.smartpantry.model.IngredientUser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IngredientExportMenu(
    ingredient: Ingredient,
    batches: List<IngredientUser> = emptyList(),
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by rememberSaveable { mutableStateOf<ByteArray?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val totalStock = batches.sumOf { it.quantity ?: 0.0 }
    val primaryUnit = batches.firstOrNull()?.quantityUnit.orEmpty().ifBlank { ingredient.unit.orEmpty().ifBlank { "pcs" } }
    val totalStockText = CommunityAlignedIngredientValidator.formatQuantity(totalStock, primaryUnit)
    val shelfLife = spFormatShelfLife(ingredient.minExpiredDuration, ingredient.maxExpiredDuration)
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()) }

    val plain = remember(ingredient, batches, totalStockText, shelfLife) {
        buildString {
            appendLine(ingredient.ingredientName)
            appendLine("Category: ${ingredient.category?.takeIf { it.isNotBlank() } ?: "Uncategorized"}")
            if (shelfLife != null) appendLine("Shelf Life: $shelfLife")
            appendLine("Total Stock: $totalStockText $primaryUnit")
            ingredient.description?.takeIf { it.isNotBlank() }?.let {
                appendLine()
                appendLine("ABOUT & STORAGE")
                appendLine(it)
            }
            if (batches.isNotEmpty()) {
                appendLine()
                appendLine("BATCHES & LOCATIONS")
                batches.forEachIndexed { idx, b ->
                    val loc = b.locationStorage.orEmpty().ifBlank { "Pantry" }
                    val qtyFormatted = CommunityAlignedIngredientValidator.formatQuantity(b.quantity ?: 0.0, b.quantityUnit.orEmpty().ifBlank { primaryUnit })
                    val unitFormatted = b.quantityUnit.orEmpty().ifBlank { primaryUnit }
                    val exp = if (b.expiredDate > 0L) " • Expires ${dateFmt.format(Date(b.expiredDate))}" else ""
                    appendLine("• Batch ${idx + 1} ($loc): $qtyFormatted $unitFormatted$exp")
                }
            }
            appendLine("Created with SmartPantry")
        }.trim()
    }

    val fileName = ingredient.ingredientName
        .replace(Regex("[^\\p{L}\\p{N}_-]"), "_")
        .take(80)
        .ifBlank { "ingredient" }

    fun work(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (problem: Exception) {
                error = problem.message ?: "Export failed. Retry."
            } finally {
                busy = false
            }
        }
    }

    fun writeResult(uri: Uri?) {
        val bytes = pending
        if (uri != null && bytes != null) {
            work {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                        ?: throw IOException("Cannot write to this location.")
                }
                pending = null
            }
        }
    }

    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { writeResult(it) }
    val saveTxt = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { writeResult(it) }

    fun shareFile(file: File, mime: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        context.startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, ingredient.ingredientName)
                    clipData = ClipData.newRawUri("Ingredient", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                },
                "Share ingredient"
            )
        )
    }

    ModalBottomSheet(
        onDismissRequest = { if (!busy) onDismiss() },
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = cs.surface
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "Share & export",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = cs.onSurface
                )
                Text(
                    "${ingredient.ingredientName} • $totalStockText $primaryUnit across ${batches.size} ${if (batches.size == 1) "batch" else "batches"}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant
                )
            }

            if (busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }

            // Group 1: Share actions grouped together
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = cs.surfaceVariant.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, cs.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "Share",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = cs.primary
                    )

                    Button(
                        enabled = !busy,
                        onClick = {
                            work {
                                val bitmap = withContext(Dispatchers.Default) {
                                    buildIngredientShareImage(ingredient, batches, shelfLife, totalStockText)
                                }
                                val file = File(context.cacheDir, "ingredient_${UUID.randomUUID()}.png")
                                try {
                                    withContext(Dispatchers.IO) {
                                        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                                    }
                                } finally {
                                    bitmap.recycle()
                                }
                                shareFile(file, "image/png")
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.Image, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Share Info & Batches Image", fontWeight = FontWeight.Bold)
                    }

                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            enabled = !busy,
                            onClick = {
                                work {
                                    context.startActivity(
                                        Intent.createChooser(
                                            Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_TEXT, plain)
                                            },
                                            "Share ingredient"
                                        )
                                    )
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Default.Share, null, Modifier.size(19.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Share Text", fontWeight = FontWeight.SemiBold)
                        }

                        OutlinedButton(
                            enabled = !busy,
                            onClick = {
                                work {
                                    val bytes = withContext(Dispatchers.Default) {
                                        buildIngredientPdf(ingredient, batches, shelfLife, totalStockText)
                                    }
                                    val file = File(context.cacheDir, "ingredient_${UUID.randomUUID()}.pdf")
                                    withContext(Dispatchers.IO) { file.writeBytes(bytes) }
                                    shareFile(file, "application/pdf")
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Default.PictureAsPdf, null, Modifier.size(19.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Share PDF", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // Group 2: Save / Download file actions grouped together
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = cs.surfaceVariant.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, cs.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "Save to device",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = cs.primary
                    )

                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalButton(
                            enabled = !busy,
                            onClick = {
                                work {
                                    pending = withContext(Dispatchers.Default) {
                                        buildIngredientPdf(ingredient, batches, shelfLife, totalStockText)
                                    }
                                    savePdf.launch("$fileName.pdf")
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Default.PictureAsPdf, null, Modifier.size(19.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save PDF", fontWeight = FontWeight.SemiBold)
                        }

                        FilledTonalButton(
                            enabled = !busy,
                            onClick = {
                                pending = plain.toByteArray(Charsets.UTF_8)
                                saveTxt.launch("$fileName.txt")
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Default.Download, null, Modifier.size(19.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save TXT", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            Text(
                "Includes ingredient info, shelf life, and pantry batch locations/expiry. Available apps depend on your device.",
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant
            )
            error?.let { Text(it, color = cs.error, style = MaterialTheme.typography.bodySmall) }
            Spacer(Modifier.height(6.dp))
        }
    }
}