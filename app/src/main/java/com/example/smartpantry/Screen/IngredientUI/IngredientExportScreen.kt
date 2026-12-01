package com.example.smartpantry.Screen.IngredientUI

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.smartpantry.Screen.RecipeUI.buildIngredientPdf
import com.example.smartpantry.Screen.RecipeUI.buildIngredientShareImage
import com.example.smartpantry.core.ShareHelper
import com.example.smartpantry.core.rememberExportRunner
import com.example.smartpantry.core.rememberFileSaver
import com.example.smartpantry.model.Ingredient
import com.example.smartpantry.model.IngredientUser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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

    val runner = rememberExportRunner()
    val busy = runner.busy
    val error = runner.error
    fun work(block: suspend () -> Unit) = runner.run(block)
    val savePdf = rememberFileSaver("application/pdf", runner)
    val saveTxt = rememberFileSaver("text/plain", runner)
    val fileName = ShareHelper.safeFileName(ingredient.ingredientName, "ingredient")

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
                                val bytes = withContext(Dispatchers.Default) {
                                    ShareHelper.pngBytes(buildIngredientShareImage(ingredient, batches, shelfLife, totalStockText))
                                }
                                ShareHelper.shareBytes(context, bytes, "image/png", ingredient.ingredientName, "png")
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
                            onClick = { ShareHelper.shareText(context, ingredient.ingredientName, plain) },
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
                                    val bytes = withContext(Dispatchers.Default) { buildIngredientPdf(ingredient, batches, shelfLife, totalStockText) }
                                    ShareHelper.shareBytes(context, bytes, "application/pdf", ingredient.ingredientName, "pdf")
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
                                    val bytes = withContext(Dispatchers.Default) { buildIngredientPdf(ingredient, batches, shelfLife, totalStockText) }
                                    savePdf(bytes, "$fileName.pdf")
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
                                saveTxt(plain.toByteArray(Charsets.UTF_8), "$fileName.txt")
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