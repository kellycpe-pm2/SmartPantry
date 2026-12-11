package com.example.smartpantry.Screen.Admin

import coil.compose.AsyncImage
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.smartpantry.viewmodel.AdminViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminUserDetailScreen(
    userId: String,
    vm: AdminViewModel,
    onBack: () -> Unit,
    onRecipes: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme

    LaunchedEffect(userId) {
        vm.open(userId)
    }

    val user = vm.selected?.takeIf {
        it.userId == userId
    }

    var showConfirm by remember(userId) {
        mutableStateOf(false)
    }

    Scaffold(
        containerColor = scheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "User Detail",
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = scheme.background
                )
            )
        }
    ) { padding ->

        when {
            vm.isDetailLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }

            user == null -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        vm.detailError ?: "User details unavailable.",
                        textAlign = TextAlign.Center
                    )

                    Spacer(Modifier.height(12.dp))

                    Button(onClick = { vm.open(userId) }) {
                        Text("Retry")
                    }
                }
            }

            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(horizontal = 16.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        // User profile header
                        AdminDetailHeader(user)

                        // Account overview
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = scheme.surface
                            ),
                            border = BorderStroke(
                                1.dp,
                                scheme.outlineVariant
                            )
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement =
                                    Arrangement.spacedBy(16.dp)
                            ) {
                                Text(
                                    "Account overview",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )

                                AdminDetailRow(
                                    label = "User code",
                                    value = user.userCode
                                )

                                AdminDetailRow(
                                    label = "Member since",
                                    value = adminDate(user.createdAt)
                                )

                                AdminDetailRow(
                                    label = "Date of birth",
                                    value = adminDate(user.dateOfBirth)
                                )

                                AdminDetailRow(
                                    label = "Household size",
                                    value = user.householdSize?.let {
                                        if (it == 1) "1 person"
                                        else "$it people"
                                    } ?: "Not provided"
                                )

                                HorizontalDivider(
                                    color = scheme.outlineVariant
                                )

                                AdminDetailRow(
                                    label = "Account status",
                                    value = if (user.isActive)
                                        "Active" else "Inactive"
                                )
                                HorizontalDivider()
                                AdminDetailRow("Food records", user.foodCount.toString())
                                AdminDetailRow("Recipes", user.recipeCount.toString())
                                AdminDetailRow("Reviews", user.reviewCount.toString())
                            }
                        }

                        Text(
                            text = if (user.isActive) {
                                "Deactivating pauses access without " +
                                        "removing the member's records or recipes."
                            } else {
                                "This account is currently deactivated. " +
                                        "Reactivating restores access to the account."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )

                        vm.error?.let { message ->
                            Text(
                                message,
                                color = scheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }

                    // Account management actions
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(vertical = 16.dp),
                        verticalArrangement =
                            Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showConfirm = true },
                            enabled = !vm.statusUpdating,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(
                                1.dp,
                                if (user.isActive)
                                    scheme.error.copy(alpha = 0.5f)
                                else scheme.primary
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = if (user.isActive)
                                    scheme.error
                                else scheme.primary
                            )
                        ) {
                            Text(
                                if (user.isActive)
                                    "Deactivate User"
                                else "Reactivate User",
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        // Connected in the User Recipes step
                        Button(
                            onClick = onRecipes,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text(
                                "View Recipes",
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                // Confirmation dialogue
                if (showConfirm) {
                    val verb = if (user.isActive)
                        "Deactivate" else "Reactivate"

                    AlertDialog(
                        onDismissRequest = {
                            showConfirm = false
                        },
                        title = {
                            Text("$verb user?")
                        },
                        text = {
                            Text(
                                if (user.isActive) {
                                    "${user.displayName} will no longer " +
                                            "be able to access SmartPantry. " +
                                            "Their existing data will be retained."
                                } else {
                                    "${user.displayName} will be able " +
                                            "to access SmartPantry again."
                                }
                            )
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    showConfirm = false
                                    vm.setActive(!user.isActive)
                                },
                                colors = ButtonDefaults.textButtonColors(
                                    contentColor = if (user.isActive)
                                        scheme.error
                                    else scheme.primary
                                )
                            ) {
                                Text(verb)
                            }
                        },
                        dismissButton = {
                            TextButton(
                                onClick = {
                                    showConfirm = false
                                }
                            ) {
                                Text("Cancel")
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun AdminDetailHeader(user: AdminUserDetail) {
    val scheme = MaterialTheme.colorScheme

    val initials = user.displayName
        .trim()
        .split(" ")
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") {
            it.first().uppercase()
        }
        .ifBlank { "U" }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .clip(CircleShape)
                .background(scheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            if (!user.avatar.isNullOrBlank()) AsyncImage(model = user.avatar, contentDescription = "Profile picture", modifier = Modifier.fillMaxSize().clip(CircleShape), contentScale = androidx.compose.ui.layout.ContentScale.Crop) else Text(
                initials,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onPrimaryContainer
            )
        }

        Text(
            user.displayName,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )

        Text(
            user.email,
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        Surface(
            shape = RoundedCornerShape(50),
            color = if (user.isActive)
                scheme.primaryContainer
            else scheme.surfaceVariant
        ) {
            Text(
                if (user.isActive) "Active" else "Inactive",
                modifier = Modifier.padding(
                    horizontal = 14.dp,
                    vertical = 5.dp
                ),
                style = MaterialTheme.typography.labelMedium,
                color = if (user.isActive)
                    scheme.onPrimaryContainer
                else scheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AdminDetailRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Text(
            value,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.End
        )
    }
}

private fun adminDate(value: String?): String = value?.let { runCatching { java.time.LocalDate.parse(it.take(10)).format(java.time.format.DateTimeFormatter.ofPattern("dd MMM yyyy", java.util.Locale.UK)) }.getOrDefault(it.take(10)) } ?: "Not provided"
