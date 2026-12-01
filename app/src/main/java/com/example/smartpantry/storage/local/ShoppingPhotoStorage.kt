package com.example.smartpantry.storage.local

import android.content.Context
import android.net.Uri
import java.io.File

/** Reads and normalises a device photo; no network requests. */
internal object ShoppingPhotoStorage {
    suspend fun readUploadBytes(context: Context, path: String): ByteArray {
        val uri = if (path.startsWith("/")) Uri.fromFile(File(path)) else Uri.parse(path)
        val local = CommunityImageStorage.importImage(context, uri)
        val file = File(local)
        require(file.length() <= 5 * 1024 * 1024) { "Choose a photo smaller than 5 MB." }
        return file.readBytes()
    }
}
