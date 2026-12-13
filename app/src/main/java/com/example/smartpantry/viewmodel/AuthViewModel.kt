package com.example.smartpantry.viewmodel

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.smartpantry.Screen.Profile.ProfileRepository
import com.example.smartpantry.storage.remote.supabase
import io.github.jan.supabase.auth.auth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class AuthViewModel : ViewModel() {

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    // ---- Form values live here, so they survive rotation ----
    var loginEmail by mutableStateOf("")
    var loginPassword by mutableStateOf("")

    // Registration steps: 0 = email + password, 1 = enter the emailed code, 2 = your details
    var regStep by mutableIntStateOf(0)
    var regEmail by mutableStateOf("")
    var regPassword by mutableStateOf("")
    var regCode by mutableStateOf("")
    var regName by mutableStateOf("")
    var regSize by mutableIntStateOf(1)
    var regDob by mutableStateOf("")
    var regSubmitted by mutableStateOf(false)   // show errors after the button was pressed
    var notice by mutableStateOf<String?>(null) // small info line, e.g. "A new code was sent."
    var needsVerification by mutableStateOf(false)   // login found an unverified email
    var registrationOtpSentAt by mutableStateOf<Long?>(null)
        private set
    var resetOtpSentAt by mutableStateOf<Long?>(null)
        private set
    private var resetEntryId: String? = null

    private fun otpNow() = android.os.SystemClock.elapsedRealtime()
    private fun coolingDown(sentAt: Long?) = sentAt != null && otpNow() - sentAt < 60_000L
    private fun expired(sentAt: Long?) = sentAt != null && otpNow() - sentAt >= 300_000L

    private class InactiveAccount : Exception()

    fun clearError() {
        _error.value = null
    }

    fun showInactiveAccountError() {
        loginPassword = ""
        _error.value =
            "Your account has been deactivated. " +
                    "Please contact the administrator to reactivate your account."
    }

    /** Start a fresh registration (clears everything typed before). */
    fun resetRegistration() {
        _error.value = null
        notice = null
        registrationOtpSentAt = null
        regStep = 0
        regEmail = ""; regPassword = ""; regCode = ""
        regName = ""; regSize = 1; regDob = ""
        regSubmitted = false
    }

    /** From the code step: go back and fix the email. */
    fun editEmail() {
        _error.value = null
        notice = null
        registrationOtpSentAt = null
        regCode = ""
        regStep = 0
    }

    // ---------- Login ----------
    fun login(onSuccess: () -> Unit) {
        val email = loginEmail.trim()
        when {
            email.isEmpty() -> { _error.value = "Please enter your email."; return }
            !EMAIL_REGEX.matches(email) -> {
                _error.value = "That doesn't look like a valid email (example: name@example.com)."; return
            }
            loginPassword.isEmpty() -> { _error.value = "Please enter your password."; return }
        }
        viewModelScope.launch {
            _isLoading.value = true
            _error.value = null
            runCatching {
                ProfileRepository.signIn(email, loginPassword)
                if (!ProfileRepository.loadMyProfile().isActive) {
                    try {
                        ProfileRepository.signOut()
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        supabase.auth.clearSession()
                    }

                    throw InactiveAccount()
                }
            }.onSuccess {
                loginPassword = ""
                onSuccess()
            }.onFailure {
                Log.e("AuthViewModel", "login failed", it)
                if ("email not confirmed" in it.text()) {
                    regEmail = email
                    regCode = ""
                    regStep = 1                       // the code page
                    registrationOtpSentAt = null
                    runCatching { ProfileRepository.resendSignUpCode(email.lowercase()) }
                        .onSuccess {
                            registrationOtpSentAt = otpNow()
                            notice = "Your email isn't verified yet. We sent you a new code."
                        }.onFailure {
                            notice = "Your email isn't verified yet. Use your existing code or request a new one."
                        }
                    needsVerification = true
                } else {
                    _error.value = loginMessage(it, email)
                }
            }
            _isLoading.value = false
        }
    }

    // ---------- Registration step 1: create the account and email the code ----------
    fun sendCode() {
        viewModelScope.launch {
            _isLoading.value = true
            _error.value = null
            notice = null
            runCatching {
                val email = regEmail.trim().lowercase()
                if (ProfileRepository.emailExists(email)) error("already registered")
                ProfileRepository.signUp(email, regPassword)
            }
                .onSuccess { registrationOtpSentAt = otpNow(); regStep = 1; regSubmitted = false }
                .onFailure {
                    Log.e("AuthViewModel", "signUp failed", it)
                    val t = it.text()
                    _error.value = when {
                        "already registered" in t -> "This email is already registered. Try logging in instead."
                        it.isNetwork() -> NO_INTERNET
                        it.isRateLimited() -> "Too many code requests. Please wait a minute and try again."
                        "weak_password" in t || "password should" in t ->
                            "Password is too weak. Use at least 8 characters with letters and numbers."
                        "unable to validate email" in t || ("invalid" in t && "email" in t) ->
                            "That email address isn't valid. Check for typos."
                        else -> "Could not send the code. Please try again."
                    }
                }
            _isLoading.value = false
        }
    }

    // ---------- Registration step 2: check the code ----------
    fun verifyCode() {
        if (_isLoading.value) return
        if (expired(registrationOtpSentAt)) { _error.value = "Verification code expired. Please request a new code."; return }
        viewModelScope.launch {
            _isLoading.value = true
            _error.value = null
            runCatching {
                ProfileRepository.verifySignUpCode(regEmail.trim().lowercase(), regCode)
            }.onSuccess {
                regCode = ""
                regPassword = ""   // not needed any more
                regStep = 2        // email confirmed and signed in -> ask for the details
            }.onFailure {
                Log.e("AuthViewModel", "verify failed", it)
                _error.value = when {
                    it.isNetwork() -> NO_INTERNET
                    it.isRateLimited() -> TOO_MANY
                    else -> "Wrong or expired code. Check the digits, or tap Resend code for a new one."
                }
            }
            _isLoading.value = false
        }
    }

    fun resendCode() {
        if (_isLoading.value || coolingDown(registrationOtpSentAt)) return
        viewModelScope.launch {
            _isLoading.value = true
            _error.value = null
            notice = null
            runCatching { ProfileRepository.resendSignUpCode(regEmail.trim().lowercase()) }
                .onSuccess { registrationOtpSentAt = otpNow(); regCode = ""; notice = "A new code was sent." }
                .onFailure {
                    Log.e("AuthViewModel", "resend failed", it)
                    _error.value = "Could not send the code. Please wait a moment and try again."
                }
            _isLoading.value = false
        }
    }

    // ---------- Registration step 3: save the details ----------
    fun saveDetails(onSuccess: () -> Unit) {
        viewModelScope.launch {
            _isLoading.value = true
            _error.value = null
            runCatching {
                ProfileRepository.completeProfile(
                    regName.trim(), regSize, regDob.ifBlank { null }
                )
            }.onSuccess {
                resetRegistration()
                onSuccess()
            }.onFailure {
                Log.e("AuthViewModel", "saveDetails failed", it)
                _error.value = "Could not save your details. Please try again."
            }
            _isLoading.value = false
        }
    }

    private val EMAIL_REGEX = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")

    private fun Throwable.text() =
        generateSequence(this) { it.cause }.mapNotNull { it.message }.joinToString(" | ").lowercase()

    private fun Throwable.isNetwork() =
        generateSequence(this) { it.cause }.any { it is java.io.IOException } ||
                text().let { "timeout" in it || "unable to resolve" in it || "failed to connect" in it }

    private fun Throwable.isRateLimited() =
        text().let { "rate limit" in it || "too many" in it || "429" in it }

    private val NO_INTERNET = "No internet connection. Check your Wi-Fi or mobile data and try again."
    private val TOO_MANY = "Too many attempts. Please wait a minute and try again."

    private suspend fun loginMessage(e: Throwable, email: String): String {
        val t = e.text()
        return when {
            e is InactiveAccount ->
                "Your account has been deactivated. Please contact the administrator to reactivate your account."
            e.isNetwork() -> NO_INTERNET
            e.isRateLimited() -> TOO_MANY
            "email not confirmed" in t ->
                "Your email isn't verified yet. Check your inbox for the code and verify it first."
            "invalid login credentials" in t ->
                "Invalid email or password."
            else -> "Something went wrong while logging in. Please try again."
        }
    }


    // ---- Password reset: 0 = email, 1 = code, 2 = new password, 3 = done ----
    var resetStep by mutableIntStateOf(0)
    var resetEmail by mutableStateOf("")
    var resetCode by mutableStateOf("")
    var resetPassword by mutableStateOf("")
    var resetConfirm by mutableStateOf("")

    /** Initialise password reset without automatically sending an OTP. */
    fun startReset(knownEmail: String? = null, entryId: String? = null) {
        if (entryId != null && resetEntryId == entryId) return
        resetEntryId = entryId
        resetOtpSentAt = null
        _error.value = null
        notice = null
        resetCode = ""
        resetPassword = ""
        resetConfirm = ""
        resetStep = 0
        resetEmail = knownEmail ?: loginEmail
    }

    fun sendResetCode() {
        if (_isLoading.value || (resetStep == 1 && coolingDown(resetOtpSentAt))) return
        viewModelScope.launch {
            _isLoading.value = true; _error.value = null; notice = null
            runCatching { ProfileRepository.sendResetCode(resetEmail.trim().lowercase()) }
                .onSuccess {
                    resetOtpSentAt = otpNow()
                    resetCode = ""
                    if (resetStep == 1) notice = "A new code was sent."
                    resetStep = 1
                }
                .onFailure {
                    Log.e("AuthViewModel", "send reset code failed", it)
                    _error.value = when {
                        it.isNetwork() -> NO_INTERNET
                        it.isRateLimited() -> TOO_MANY
                        else -> "Could not send the code. Please try again."
                    }
                }
            _isLoading.value = false
        }
    }

    fun verifyResetCode() {
        if (_isLoading.value) return
        if (expired(resetOtpSentAt)) { _error.value = "Verification code expired. Please request a new code."; return }
        viewModelScope.launch {
            _isLoading.value = true; _error.value = null
            runCatching {
                ProfileRepository.verifyResetCode(resetEmail.trim().lowercase(), resetCode)
                // a correct code signs the user in, so keep your deactivated-account rule
                if (!ProfileRepository.loadMyProfile().isActive) {
                    ProfileRepository.signOut()
                    throw InactiveAccount()
                }
            }.onSuccess {
                resetCode = ""; resetStep = 2
            }.onFailure {
                Log.e("AuthViewModel", "verify reset code failed", it)
                _error.value = when {
                    it is InactiveAccount -> "Your account has been deactivated. Please contact the administrator."
                    it.isNetwork() -> NO_INTERNET
                    it.isRateLimited() -> TOO_MANY
                    else -> "Wrong or expired code. Check the digits, or tap Resend code for a new one."
                }
            }
            _isLoading.value = false
        }
    }

    /** signOutAfter = true from Login (so they log in with the new password), false when already logged in. */
    fun saveNewPassword(signOutAfter: Boolean) {
        viewModelScope.launch {
            _isLoading.value = true; _error.value = null
            runCatching {
                ProfileRepository.changePassword(resetPassword)
                if (signOutAfter) ProfileRepository.signOut()
            }.onSuccess {
                resetPassword = ""; resetConfirm = ""; resetStep = 3
            }.onFailure {
                Log.e("AuthViewModel", "change password failed", it)
                val t = it.text()
                _error.value = when {
                    "different from the old" in t -> "New password must be different from your current one."
                    "weak_password" in t || "password should" in t ->
                        "Password is too weak. Use at least 8 characters with letters and numbers."
                    it.isNetwork() -> NO_INTERNET
                    "jwt" in t || "not authenticated" in t || "session" in t ->
                        "Your reset session expired. Please start again."
                    else -> "Could not change password. Please try again."
                }
            }
            _isLoading.value = false
        }
    }
}