package com.example.smartpantry.Screen.Auth

import androidx.compose.ui.text.input.VisualTransformation
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.smartpantry.viewmodel.AuthViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.os.SystemClock
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.delay
import java.util.TimeZone

private val EMAIL_REGEX = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateAccountScreen(
    vm: AuthViewModel,
    onVerified: () -> Unit,   // called when the whole registration is finished
    onBack: () -> Unit
) {
    // Steps: 0 = email + password, 1 = enter the emailed code, 2 = your details.
    // Everything typed lives in the ViewModel (vm.reg...), so it survives rotation.
    val isLoading by vm.isLoading.collectAsState()
    val error by vm.error.collectAsState()
    val otp by rememberOtpCountdown(vm.registrationOtpSentAt)
    var showPassword by remember { mutableStateOf(false) }
    var showBirthDatePicker by rememberSaveable {
        mutableStateOf(false)
    }
    val step = vm.regStep

    val emailError = if (!vm.regEmail.trim().matches(EMAIL_REGEX)) "Enter a valid email" else null
    val passwordError = if (vm.regPassword.length < 8) "Password must be at least 8 characters" else null
    val nameError = if (vm.regName.trim().length !in 3..20) "Name must be 3 to 20 characters" else null
    val dobError = dobError(vm.regDob)

    // Show an error only after the user typed something or pressed the button
    fun shown(error: String?, text: String) = if (vm.regSubmitted || text.isNotEmpty()) error else null

    // Back button: code step -> email step. On the details step the email is already
    // confirmed, so going back is blocked.
    BackHandler(enabled = step >= 1) { if (step == 1) vm.editEmail() }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (step < 2) {
                    IconButton(onClick = { if (step == 1) vm.editEmail() else onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                } else {
                    Spacer(Modifier.width(16.dp))
                }
                Text("Create account", style = MaterialTheme.typography.headlineSmall)
            }

            when (step) {
                // ---------- Step 1: email + password ----------
                0 -> {
                    Text("Step 1 of 3: your login", style = MaterialTheme.typography.labelMedium)
                    FormField("Email", vm.regEmail, { vm.regEmail = it },
                        shown(emailError, vm.regEmail), KeyboardType.Email)
                    FormField("Password", vm.regPassword, { vm.regPassword = it },
                        shown(passwordError, vm.regPassword), KeyboardType.Password,
                        isPassword = true, showPassword = showPassword,
                        onTogglePassword = { showPassword = !showPassword })
                    error?.let { ErrorText(it) }
                    Button(
                        onClick = {
                            vm.regSubmitted = true
                            if (emailError == null && passwordError == null) vm.sendCode()
                        },
                        enabled = !isLoading,
                        modifier = Modifier.fillMaxWidth()
                    ) { ButtonLabel(isLoading, "Send code") }
                }

                // ---------- Step 2: enter the code that was emailed ----------
                1 -> {
                    Text("Step 2 of 3: confirm your email", style = MaterialTheme.typography.labelMedium)
                    Text("We sent a code to ${vm.regEmail.trim()}. Enter it below.")
                    FormField("Verification code", vm.regCode,
                        { vm.regCode = it.filter(Char::isDigit).take(6) },
                        null, KeyboardType.Number)
                    OtpExpiryText(otp)
                    vm.notice?.let {
                        Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                    }
                    error?.let { ErrorText(it) }
                    Button(
                        onClick = { vm.verifyCode() },
                        enabled = !isLoading && vm.regCode.length == 6,
                        modifier = Modifier.fillMaxWidth()
                    ) { ButtonLabel(isLoading, "Verify") }
                    TextButton(onClick = { vm.resendCode() }, enabled = !isLoading && otp.resendSeconds == 0) { Text(otp.resendLabel) }
                    TextButton(onClick = { vm.editEmail() }, enabled = !isLoading) { Text("Wrong email? Go back") }
                }

                // ---------- Step 3: your details ----------
                else -> {
                    Text("Step 3 of 3: about you", style = MaterialTheme.typography.labelMedium)
                    FormField("Display name", vm.regName, { vm.regName = it }, shown(nameError, vm.regName))

                    Text("Household size", style = MaterialTheme.typography.titleSmall)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(onClick = { vm.regSize-- }, enabled = vm.regSize > 1) { Text("−") }
                        Text("${vm.regSize} people", style = MaterialTheme.typography.titleMedium)
                        OutlinedButton(onClick = { vm.regSize++ }, enabled = vm.regSize < 20) { Text("+") }
                    }

                    OutlinedTextField(
                        value = vm.regDob,
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
                        label = { Text("Date of birth (optional)") },
                        placeholder = { Text("Select date of birth") },
                        trailingIcon = {
                            IconButton(
                                onClick = { showBirthDatePicker = true },
                                enabled = !isLoading
                            ) {
                                Icon(
                                    Icons.Filled.DateRange,
                                    contentDescription = "Select date of birth"
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (showBirthDatePicker) {
                        RegistrationBirthDateDialog(
                            initial = vm.regDob,
                            onDismiss = { showBirthDatePicker = false },
                            onSave = {
                                vm.regDob = it.orEmpty()
                                showBirthDatePicker = false
                            }
                        )
                    }

                    error?.let { ErrorText(it) }

                    Button(
                        onClick = {
                            vm.regSubmitted = true
                            if (nameError == null && dobError == null) {
                                vm.saveDetails(onVerified)
                            }
                        },
                        enabled = !isLoading,
                        modifier = Modifier.fillMaxWidth()
                    ) { ButtonLabel(isLoading, "Save") }
                }
            }
        }
    }
}

@Composable
private fun ErrorText(message: String) {
    Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun ButtonLabel(isLoading: Boolean, text: String) {
    if (isLoading) CircularProgressIndicator(
        Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary
    ) else Text(text)
}

@Composable
private fun FormField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    error: String?,
    keyboardType: KeyboardType = KeyboardType.Text,
    isPassword: Boolean = false,
    showPassword: Boolean = false,
    onTogglePassword: () -> Unit = {}
) {
    OutlinedTextField(
        value = value, onValueChange = onValueChange,
        label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        visualTransformation = if (isPassword && !showPassword) PasswordVisualTransformation()
        else VisualTransformation.None,
        trailingIcon = if (isPassword) {
            { TextButton(onClick = onTogglePassword) { Text(if (showPassword) "Hide" else "Show") } }
        } else null,
        isError = error != null,
        supportingText = { error?.let { Text(it) } },
        modifier = Modifier.fillMaxWidth()
    )
}

// Date of birth is optional: blank is fine, otherwise a real date, not in the future
private fun dobError(input: String): String? {
    if (input.isBlank()) return null
    if (!input.matches(Regex("\\d{4}-\\d{2}-\\d{2}"))) return "Use format yyyy-MM-dd"
    val format = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
    val date = runCatching { format.parse(input) }.getOrNull() ?: return "Not a valid date"
    return if (date.after(Date())) "Date cannot be in the future" else null
}

internal data class OtpCountdown(val expirySeconds: Int?, val resendSeconds: Int) {
    val expired: Boolean get() = expirySeconds == 0
    val resendLabel: String get() = if (resendSeconds > 0)
        "Resend code in ${formatOtpTime(resendSeconds)}" else "Resend code"
}

private fun formatOtpTime(seconds: Int): String =
    String.format(Locale.US, "%02d:%02d", seconds / 60, seconds % 60)

private fun countdown(sentAt: Long?): OtpCountdown {
    if (sentAt == null) return OtpCountdown(null, 0)
    val elapsed = (SystemClock.elapsedRealtime() - sentAt).coerceAtLeast(0L)
    fun remaining(duration: Long): Int = ((duration - elapsed).coerceAtLeast(0L) + 999L).div(1000L).toInt()
    return OtpCountdown(remaining(300_000L), remaining(60_000L))
}

@Composable
internal fun rememberOtpCountdown(sentAt: Long?): State<OtpCountdown> =
    produceState(initialValue = countdown(sentAt), key1 = sentAt) {
        value = countdown(sentAt)
        while (value.expirySeconds != null && !value.expired) {
            delay(250L)
            value = countdown(sentAt)
        }
    }

@Composable
internal fun OtpExpiryText(otp: OtpCountdown) {
    val seconds = otp.expirySeconds ?: return
    Text(
        if (otp.expired) "Verification code expired. Please request a new code."
        else "Code expires in ${formatOtpTime(seconds)}",
        color = if (otp.expired) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RegistrationBirthDateDialog(
    initial: String?,
    onDismiss: () -> Unit,
    onSave: (String?) -> Unit
) {
    val format = remember {
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
            isLenient = false
        }
    }

    val today = remember {
        SimpleDateFormat("yyyy-MM-dd", Locale.US)
            .format(Date())
    }

    val maxDate = format.parse(today)!!.time

    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial
            ?.takeIf { it.isNotBlank() }
            ?.let {
                runCatching {
                    format.parse(it)?.time
                }.getOrNull()
            }
            ?.takeIf { it <= maxDate },
        yearRange = 1900..today.take(4).toInt(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(
                utcTimeMillis: Long
            ): Boolean {
                return utcTimeMillis <= maxDate
            }
        }
    )

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = state.selectedDateMillis != null,
                onClick = {
                    onSave(
                        state.selectedDateMillis?.let {
                            format.format(Date(it))
                        }
                    )
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { onSave(null) }) {
                    Text("Clear")
                }

                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        }
    ) {
        DatePicker(state = state)
    }
}