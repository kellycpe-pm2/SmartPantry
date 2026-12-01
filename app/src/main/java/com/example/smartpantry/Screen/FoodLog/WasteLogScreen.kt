package com.example.smartpantry.Screen.FoodLog

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.smartpantry.Screen.CommunityScreen.SmartPantrySectionHeader
import com.example.smartpantry.model.FoodLog
import com.example.smartpantry.model.costText
import com.example.smartpantry.model.totalText
import java.time.YearMonth

@Composable
fun WasteLogScreen(
 vm: FoodLogViewModel,
 onBack: () -> Unit,
 onAnalysis: () -> Unit,
 onAdd: (() -> Unit)? = null,
 onEdit: ((FoodLog) -> Unit)? = null
) {
 var adding by remember { mutableStateOf(false) }
 var editing by remember { mutableStateOf<FoodLog?>(null) }
 var deleting by remember { mutableStateOf<FoodLog?>(null) }
 val list = vm.shown
 val c = MaterialTheme.colorScheme

 val consumedRecords = vm.records.filter { it.type == "Consumed" }
 val wastedRecords = vm.records.filter { it.type == "Wasted" }
 val wastedCostText = runCatching { wastedRecords.costText() }
  .getOrElse { "RM ${"%.2f".format(wastedRecords.sumOf { it.wastedCost })}" }

 Scaffold(
  topBar = {
   SmartPantrySectionHeader(
    title = "Usage & waste log",
    showBack = true,
    onBack = onBack
   )
  },
  floatingActionButton = {
   FloatingActionButton(
    onClick = { if (onAdd != null) onAdd() else adding = true },
    modifier = Modifier.padding(bottom = 84.dp)
   ) {
    Icon(Icons.Default.Add, "Add record")
   }
  }
 ) { pad ->
  LazyColumn(
   modifier = Modifier
    .fillMaxSize()
    .padding(pad),
   contentPadding = PaddingValues(18.dp, 8.dp, 18.dp, 124.dp),
   verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
   // Month selector + Analysis button
   item {
    Row(verticalAlignment = Alignment.CenterVertically) {
     IconButton({ vm.changeMonth(-1) }) {
      Icon(Icons.Default.ChevronLeft, "Previous month")
     }
     Text(
      "${vm.month.month} ${vm.month.year}",
      Modifier.weight(1f),
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.Bold
     )
     IconButton({ vm.changeMonth(1) }, enabled = vm.month < YearMonth.now()) {
      Icon(Icons.Default.ChevronRight, "Next month")
     }
     TextButton(onClick = onAnalysis) {
      Text("Analysis")
     }
    }
   }

   // Styled Summary Cards (Consumed vs Wasted)
   item {
    Row(
     Modifier.fillMaxWidth(),
     horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
     SummaryCard(
      title = "Consumed",
      mainValue = consumedRecords.totalText(),
      subValue = "${consumedRecords.size} entries",
      isWasted = false,
      modifier = Modifier.weight(1f)
     )
     SummaryCard(
      title = "Wasted",
      mainValue = "${wastedRecords.totalText()} · $wastedCostText",
      subValue = "${wastedRecords.size} entries",
      isWasted = true,
      modifier = Modifier.weight(1f)
     )
    }
   }

   // Section Title + Filter Chips
   item {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
     Row(
      Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically
     ) {
      Text(
       "Recent entries",
       Modifier.weight(1f),
       style = MaterialTheme.typography.titleMedium,
       fontWeight = FontWeight.Bold
      )
      Text(
       "${list.size} entries",
       style = MaterialTheme.typography.labelMedium,
       color = c.onSurfaceVariant
      )
     }
     Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
      listOf("All", "Consumed", "Wasted").forEach { label ->
       FilterChip(
        selected = vm.typeFilter == label,
        onClick = { vm.changeType(label) },
        label = { Text(label) }
       )
      }
     }
    }
   }

   vm.error?.let { err ->
    item {
     Text(err, color = c.error, style = MaterialTheme.typography.bodySmall)
    }
   }

   if (list.isEmpty()) {
    item {
     Text(
      "No ${if (vm.typeFilter == "All") "usage or waste" else vm.typeFilter.lowercase()} records in this month.",
      color = c.onSurfaceVariant,
      style = MaterialTheme.typography.bodyMedium
     )
    }
   }

   // Styled Entry Cards
   items(list) { r ->
    Surface(
     shape = RoundedCornerShape(14.dp),
     border = BorderStroke(1.dp, c.outlineVariant),
     color = c.surface
    ) {
     Row(
      modifier = Modifier
       .fillMaxWidth()
       .padding(13.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp)
     ) {
      Column(
       modifier = Modifier.weight(1f),
       verticalArrangement = Arrangement.spacedBy(4.dp)
      ) {
       Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
         r.foodName,
         Modifier.weight(1f),
         fontWeight = FontWeight.Bold
        )
        Text(
         "${r.quantity} ${r.unit}",
         fontWeight = FontWeight.SemiBold
        )
       }
       Text(
        "${r.type} · ${r.category} · ${r.date}",
        style = MaterialTheme.typography.bodySmall,
        color = c.onSurfaceVariant
       )
      }
      IconButton(
       onClick = { if (onEdit != null) onEdit(r) else editing = r },
       modifier = Modifier.size(36.dp)
      ) {
       Icon(Icons.Default.Edit, "Edit", modifier = Modifier.size(18.dp))
      }
      IconButton(
       onClick = { deleting = r },
       modifier = Modifier.size(36.dp)
      ) {
       Icon(Icons.Default.Delete, "Delete", modifier = Modifier.size(18.dp))
      }
     }
    }
   }
  }
 }

 if (adding) {
  FoodLogDialog(
   initial = null,
   onDismiss = { adding = false },
   onSave = { vm.save(it) { adding = false } }
  )
 }

 editing?.let { r ->
  FoodLogDialog(
   initial = r,
   onDismiss = { editing = null },
   onSave = { vm.save(it) { editing = null } }
  )
 }

 deleting?.let { r ->
  DeleteDialog(
   onConfirm = { vm.delete(r); deleting = null },
   onCancel = { deleting = null }
  )
 }
}

@Composable
fun SummaryCard(
 title: String,
 mainValue: String,
 subValue: String,
 isWasted: Boolean,
 modifier: Modifier = Modifier
) {
 val c = MaterialTheme.colorScheme
 Surface(
  modifier = modifier,
  shape = RoundedCornerShape(16.dp),
  color = if (isWasted) c.surfaceContainerLow else c.primaryContainer
 ) {
  Column(
   modifier = Modifier.padding(14.dp),
   verticalArrangement = Arrangement.spacedBy(6.dp)
  ) {
   Text(title, fontWeight = FontWeight.Bold)
   Text(
    mainValue,
    style = MaterialTheme.typography.titleMedium,
    fontWeight = FontWeight.Bold
   )
   Text(
    subValue,
    style = MaterialTheme.typography.bodySmall,
    color = c.onSurfaceVariant
   )
  }
 }
}

@Composable
fun DeleteDialog(onConfirm: () -> Unit, onCancel: () -> Unit) {
 AlertDialog(
  onDismissRequest = onCancel,
  text = { Text("Delete this record? This action cannot be undone.") },
  confirmButton = { TextButton(onConfirm) { Text("Delete") } },
  dismissButton = { TextButton(onCancel) { Text("Cancel") } }
 )
}