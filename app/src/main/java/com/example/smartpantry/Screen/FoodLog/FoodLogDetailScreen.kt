package com.example.smartpantry.Screen.FoodLog

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.smartpantry.model.FoodLog
import com.example.smartpantry.model.costText
import com.example.smartpantry.model.totalText
import java.util.Locale

private val Red = Color(0xFFD32F2F)
private val Green = Color(0xFF2E7D32)

@Composable
fun FoodLogDetailScreen(
    selected: FoodLog,
    history: List<FoodLog>,            // all records of the same food, newest first
    onBack: () -> Unit,
    onEdit: (FoodLog) -> Unit,
    onDelete: (FoodLog) -> Unit
) {

    val consumed = history.count {
        it.type == "Consumed"
    }

    val wasted = history.count {
        it.type == "Wasted"
    }

    val foodLogWastedRecords = history.filter {
        it.type == "Wasted"
    }

    val foodLogTotalCost =
        foodLogWastedRecords.costText()

    val foodLogUnknownCostCount =
        foodLogWastedRecords.count {
            it.wastedCost == null
        }


    Dialog(onDismissRequest = onBack, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                    Text(selected.foodName, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                }

                LazyColumn(
                    Modifier.weight(1f),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                            Row(Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                                Stat("Consumed", "$consumed", Green)
                                Stat("Wasted", "$wasted", Red)
                                Stat("Wasted cost", foodLogTotalCost, Red)
                            }
                        }

                        if (foodLogUnknownCostCount > 0) {

                            Spacer(Modifier.height(6.dp))

                            Text(
                                "$foodLogUnknownCostCount record(s) with unknown cost. " +
                                        "Total includes known costs only.",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Spacer(Modifier.height(6.dp))

                        Text(
                            "History",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp
                        )

                        Text(
                            "Only manual records can be edited or deleted.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    items(
                        history,
                        key = { it.id ?: it.hashCode() }
                    ) { r ->
                        val isWasted = r.type == "Wasted"
                        val accent = if (isWasted) Red else Green
                        Card(
                            Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surface
                            )
                        ) {
                            Row(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(r.date.toString(), fontWeight = FontWeight.Medium, fontSize = 14.sp)

                                    Text(
                                        text = if (r.isAuto) {
                                            if (isWasted) {
                                                "Automatic · Expired inventory"
                                            } else {
                                                "Automatic · Inventory usage"
                                            }
                                        } else {
                                            "Manual" +
                                                    (r.notes?.takeIf { it.isNotBlank() }
                                                        ?.let { " · $it" } ?: "")
                                        },
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )

                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = listOf(r).totalText(),
                                        color = accent,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp
                                    )

                                    if (isWasted) {

                                        Text(
                                            r.wastedCost?.let {
                                                "RM %.2f".format(Locale.US, it)
                                            } ?: "Unknown cost",
                                            color = accent,
                                            fontSize = 12.sp
                                        )
                                    }

                                    Text(
                                        if (isWasted) "Wasted" else "Consumed",
                                        color = accent, fontSize = 11.sp,
                                        modifier = Modifier.clip(RoundedCornerShape(50))
                                            .background(accent.copy(alpha = 0.12f))
                                            .padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                                if (!r.isAuto) {
                                    IconButton(onClick = { onEdit(r) }) { Icon(Icons.Default.Edit, "Edit") }
                                    IconButton(onClick = { onDelete(r) }) { Icon(Icons.Default.Delete, "Delete", tint = Red) }
                                } else {
                                    Spacer(Modifier.width(12.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = color)
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}