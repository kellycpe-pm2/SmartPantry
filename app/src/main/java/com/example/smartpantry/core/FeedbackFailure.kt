package com.example.smartpantry.core

import android.content.Context
import android.net.ConnectivityManager
import kotlinx.coroutines.CancellationException

internal enum class FeedbackFailure {
    OFFLINE, CONNECTION, UNAVAILABLE, SIGN_IN, PERMISSION, OTHER;

    val canRetry get() = this == CONNECTION || this == OTHER

    fun title(fallback: String, unavailable: String, permission: String = "Permission denied"): String =
        when (this) {
            OFFLINE -> "You’re offline"
            CONNECTION -> "Can’t reach SmartPantry"
            UNAVAILABLE -> unavailable
            SIGN_IN -> "Sign in to continue"
            PERMISSION -> permission
            OTHER -> fallback
        }
}

/** A missing permission or an unvalidated Wi-Fi connection is not proof of being offline. */
internal fun isDeviceOffline(context: Context): Boolean = try {
    val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    manager != null && manager.activeNetwork == null
} catch (_: SecurityException) {
    false
}

internal fun feedbackFailure(error: Throwable, confirmedOffline: Boolean): FeedbackFailure {
    if (error is CancellationException) throw error
    val detail = generateSequence(error) { it.cause }.take(8)
        .joinToString("\n") { it.message.orEmpty() }.lowercase()
    return when {
        "pgrst202" in detail || "pgrst205" in detail || "42p01" in detail ||
            "42883" in detail || "42703" in detail || "pgrst204" in detail ||
            "schema cache" in detail -> FeedbackFailure.UNAVAILABLE
        "pgrst301" in detail || "pgrst303" in detail || "jwt expired" in detail ||
            "401 unauthorized" in detail || detail.startsWith("please sign in") ||
            detail.startsWith("sign in") -> FeedbackFailure.SIGN_IN
        "42501" in detail || "403 forbidden" in detail || "permission denied" in detail ||
            "row-level security" in detail -> FeedbackFailure.PERMISSION
        isConnectionFailure(error) -> if (confirmedOffline) FeedbackFailure.OFFLINE else FeedbackFailure.CONNECTION
        Regex("\\b50[0234] (bad gateway|service unavailable|gateway timeout|internal server error)\\b")
            .containsMatchIn(detail) -> FeedbackFailure.CONNECTION
        else -> FeedbackFailure.OTHER
    }
}
