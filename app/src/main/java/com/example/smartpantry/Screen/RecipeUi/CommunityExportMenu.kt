package com.example.smartpantry.Screen.RecipeUI

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.smartpantry.Screen.CommunityScreen.cleanDisplay
import com.example.smartpantry.Screen.CommunityScreen.*
import com.example.smartpantry.model.*
import com.example.smartpantry.core.ShareHelper
import com.example.smartpantry.core.rememberExportRunner
import com.example.smartpantry.core.rememberFileSaver
import com.example.smartpantry.model.Recipe
import com.example.smartpantry.viewmodel.RecipeDetailIngredient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** Reuses the shared poster/PDF builders with the ingredient export sheet layout. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CommunityExportMenu(data: JsonObject, onDismiss: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    var copiedLink by remember { mutableStateOf(false) }

    val post = data["post"]!!.jsonObject
    val recipe = Recipe(
        recipeId = post.long("recipeId"),
        recipeName = post.str("title"),
        recipeCategory = post.str("category"),
        recipeImage = post.str("image"),
        description = buildString {
            appendLine("by ${post.str("author")}")
            if (post.str("description").isNotBlank()) appendLine(cleanDisplay(post.str("description")))
            appendLine("COOKING STEPS")
            data.words("steps").forEachIndexed { index, step ->
                appendLine("${index + 1}. ${cleanDisplay(step)}")
            }
        }
    )
    val ingredients = data.rows("ingredients").map { row ->
        RecipeDetailIngredient(
            row.long("id"),
            row.str("name"),
            null,
            null,
            row.str("image"),
            row.number("quantity"),
            row.str("unit"),
            row.number("stock"),
            row.str("unit"),
            null
        )
    }
    val plain = buildString {
        appendLine(recipe.recipeName)
        appendLine(recipe.description)
        appendLine("INGREDIENTS")
        ingredients.forEach {
            appendLine("• ${it.ingredientName}: ${quantityText(it.requiredQuantity)} ${it.requiredUnit}")
        }
        appendLine("Created with SmartPantry")
    }.trim()

    val postId = post.long("id")
    val link = "smartpantry://recipe/$postId"
    val shareBody = plain + if (postId > 0L) "\nOpen in SmartPantry: $link" else ""

    val runner = rememberExportRunner()
    val busy = runner.busy
    val error = runner.error
    fun work(block: suspend () -> Unit) = runner.run(block)
    val savePdf = rememberFileSaver("application/pdf", runner)
    val savePng = rememberFileSaver("image/png", runner)
    val saveTxt = rememberFileSaver("text/plain", runner)
    val fileName = ShareHelper.safeFileName(recipe.recipeName, "recipe")

    suspend fun imageBytes() = withContext(Dispatchers.Default) {
        ShareHelper.pngBytes(buildRecipeShareImage(recipe, ingredients))
    }
    suspend fun pdfBytes() = withContext(Dispatchers.Default) {
        buildRecipePdf(recipe, ingredients)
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
                    "${recipe.recipeName} • ${ingredients.size} ${if (ingredients.size == 1) "ingredient" else "ingredients"}",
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
                            work { ShareHelper.shareBytes(context, imageBytes(), "image/png", recipe.recipeName, "png") }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.Image, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Share Recipe Card Image", fontWeight = FontWeight.Bold)
                    }

                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            enabled = !busy,
                            onClick = { ShareHelper.shareText(context, recipe.recipeName, shareBody) },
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
                                work { ShareHelper.shareBytes(context, pdfBytes(), "application/pdf", recipe.recipeName, "pdf") }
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

                    if (postId > 0L) {
                        OutlinedButton(
                            enabled = !busy,
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("SmartPantry recipe", link))
                                copiedLink = true
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 46.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Default.Link, null, Modifier.size(19.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (copiedLink) "App link copied" else "Copy app link",
                                fontWeight = FontWeight.SemiBold
                            )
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
                            onClick = { work { savePng(imageBytes(), "$fileName.png") } },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Default.Download, null, Modifier.size(19.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save PNG", fontWeight = FontWeight.SemiBold)
                        }

                        FilledTonalButton(
                            enabled = !busy,
                            onClick = { work { savePdf(pdfBytes(), "$fileName.pdf") } },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Default.PictureAsPdf, null, Modifier.size(19.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save PDF", fontWeight = FontWeight.SemiBold)
                        }
                    }

                    FilledTonalButton(
                        enabled = !busy,
                        onClick = { saveTxt(plain.toByteArray(Charsets.UTF_8), "$fileName.txt") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 46.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.Description, null, Modifier.size(19.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save TXT", fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            Text(
                text = if (postId > 0L) {
                    "App links open this recipe on devices with SmartPantry installed. Includes recipe details, ingredients, and cooking steps."
                } else {
                    "This recipe is private. You can share or save its card image, text, or PDF without publishing it."
                },
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant
            )
            error?.let { Text(it, color = cs.error, style = MaterialTheme.typography.bodySmall) }
            Spacer(Modifier.height(6.dp))
        }
    }
}