package com.example.smartpantry.viewmodel

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.smartpantry.Screen.Profile.ProfileRepository
import com.example.smartpantry.core.FeedbackFailure
import com.example.smartpantry.core.feedbackFailure
import com.example.smartpantry.model.User
import com.example.smartpantry.storage.remote.supabase
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.storage.storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

class ProfileViewModel(app: Application) : AndroidViewModel(app) {
    private val profileCache = app.getSharedPreferences("profile_cache", Context.MODE_PRIVATE)

    internal fun cachedProfile(owner: String): User? {
        if (owner != supabase.auth.currentUserOrNull()?.id) return null
        return runCatching {
            profileCache.getString(owner, null)?.let { Json.decodeFromString<User>(it) }
        }.getOrNull()?.takeIf { it.id == owner }
    }

    private fun storeProfile(profile: User) {
        _profile.value = profile
        profileCache.edit().putString(profile.id, Json.encodeToString(profile)).apply()
    }

    private val _profile = MutableStateFlow<User?>(null)
    val profile: StateFlow<User?> = _profile

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    private val _isDeactivating = MutableStateFlow(false)
    val isDeactivating: StateFlow<Boolean> = _isDeactivating

    private val _deactivationError = MutableStateFlow<String?>(null)
    val deactivationError: StateFlow<String?> = _deactivationError

    private val _loadIssue = MutableStateFlow<FeedbackFailure?>(null)
    internal val loadIssue: StateFlow<FeedbackFailure?> = _loadIssue
    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing
    private var refreshJob: Job? = null
    private var profileOwner: String? = null

    fun refresh() {
        val owner = supabase.auth.currentUserOrNull()?.id ?: return
        if (owner != profileOwner) {
            refreshJob?.cancel()
            _profile.value = null
            profileOwner = owner
        }
        if (refreshJob?.isActive == true) return
        _loadIssue.value = null
        refreshJob = viewModelScope.launch {
            _refreshing.value = true
            try {
                val loaded = withTimeoutOrNull(15_000) { ProfileRepository.loadMyProfile() }
                if (owner != supabase.auth.currentUserOrNull()?.id) return@launch
                if (loaded == null || loaded.id != owner) _loadIssue.value = FeedbackFailure.CONNECTION
                else storeProfile(loaded)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (owner != supabase.auth.currentUserOrNull()?.id) return@launch
                Log.e("ProfileViewModel", "Could not load profile", e)
                _loadIssue.value = feedbackFailure(e, confirmedOffline = false)
                _error.value = "Could not load your profile."
            } finally {
                _refreshing.value = false
            }
        }
    }

    fun save(updated: User) {
        val owner = supabase.auth.currentUserOrNull()?.id ?: return
        if (updated.id != owner) return
        viewModelScope.launch {
            runCatching { ProfileRepository.updateMyProfile(updated) }
                .onSuccess {
                    if (supabase.auth.currentUserOrNull()?.id == owner) storeProfile(updated)
                }
                .onFailure {
                    _error.value = it.message ?: "Failed to save"
                    refresh()
                }
        }
    }

    fun changeEmail(newEmail: String) {
        viewModelScope.launch {
            runCatching { ProfileRepository.changeEmail(newEmail) }
                .onFailure { _error.value = it.message ?: "Failed to change email" }
        }
    }

    fun uploadAvatar(resolver: android.content.ContentResolver, uri: android.net.Uri) {
        val current = _profile.value ?: return
        viewModelScope.launch {
            runCatching {
                val uid = supabase.auth.currentUserOrNull()?.id ?: error("Not signed in")
                val bytes = withContext(Dispatchers.IO) {
                    resolver.openInputStream(uri)?.use { it.readBytes() }
                } ?: error("Cannot read image")
                val bucket = supabase.storage.from("avatars")
                val path = "$uid/avatar.jpg"
                bucket.upload(path, bytes) { upsert = true }
                val url = bucket.publicUrl(path) + "?v=${System.currentTimeMillis()}"
                save(current.copy(avatarUrl = url))
            }.onFailure {
                Log.e("ProfileViewModel", "avatar upload failed", it)
                _error.value = "Could not upload photo."
            }
        }
    }

    fun deactivateAccount(
        password: String,
        onSuccess: () -> Unit
    ) {
        if (_isDeactivating.value) return

        _deactivationError.value = null

        if (password.isBlank()) {
            _deactivationError.value = "Please enter your password."
            return
        }

        _isDeactivating.value = true

        viewModelScope.launch {
            try {
                ProfileRepository.deactivateMyAccount(password)

                logoutAndClearSession()
                onSuccess()

            } catch (e: CancellationException) {
                throw e

            } catch (e: Exception) {
                Log.e("ProfileViewModel", "Account deactivation failed", e)

                _deactivationError.value =
                    "Could not deactivate your account. " +
                            "Please check your password and internet connection."

            } finally {
                _isDeactivating.value = false
            }
        }
    }

    fun clearDeactivationError() {
        _deactivationError.value = null
    }
    private suspend fun logoutAndClearSession() {
        refreshJob?.cancel()

        val owner = supabase.auth.currentUserOrNull()?.id ?: profileOwner

        if (owner != null) {
            profileCache.edit().remove(owner).apply()
        }

        try {
            ProfileRepository.signOut()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            supabase.auth.clearSession()
        }

        _profile.value = null
        _error.value = null
        _loadIssue.value = null
        profileOwner = null
    }

    fun logout() {
        viewModelScope.launch {
            try {
                logoutAndClearSession()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("ProfileViewModel", "Logout failed", e)
                _error.value = "Could not sign out. Please try again."
            }
        }
    }
}