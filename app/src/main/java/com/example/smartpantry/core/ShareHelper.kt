package com.example.smartpantry.core

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.delay
import java.io.File
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.UUID

object ShareHelper {
    private const val PREFS = "smartpantry_export_limits"
    private const val KEY_COUNT = "export_count"
    const val FREE_LIMIT = 3

    fun safeFileName(name: String, fallback: String): String =
        name.replace(Regex("[^\\p{L}\\p{N}_-]"), "_").take(80).ifBlank { fallback }

    /** Bitmap -> PNG bytes, and recycles the bitmap. */
    fun pngBytes(bitmap: Bitmap): ByteArray = try {
        ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }
    } finally {
        bitmap.recycle()
    }

    /** Write bytes to a cache file and open the share sheet. */
    suspend fun shareBytes(context: Context, bytes: ByteArray, mime: String, subject: String, ext: String) {
        val file = withContext(Dispatchers.IO) {
            File(context.cacheDir, "share_${UUID.randomUUID()}.$ext").also { it.writeBytes(bytes) }
        }
        shareFile(context, file, mime, subject)
    }

    suspend fun writeToUri(context: Context, uri: Uri, bytes: ByteArray) = withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
            ?: throw IOException("Cannot write to this location.")
    }
    fun getExportCount(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_COUNT, 0)

    fun canExportFree(context: Context): Boolean = getExportCount(context) < FREE_LIMIT

    fun remainingFreeExports(context: Context): Int =
        (FREE_LIMIT - getExportCount(context)).coerceAtLeast(0)

    fun recordExport(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit().putInt(KEY_COUNT, prefs.getInt(KEY_COUNT, 0) + 1).apply()
    }

    fun shareText(context: Context, title: String, text: String) {
        context.startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, title)
                    putExtra(Intent.EXTRA_TEXT, text)
                },
                "Share $title"
            )
        )
    }

    fun shareFile(context: Context, file: File, mime: String, subject: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        context.startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, subject)
                    clipData = ClipData.newRawUri(subject, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                },
                "Share $subject"
            )
        )
    }
}

@Composable
fun ExportAdGateDialog(
    onDismiss: () -> Unit,
    onAdCompleted: () -> Unit
) {
    var watching by remember { mutableStateOf(false) }
    var secondsLeft by remember { mutableIntStateOf(5) }

    LaunchedEffect(watching) {
        if (watching) {
            while (secondsLeft > 0) {
                delay(1000L)
                secondsLeft--
            }
            onAdCompleted()
        }
    }

    AlertDialog(
        onDismissRequest = { if (!watching) onDismiss() },
        title = { Text("Free Export Limit Reached") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("You have used all 3 free report exports/shares.")
                if (watching) {
                    Text("Watching sponsored ad... ${secondsLeft}s remaining")
                    LinearProgressIndicator(
                        progress = { (5 - secondsLeft) / 5f },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Text("Watch a short ad to unlock this export/share.")
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !watching,
                onClick = { watching = true }
            ) {
                Text(if (watching) "Playing Ad..." else "Watch Ad")
            }
        },
        dismissButton = {
            if (!watching) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

class ExportRunner(private val scope: CoroutineScope) {
    var busy by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null)

    fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                block()
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                error = e.message ?: "Export failed. Retry."
            } finally {
                busy = false
            }
        }
    }
}

@Composable
fun rememberExportRunner(): ExportRunner {
    val scope = rememberCoroutineScope()
    return remember { ExportRunner(scope) }
}

/** Returns a function: saver(bytes, "name.pdf") opens the save dialog and writes the file. */
@Composable
fun rememberFileSaver(mime: String, runner: ExportRunner): (ByteArray, String) -> Unit {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<ByteArray?>(null) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(mime)
    ) { uri ->
        val bytes = pending
        if (uri != null && bytes != null) {
            runner.run {
                ShareHelper.writeToUri(context, uri, bytes)
                pending = null
            }
        }
    }
    return { bytes, name -> pending = bytes; launcher.launch(name) }
}