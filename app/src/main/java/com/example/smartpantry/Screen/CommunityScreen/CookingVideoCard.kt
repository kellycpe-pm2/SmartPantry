package com.example.smartpantry.Screen.CommunityScreen

import com.example.smartpantry.core.isDeviceOffline
import com.example.smartpantry.model.*

import android.content.Intent
import android.graphics.SurfaceTexture
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer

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

private fun isLocalUriOrPath(url: String): Boolean {
    val trimmed = url.trim()
    val lower = trimmed.lowercase()
    return lower.startsWith("content://") ||
            lower.startsWith("file://") ||
            trimmed.startsWith("/")
}

private fun isLocalOrDirectVideo(url: String): Boolean {
    val trimmed = url.trim()
    val lower = trimmed.lowercase()
    if (extractYouTubeId(lower) != null) return false

    if (isLocalUriOrPath(trimmed)) {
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
    return trimmed.isNotBlank() && (validRecipeVideo(trimmed) || isLocalUriOrPath(trimmed))
}

private fun openExternalVideoLink(context: android.content.Context, rawUrl: String): Boolean {
    val clean = rawUrl.trim()
    if (clean.isBlank()) return false
    return runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(clean)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    }.getOrDefault(false)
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
    var errorTitle by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var showLinkActionInDialog by remember { mutableStateOf(false) }

    val isYouTube = remember(url) { extractYouTubeId(url) != null }
    val isDirectOrUploaded = remember(url) { isLocalOrDirectVideo(url) }
    val isLocalFile = remember(url) { isLocalUriOrPath(url) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(178.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable {
                if (!isPlayableRecipeVideo(url)) {
                    errorTitle = "Cannot play video"
                    errorMessage = "This video link or file cannot be played. Choose a valid video or URL."
                    showLinkActionInDialog = false
                    return@clickable
                }
                if (!isLocalFile && !isDeviceOnline(context)) {
                    errorTitle = "No internet connection"
                    errorMessage = "Connect to the internet to view this video because it cannot be loaded offline."
                    showLinkActionInDialog = !isLocalFile
                    return@clickable
                }
                if (isYouTube) {
                    errorTitle = "Video unavailable"
                    errorMessage = "YouTube video cannot be shown in-app (audio-only playback may occur). Tap Open link to watch on YouTube."
                    showLinkActionInDialog = true
                    return@clickable
                }
                if (!isDirectOrUploaded) {
                    errorTitle = "Cannot play video"
                    errorMessage = "This link cannot be played directly in the app. You can try opening the link externally."
                    showLinkActionInDialog = true
                    return@clickable
                }
                showPlayer = true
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
                contentDescription = "Play cooking video",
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

                UploadedVideoPlayer(
                    url = url,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(230.dp)
                        .clip(RoundedCornerShape(16.dp)),
                    onPlaybackError = { msg ->
                        showPlayer = false
                        errorTitle = "Cannot play video"
                        errorMessage = msg
                        showLinkActionInDialog = !isLocalFile
                    }
                )
            }
        }
    }

    if (errorTitle != null && errorMessage != null) {
        AlertDialog(
            onDismissRequest = {
                errorTitle = null
                errorMessage = null
                showLinkActionInDialog = false
            },
            title = { Text(errorTitle!!) },
            text = { Text(errorMessage!!) },
            confirmButton = {
                if (showLinkActionInDialog) {
                    TextButton(
                        onClick = {
                            val opened = openExternalVideoLink(context, url)
                            errorTitle = null
                            errorMessage = null
                            showLinkActionInDialog = false
                            if (!opened) {
                                errorTitle = "Cannot open link"
                                errorMessage = "No app or browser could open this video link."
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Open link")
                    }
                } else {
                    TextButton(
                        onClick = {
                            errorTitle = null
                            errorMessage = null
                        }
                    ) { Text("OK") }
                }
            },
            dismissButton = {
                if (showLinkActionInDialog) {
                    TextButton(
                        onClick = {
                            errorTitle = null
                            errorMessage = null
                            showLinkActionInDialog = false
                        }
                    ) { Text("Close") }
                }
            }
        )
    }
}

@Composable
private fun UploadedVideoPlayer(
    url: String,
    modifier: Modifier = Modifier,
    onPlaybackError: (String) -> Unit
) {
    val context = LocalContext.current
    val isLocalFile = remember(url) { isLocalUriOrPath(url) }
    var hasVideoFrame by remember { mutableStateOf(false) }
    var hasSurface by remember { mutableStateOf(false) }
    var noVideoTrackWarning by remember { mutableStateOf(false) }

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

    DisposableEffect(exoPlayer, isLocalFile) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                val visible = videoSize.width > 0 && videoSize.height > 0
                hasVideoFrame = visible
                if (!visible) {
                    noVideoTrackWarning = true
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val msg = if (!isLocalFile && !isDeviceOnline(context)) {
                    "No internet connection. Connect to the internet to see this video."
                } else {
                    "Video cannot be displayed or played (${error.errorCodeName.lowercase().replace('_', ' ')})."
                }
                onPlaybackError(msg)
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.clearVideoSurface()
            exoPlayer.release()
        }
    }

    LaunchedEffect(hasSurface, isLocalFile) {
        if (!isLocalFile && !isDeviceOnline(context)) {
            onPlaybackError("No internet connection. Connect to the internet to see this video.")
        }
    }

    Box(modifier = modifier.background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(
                            st: SurfaceTexture,
                            width: Int,
                            height: Int
                        ) {
                            hasSurface = true
                            exoPlayer.setVideoSurface(Surface(st))
                        }

                        override fun onSurfaceTextureSizeChanged(
                            st: SurfaceTexture,
                            width: Int,
                            height: Int
                        ) = Unit

                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                            hasSurface = false
                            exoPlayer.clearVideoSurface()
                            return true
                        }

                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) {
                            hasVideoFrame = true
                        }
                    }
                    if (isAvailable && surfaceTexture != null) {
                        hasSurface = true
                        exoPlayer.setVideoSurface(Surface(surfaceTexture))
                    }
                }
            },
            update = { textureView ->
                if (textureView.isAvailable && textureView.surfaceTexture != null) {
                    hasSurface = true
                    exoPlayer.setVideoSurface(Surface(textureView.surfaceTexture))
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        if (noVideoTrackWarning && !hasVideoFrame) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.85f))
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.VideocamOff,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(32.dp)
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Video cannot be seen",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleSmall
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "This file has no visible video track or cannot render on this device.",
                    color = Color.White.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}