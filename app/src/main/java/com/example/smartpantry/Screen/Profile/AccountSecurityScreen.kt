package com.example.smartpantry.Screen.Profile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.smartpantry.model.User
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.net.Uri
import androidx.compose.material.icons.filled.PersonOff
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.example.smartpantry.hardware.rememberCameraCapture
import com.example.smartpantry.hardware.rememberGalleryPicker
import com.example.smartpantry.ui.theme.ImageInput


private enum class Field { NAME, HOUSEHOLD, DOB, PHONE, EMAIL }
private data class FieldRow(val label: String, val value: String, val field: Field?)

private val EMAIL_REGEX = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")

@Composable
fun AccountSecurityScreen(
    profile: User,
    onSave: (User) -> Unit,
    onChangeEmail: (String) -> Unit,   // separate on purpose: email lives in Supabase Auth, not the profile table
    onChangePassword: () -> Unit,
    onDeactivateAccount: (String) -> Unit,
    isDeactivating: Boolean,
    deactivationError: String?,
    onClearDeactivationError: () -> Unit,
    onBack: () -> Unit,
    onAvatarPicked: (Uri) -> Unit,
) {
    var current by remember(profile) { mutableStateOf(profile) }
    var editing by remember { mutableStateOf<Field?>(null) }
    var showDeactivateConfirm by remember { mutableStateOf(false) }
    var deactivationPassword by remember { mutableStateOf("") }
    var deactivationPasswordVisible by remember { mutableStateOf(false) }

    var showSource by remember { mutableStateOf(false) }
    val pickGallery = rememberGalleryPicker { uri -> onAvatarPicked(uri) }
    val pickCamera = rememberCameraCapture { uri -> onAvatarPicked(uri) }

    fun save(updated: User) {
        current = updated
        onSave(updated)
        editing = null
    }

    val profileRows = listOf(
        FieldRow("Name", current.displayName, Field.NAME),
        FieldRow("Household size", current.householdSize.toString(), Field.HOUSEHOLD),
        FieldRow("Date of birth", current.dateOfBirth ?: "Not set", Field.DOB),
    )

    val securityRows = listOf(
        FieldRow("Phone", current.phoneNo, Field.PHONE),
        FieldRow("Email", current.email, Field.EMAIL)
    )

    // Surface = theme background + theme text colour (light AND dark mode)
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Text("Account & Security", style = MaterialTheme.typography.headlineSmall)
            }

            LazyColumn(Modifier.weight(1f)) {
                item {
                    Column(
                        Modifier.fillMaxWidth().padding(top = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        ImageInput(imagePath = current.avatarUrl, onClick = { showSource = true })
                        TextButton(onClick = { showSource = true }) { Text("Change photo") }
                    }
                }
                item { SectionTitle("Profile") }
                items(profileRows, key = { it.label }) { row ->
                    SettingRow(row.label, row.value, clickable = row.field != null) {
                        editing = row.field
                    }
                    HorizontalDivider()
                }

                item { SectionTitle("Security", topPadding = 56.dp) }
                items(securityRows, key = { it.label }) { row ->
                    SettingRow(row.label, row.value, clickable = row.field != null) {
                        editing = row.field
                    }
                    HorizontalDivider()
                }
                item {
                    SettingRow("Change Password", onClick = onChangePassword)
                    HorizontalDivider()
                }
                item {
                    DeactivateRow {
                        deactivationPassword = ""
                        deactivationPasswordVisible = false
                        onClearDeactivationError()
                        showDeactivateConfirm = true
                    }
                    HorizontalDivider()
                }
            }
        }
    }

    when (editing) {
        Field.NAME -> TextFieldDialog(
            title = "Name",
            initial = current.displayName,
            validate = { if (it.trim().length !in 3..20) "Name must be 3 to 20 characters" else null },
            onDismiss = { editing = null },
            onConfirm = { save(current.copy(displayName = it.trim())) }
        )

        Field.PHONE -> TextFieldDialog(
            title = "Phone",
            initial = current.phoneNo,
            keyboardType = KeyboardType.Phone,
            validate = { if (!it.matches(Regex("\\d{9,11}"))) "Phone must be 9 to 11 digits" else null },
            onDismiss = { editing = null },
            onConfirm = { save(current.copy(phoneNo = it)) }
        )

        Field.EMAIL -> TextFieldDialog(
            title = "Email",
            initial = current.email,
            keyboardType = KeyboardType.Email,
            note = "We'll send a confirmation link to the new email.",
            validate = { if (!it.trim().matches(EMAIL_REGEX)) "Enter a valid email" else null },
            onDismiss = { editing = null },
            onConfirm = {
                val newEmail = it.trim().lowercase()
                if (newEmail != current.email.lowercase()) onChangeEmail(newEmail)
                editing = null
            }
        )

        Field.DOB -> TextFieldDialog(
            title = "Date of birth",
            initial = current.dateOfBirth ?: "",
            hint = "yyyy-MM-dd",
            validate = ::dobError,
            onDismiss = { editing = null },
            onConfirm = { save(current.copy(dateOfBirth = it.ifBlank { null })) }
        )

        Field.HOUSEHOLD -> TextFieldDialog(
            title = "Household size",
            initial = current.householdSize.toString(),
            keyboardType = KeyboardType.Number,
            validate = { if (it.isNotBlank() && it.toIntOrNull() !in 1..20) "Enter a number from 1 to 20" else null },
            onDismiss = { editing = null },
            onConfirm = { save(current.copy(householdSize = it.toInt())) }
        )

        null -> Unit
    }

    if (showDeactivateConfirm) {
        AlertDialog(
            onDismissRequest = {
                if (!isDeactivating) {
                    showDeactivateConfirm = false
                    deactivationPassword = ""
                    onClearDeactivationError()
                }
            },
            title = {
                Text("Deactivate account?")
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        "Deactivating your account will prevent you " +
                                "from accessing SmartPantry. Your personal data " +
                                "and published content will be retained. " +
                                "Please contact the administrator to reactivate " +
                                "your account."
                    )

                    OutlinedTextField(
                        value = deactivationPassword,
                        onValueChange = {
                            deactivationPassword = it
                            onClearDeactivationError()
                        },
                        label = { Text("Current password") },
                        singleLine = true,
                        enabled = !isDeactivating,
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password
                        ),
                        visualTransformation =
                            if (deactivationPasswordVisible)
                                VisualTransformation.None
                            else
                                PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(
                                enabled = !isDeactivating,
                                onClick = {
                                    deactivationPasswordVisible =
                                        !deactivationPasswordVisible
                                }
                            ) {
                                Icon(
                                    imageVector =
                                        if (deactivationPasswordVisible)
                                            Icons.Filled.VisibilityOff
                                        else
                                            Icons.Filled.Visibility,
                                    contentDescription =
                                        if (deactivationPasswordVisible)
                                            "Hide password"
                                        else
                                            "Show password"
                                )
                            }
                        },
                        isError = deactivationError != null
                    )

                    deactivationError?.let { message ->
                        Text(
                            text = message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    if (isDeactivating) {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth()
                        )

                        Text(
                            "Deactivating account...",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !isDeactivating &&
                            deactivationPassword.isNotBlank(),
                    onClick = {
                        onDeactivateAccount(deactivationPassword)
                    }
                ) {
                    Text(
                        "Deactivate",
                        color = if (!isDeactivating &&
                            deactivationPassword.isNotBlank()
                        ) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurface.copy(
                            alpha = 0.38f
                        )
                    )
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isDeactivating,
                    onClick = {
                        showDeactivateConfirm = false
                        deactivationPassword = ""
                        onClearDeactivationError()
                    }
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showSource) {
        AlertDialog(
            onDismissRequest = { showSource = false },
            title = { Text("Change photo") },
            text = {
                Column {
                    TextButton(onClick = {
                        showSource = false; pickCamera()
                    }) { Text("Take photo") }
                    TextButton(onClick = {
                        showSource = false; pickGallery()
                    }) { Text("Choose from gallery") }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showSource = false }) { Text("Cancel") } }
        )
    }
}
@Composable
private fun SectionTitle(text: String, topPadding: Dp = 24.dp) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 24.dp, top = topPadding, bottom = 8.dp)
    )
}

@Composable
private fun SettingRow(
    label: String,
    value: String = "",
    clickable: Boolean = true,
    onClick: () -> Unit = {}
) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (clickable) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, Modifier.weight(1f))
        Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (clickable) {
            Spacer(Modifier.width(8.dp))
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DeactivateRow(onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Filled.PersonOff,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error
        )
        Spacer(Modifier.width(12.dp))
        Text(
            "Deactivate Account",
            color = MaterialTheme.colorScheme.error
        )
    }
}

// ---------- Dialogs ----------
@Composable
private fun TextFieldDialog(
    title: String,
    initial: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    hint: String = "",
    note: String? = null,   // grey helper text shown while there is no error
    validate: (String) -> String?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember { mutableStateOf(initial) }
    val error = validate(text)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(hint) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                isError = error != null,
                supportingText = {
                    val message = error ?: note
                    if (message != null) Text(message)
                }
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text) }, enabled = error == null) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}



// ---------- Validation (birth date will prob change later to maybe calander)----------
private fun dobError(input: String): String? {
    if (input.isBlank()) return null // optional
    if (!input.matches(Regex("\\d{4}-\\d{2}-\\d{2}"))) return "Use format yyyy-MM-dd"
    val format = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
    val date = runCatching { format.parse(input) }.getOrNull() ?: return "Not a valid date"
    return if (date.after(Date())) "Date cannot be in the future" else null
}
