package com.example.smartpantry.Screen.RecipeUi

import android.content.Context
import android.net.Uri
import com.example.smartpantry.storage.remote.supabase
import io.github.jan.supabase.storage.storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

object CloudVideoUploader {

    private const val BUCKET_NAME = "recipe-videos"

    suspend fun uploadVideo(context: Context, videoUri: Uri): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                val bytes = context.contentResolver.openInputStream(videoUri)?.use { it.readBytes() }
                    ?: return@withContext Result.failure(IllegalStateException("Unable to read selected video file."))

                if (bytes.isEmpty()) {
                    return@withContext Result.failure(IllegalStateException("Selected video file is empty."))
                }

                val mimeType = context.contentResolver.getType(videoUri).orEmpty().lowercase()
                val ext = when {
                    mimeType.contains("mp4") -> "mp4"
                    mimeType.contains("quicktime") || mimeType.contains("mov") -> "mov"
                    mimeType.contains("webm") -> "webm"
                    mimeType.contains("mkv") -> "mkv"
                    else -> "mp4"
                }

                val path = "uploads/${UUID.randomUUID()}.$ext"
                val bucket = supabase.storage.from(BUCKET_NAME)
                bucket.upload(path = path, data = bytes) {
                    upsert = false
                }

                val publicUrl = bucket.publicUrl(path)
                Result.success(publicUrl)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
}