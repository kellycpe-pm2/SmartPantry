package com.example.smartpantry.Screen.RecipeUI

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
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
import com.example.smartpantry.Screen.CommunityScreen.cleanDisplay
import com.example.smartpantry.Screen.CommunityScreen.*
import com.example.smartpantry.model.*
import com.example.smartpantry.model.Recipe
import com.example.smartpantry.viewmodel.RecipeDetailIngredient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.UUID

/** Reuses the shared poster/PDF builders with the ingredient export sheet layout. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CommunityExportMenu(data: JsonObject, onDismiss: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by rememberSaveable { mutableStateOf<ByteArray?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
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

    val fileName = recipe.recipeName
        .replace(Regex("[^\\p{L}\\p{N}_-]"), "_")
        .take(80)
        .ifBlank { "recipe" }

    val postId = post.long("id")
    val link = "smartpantry://recipe/$postId"
    val shareBody = plain + if (postId > 0L) "\nOpen in SmartPantry: $link" else ""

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
    val saveImage = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { writeResult(it) }
    val saveTxt = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { writeResult(it) }

    fun shareFile(file: File, mime: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        context.startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, recipe.recipeName)
                    clipData = ClipData.newRawUri("Recipe", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                },
                "Share recipe"
            )
        )
    }

    suspend fun imageBytes(): ByteArray = withContext(Dispatchers.Default) {
        val bitmap = buildRecipeShareImage(recipe, ingredients)
        try {
            ByteArrayOutputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                out.toByteArray()
            }
        } finally {
            bitmap.recycle()
        }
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
                            work {
                                val file = File(context.cacheDir, "recipe_${UUID.randomUUID()}.png")
                                withContext(Dispatchers.IO) { file.writeBytes(imageBytes()) }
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
                        Text("Share Recipe Card Image", fontWeight = FontWeight.Bold)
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
                                                putExtra(Intent.EXTRA_TEXT, shareBody)
                                            },
                                            "Share recipe"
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
                                        buildRecipePdf(recipe, ingredients)
                                    }
                                    val file = File(context.cacheDir, "recipe_${UUID.randomUUID()}.pdf")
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
                            onClick = {
                                work {
                                    pending = imageBytes()
                                    saveImage.launch("$fileName.png")
                                }
                            },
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
                            onClick = {
                                work {
                                    pending = withContext(Dispatchers.Default) {
                                        buildRecipePdf(recipe, ingredients)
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
                    }

                    FilledTonalButton(
                        enabled = !busy,
                        onClick = {
                            pending = plain.toByteArray(Charsets.UTF_8)
                            saveTxt.launch("$fileName.txt")
                        },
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