package com.example.smartpantry.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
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

class ProfileViewModel : ViewModel() {
    private val _profile = MutableStateFlow<User?>(null)
    val profile: StateFlow<User?> = _profile

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    private val _loadIssue = MutableStateFlow<FeedbackFailure?>(null)
    internal val loadIssue: StateFlow<FeedbackFailure?> = _loadIssue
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
            try {
                val loaded = withTimeoutOrNull(15_000) { ProfileRepository.loadMyProfile() }
                if (owner != supabase.auth.currentUserOrNull()?.id) return@launch
                if (loaded == null) _loadIssue.value = FeedbackFailure.CONNECTION
                else _profile.value = loaded
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (owner != supabase.auth.currentUserOrNull()?.id) return@launch
                Log.e("ProfileViewModel", "Could not load profile", e)
                _loadIssue.value = feedbackFailure(e, confirmedOffline = false)
                _error.value = "Could not load your profile."
            }
        }
    }

    fun save(updated: User) {
        viewModelScope.launch {
            runCatching { ProfileRepository.updateMyProfile(updated) }
                .onSuccess { _profile.value = updated }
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

    fun logout() {
        refreshJob?.cancel()
        viewModelScope.launch {
            runCatching { ProfileRepository.signOut() }
                .onFailure { runCatching { supabase.auth.clearSession() } }  // wipe the local session anyway
            _profile.value = null
            _error.value = null
            _loadIssue.value = null
            profileOwner = null
        }
    }
}