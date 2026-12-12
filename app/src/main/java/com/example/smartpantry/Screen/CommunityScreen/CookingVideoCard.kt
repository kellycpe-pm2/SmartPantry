package com.example.smartpantry.community

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.SurfaceTexture
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import com.example.smartpantry.Screen.CommunityScreen.RecipePhoto
import com.example.smartpantry.model.validRecipeVideo

private fun extractYouTubeId(rawUrl: String): String? {
    val trimmed = rawUrl.trim()
    val patterns = listOf(
        Regex("youtu\\.be/([A-Za-z0-9_-]{6,})"),
        Regex("[?&]v=([A-Za-z0-9_-]{6,})"),
        Regex("youtube\\.com/shorts/([A-Za-z0-9_-]{6,})"),
        Regex("youtube\\.com/embed/([A-Za-z0-9_-]{6,})")
    )
    for (pattern in patterns) {
        val match = pattern.find(trimmed)
        if (match != null) return match.groupValues[1]
    }
    return null
}

private fun isLocalOrDirectVideo(url: String): Boolean {
    val trimmed = url.trim()
    val lower = trimmed.lowercase()
    if (extractYouTubeId(lower) != null) return false

    if (lower.startsWith("content://") || lower.startsWith("file://") || trimmed.startsWith("/")) {
        return true
    }

    val cleanPath = lower.substringBefore("?")
    return cleanPath.endsWith(".mp4") ||
            cleanPath.endsWith(".m3u8") ||
            cleanPath.endsWith(".webm") ||
            cleanPath.endsWith(".mov") ||
            cleanPath.endsWith(".mkv") ||
            lower.contains("/storage/v1/object/") ||
            lower.contains("recipe-videos")
}

fun isPlayableRecipeVideo(url: String): Boolean {
    val trimmed = url.trim()
    if (trimmed.isBlank()) return false
    return validRecipeVideo(trimmed) ||
            trimmed.startsWith("content://", ignoreCase = true) ||
            trimmed.startsWith("file://", ignoreCase = true) ||
            trimmed.startsWith("/")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CookingVideoCard(
    url: String,
    previewImage: String = "",
    modifier: Modifier = Modifier
) {
    if (url.isBlank()) return
    val context = LocalContext.current
    var showPlayer by remember { mutableStateOf(false) }
    var invalidUrl by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(178.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable {
                if (isPlayableRecipeVideo(url)) {
                    showPlayer = true
                } else {
                    invalidUrl = true
                }
            }
    ) {
        RecipePhoto(
            url = previewImage,
            modifier = Modifier.fillMaxSize(),
            recipeFallback = true
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.28f))
        )
        Surface(
            modifier = Modifier.align(Alignment.Center),
            shape = CircleShape,
            color = Color(0xFF1E3A3A).copy(alpha = 0.85f)
        ) {
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = "Play cooking video in app",
                tint = Color.White,
                modifier = Modifier
                    .padding(12.dp)
                    .size(30.dp)
            )
        }
        Surface(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(12.dp),
            shape = RoundedCornerShape(10.dp),
            color = Color.Black.copy(alpha = 0.65f)
        ) {
            Text(
                text = "Tap to watch cooking video",
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
    }

    if (showPlayer) {
        ModalBottomSheet(
            onDismissRequest = { showPlayer = false },
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Cooking video",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = { showPlayer = false }) {
                        Icon(Icons.Default.Close, contentDescription = "Close video player")
                    }
                }

                InAppVideoSurface(
                    url = url,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(230.dp)
                        .clip(RoundedCornerShape(16.dp))
                )

                if (!isLocalOrDirectVideo(url)) {
                    TextButton(
                        onClick = {
                            runCatching {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url.trim()))
                                context.startActivity(intent)
                            }
                        },
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Icon(
                            imageVector = Icons.Default.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Open external link")
                    }
                }
            }
        }
    }

    if (invalidUrl) {
        AlertDialog(
            onDismissRequest = { invalidUrl = false },
            title = { Text("Cannot play video") },
            text = { Text("This video link or file cannot be played. Choose a valid video from storage or a valid URL.") },
            confirmButton = {
                TextButton(onClick = { invalidUrl = false }) { Text("OK") }
            }
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun InAppVideoSurface(
    url: String,
    modifier: Modifier = Modifier
) {
    val ytId = remember(url) { extractYouTubeId(url) }
    val useExoPlayer = remember(url) { isLocalOrDirectVideo(url) }
    val context = LocalContext.current

    if (useExoPlayer) {
        val mediaUri = remember(url) {
            val trimmed = url.trim()
            if (trimmed.startsWith("/")) Uri.fromFile(java.io.File(trimmed)) else Uri.parse(trimmed)
        }
        val exoPlayer = remember(mediaUri) {
            ExoPlayer.Builder(context).build().apply {
                setMediaItem(MediaItem.fromUri(mediaUri))
                prepare()
                playWhenReady = true
            }
        }
        DisposableEffect(exoPlayer) {
            onDispose {
                exoPlayer.clearVideoSurface()
                exoPlayer.release()
            }
        }
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(
                            st: SurfaceTexture,
                            width: Int,
                            height: Int
                        ) {
                            exoPlayer.setVideoSurface(Surface(st))
                        }

                        override fun onSurfaceTextureSizeChanged(
                            st: SurfaceTexture,
                            width: Int,
                            height: Int
                        ) = Unit

                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                            exoPlayer.clearVideoSurface()
                            return true
                        }

                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                    }
                    if (isAvailable && surfaceTexture != null) {
                        exoPlayer.setVideoSurface(Surface(surfaceTexture))
                    }
                }
            },
            update = { textureView ->
                if (textureView.isAvailable && textureView.surfaceTexture != null) {
                    exoPlayer.setVideoSurface(Surface(textureView.surfaceTexture))
                }
            },
            modifier = modifier.background(Color.Black)
        )
    } else {
        val embedHtml = remember(url, ytId) {
            val targetSrc = if (ytId != null) {
                "https://www.youtube-nocookie.com/embed/$ytId?autoplay=1&playsinline=1&rel=0"
            } else {
                url.trim()
            }
            """
            <!DOCTYPE html>
            <html>
            <head>
              <meta name="viewport" content="width=device-width, initial-scale=1.0">
              <meta name="referrer" content="strict-origin-when-cross-origin">
              <style>
                html, body { margin: 0; padding: 0; width: 100%; height: 100%; background: #000; overflow: hidden; }
                iframe, video { width: 100%; height: 100%; border: 0; display: block; }
              </style>
            </head>
            <body>
              <iframe
                src="$targetSrc"
                referrerpolicy="strict-origin-when-cross-origin"
                allow="autoplay; encrypted-media; picture-in-picture; fullscreen"
                allowfullscreen>
              </iframe>
            </body>
            </html>
            """.trimIndent()
        }

        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    setBackgroundColor(android.graphics.Color.BLACK)
                    setLayerType(View.LAYER_TYPE_HARDWARE, null)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: android.webkit.WebResourceRequest?
                        ): Boolean {
                            return false
                        }
                    }
                    val baseUrl = "https://${ctx.packageName.lowercase()}.example.com"
                    loadDataWithBaseURL(baseUrl, embedHtml, "text/html", "UTF-8", null)
                }
            },
            modifier = modifier.background(Color.Black)
        )
    }
}