package com.example.smartpantry.viewmodel

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.smartpantry.Screen.Admin.AdminRepository
import com.example.smartpantry.Screen.Admin.AdminUserDetail
import com.example.smartpantry.Screen.Admin.AdminUserRow
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

class AdminViewModel : ViewModel() {

    // State lives here so it survives rotation
    var query by mutableStateOf("")
    var filter by mutableStateOf("all")            // "all", "active" or "inactive"
    var users by mutableStateOf<List<AdminUserRow>>(emptyList())
    var total by mutableLongStateOf(0L)
    var hasMore by mutableStateOf(false)
    var searched by mutableStateOf(false)
    var isLoading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var selected by mutableStateOf<AdminUserDetail?>(null)
    private var page = 0
    private var searchJob: Job? = null

    fun updateQuery(value: String) {
        query = value
        search(debounce = true)
    }

    fun search(debounce: Boolean = false) {
        searchJob?.cancel()

        page = 0
        users = emptyList()
        total = 0L
        hasMore = false
        searched = false
        error = null
        isLoading = true

        searchJob = viewModelScope.launch {
            try {
                if (debounce) delay(350)

                load(reset = true)
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    fun changeFilter(value: String) {
        if (filter == value) return

        filter = value
        search()
    }

    fun loadMore() {
        if (!hasMore || isLoading) return

        page++
        isLoading = true

        searchJob = viewModelScope.launch {
            load(reset = false)
        }
    }

    private suspend fun load(reset: Boolean) {
        isLoading = true
        error = null

        try {
            val result = AdminRepository.searchUsers(
                query.trim(),
                filter,
                page
            )

            users = if (reset) {
                result
            } else {
                (users + result).distinctBy { it.userId }
            }

            total = result.firstOrNull()?.totalCount
                ?: if (reset) 0L else total

            hasMore = users.size.toLong() < total &&
                    result.isNotEmpty()

            searched = true

        } catch (e: CancellationException) {
            throw e

        } catch (e: Exception) {
            Log.e("AdminViewModel", "search failed", e)

            if (!reset) page--

            error = "Could not load users. Please try again."
        } finally {
            isLoading = false
        }
    }

    fun reset() {
        searchJob?.cancel()
        page = 0
        query = ""; filter = "all"; users = emptyList(); total = 0
        hasMore = false; searched = false; selected = null; error = null
        isLoading = false
    }

    var isDetailLoading by mutableStateOf(false)
        private set

    var detailError by mutableStateOf<String?>(null)
        private set

    fun open(userId: String) {
        selected = null
        detailError = null
        isDetailLoading = true

        viewModelScope.launch {
            try {
                selected = AdminRepository.getUser(userId)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("AdminViewModel", "get user failed", e)
                detailError = "Could not load user details. Please try again."
            } finally {
                isDetailLoading = false
            }
        }
    }

    fun close() { selected = null }

    var statusUpdating by mutableStateOf(false)
        private set
    fun setActive(active: Boolean) {
        val user = selected ?: return
        if (statusUpdating) return
        statusUpdating = true
        error = null
        viewModelScope.launch {
            try {
                AdminRepository.setUserActive(user.userId, active)
                if (selected?.userId == user.userId) selected = user.copy(isActive = active)
                search()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = "Could not change the status. Please try again." }
            finally { statusUpdating = false }
        }
    }
}
