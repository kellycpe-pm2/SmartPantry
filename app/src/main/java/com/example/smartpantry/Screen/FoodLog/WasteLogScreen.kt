package com.example.smartpantry.Screen.FoodLog

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.smartpantry.Screen.CommunityScreen.SmartPantrySectionHeader
import com.example.smartpantry.model.FoodLog
import com.example.smartpantry.model.costText
import com.example.smartpantry.model.totalText
import java.time.YearMonth
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WasteLogScreen(
 vm: FoodLogViewModel,
 onBack: () -> Unit,
 onAnalysis: () -> Unit,
 onAdd: () -> Unit,
 onEdit: (FoodLog) -> Unit
) {
 var deleting by remember { mutableStateOf<FoodLog?>(null) }
 var viewing by remember { mutableStateOf<FoodLog?>(null) }

 LaunchedEffect(Unit) { vm.loadMonth() }
 val list = vm.shown
 val c = MaterialTheme.colorScheme

 val foodLogGroupedRecords = list
  .groupBy {
   it.foodName.trim().lowercase(Locale.ROOT)
  }
  .toList()
  .sortedByDescending { (_, records) ->
   records.maxOf { it.date }
  }


 val consumedRecords = vm.records.filter { it.type == "Consumed" }
 val wastedRecords = vm.records.filter { it.type == "Wasted" }
 val wastedCostText = wastedRecords.costText()

 Scaffold(
  topBar = {
   SmartPantrySectionHeader(
    title = "Usage & waste log",
    showBack = false,
    onBack = null
   )
  },
  floatingActionButton = {
   FloatingActionButton(
    onClick = onAdd,
    modifier = Modifier.padding(bottom = 84.dp),
    containerColor = c.primary,
    contentColor = c.onPrimary,
    shape = CircleShape
   ) {
    Icon(Icons.Default.Add, "Add record")
   }
  }
 ) { pad ->
  PullToRefreshBox(
   isRefreshing = vm.refreshing || vm.foodLogIsSyncing,
   onRefresh = { vm.refresh() },
   modifier = Modifier.fillMaxSize().padding(pad)
  ) {
   LazyColumn(
    modifier = Modifier
     .fillMaxSize(),
    contentPadding = PaddingValues(18.dp, 8.dp, 18.dp, 124.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp)
   ) {
    item {
     FoodLogOfflineBanner(vm)
    }

    // Month & Weekly selector + Analysis button
    item {
     val monday = remember { LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }
     val fmt = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
     Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Surface(
       shape = RoundedCornerShape(16.dp),
       color = c.surfaceContainerLow,
       border = BorderStroke(1.dp, c.outlineVariant),
       modifier = Modifier.fillMaxWidth()
      ) {
       Row(Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf("Week" to "This week", "Month" to "Monthly").forEach { (key, label) ->
         val on = vm.period == key
         Box(
          Modifier
           .weight(1f)
           .clip(RoundedCornerShape(12.dp))
           .background(if (on) Color(0xFFB8E7E7) else Color.Transparent)
           .clickable { vm.changePeriod(key) }
           .padding(vertical = 10.dp),
          contentAlignment = Alignment.Center
         ) {
          Text(
           label,
           fontWeight = FontWeight.SemiBold,
           color = if (on) Color(0xFF0B2B2D) else c.onSurface
          )
         }
        }
       }
      }
      if (vm.period == "Month") {
       Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        IconButton({ vm.changeMonth(-1) }) { Icon(Icons.Default.ChevronLeft, "Previous month") }
        Text("${vm.month.month} ${vm.month.year}", Modifier.widthIn(min = 160.dp), textAlign = TextAlign.Center,
         style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        IconButton({ vm.changeMonth(1) }, enabled = vm.month < YearMonth.now()) { Icon(Icons.Default.ChevronRight, "Next month") }
       }
      } else {
       Text("${monday.format(fmt)} – Today", Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
      }
      OutlinedButton(onClick = onAnalysis, modifier = Modifier.fillMaxWidth()) {
       Icon(Icons.Default.BarChart, null, Modifier.size(18.dp))
       Spacer(Modifier.width(8.dp))
       Text("View analysis")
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
       title = "Consumed (${vm.period.lowercase()})",
       mainValue = consumedRecords.totalText(),
       subValue = "${consumedRecords.size} entries",
       isWasted = false,
       selected = vm.typeFilter == "Consumed",
       onClick = { vm.changeType(if (vm.typeFilter == "Consumed") "All" else "Consumed") },
       modifier = Modifier.weight(1f)
      )
      SummaryCard(
       title = "Wasted (${vm.period.lowercase()})",
       mainValue = wastedRecords.totalText(),
       subValue = "$wastedCostText · ${wastedRecords.size} entries",
       isWasted = true,
       selected = vm.typeFilter == "Wasted",
       onClick = { vm.changeType(if (vm.typeFilter == "Wasted") "All" else "Wasted") },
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
        "Food items",
        Modifier.weight(1f),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold
       )
       Text(
        "${foodLogGroupedRecords.size} items",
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

    item {
     Text(
      "Tap a food item to view its history",
      style = MaterialTheme.typography.bodySmall,
      color = c.onSurfaceVariant
     )
    }

    if (list.isEmpty()) {
     item {
      Text(
       "No ${if (vm.typeFilter == "All") "usage or waste" else vm.typeFilter.lowercase()} records in this ${vm.period.lowercase()}.",
       color = c.onSurfaceVariant,
       style = MaterialTheme.typography.bodyMedium
      )
     }
    }

    // Grouped food cards: tap to view individual record history

    items(
     foodLogGroupedRecords,
     key = { it.first }
    ) { (_, foodLogGroup) ->

     val foodLogLatest = foodLogGroup.maxByOrNull {
      it.date
     } ?: foodLogGroup.first()

     val foodLogConsumed = foodLogGroup.filter {
      it.type == "Consumed"
     }

     val foodLogWasted = foodLogGroup.filter {
      it.type == "Wasted"
     }

     val foodLogCategories = foodLogGroup
      .map { it.category }
      .distinct()
      .joinToString(" · ")

     Surface(
      onClick = { viewing = foodLogLatest },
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
        verticalArrangement = Arrangement.spacedBy(6.dp)
       ) {

        Text(
         foodLogLatest.foodName,
         fontWeight = FontWeight.Bold,
         style = MaterialTheme.typography.titleMedium
        )

        Text(
         foodLogCategories,
         style = MaterialTheme.typography.bodySmall,
         color = c.onSurfaceVariant
        )

        if (foodLogConsumed.isNotEmpty()) {

         Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement =
           Arrangement.spacedBy(8.dp)
         ) {

          Text(
           "Consumed",
           modifier = Modifier.weight(1f),
           color = c.primary,
           style = MaterialTheme.typography.bodySmall
          )

          Text(
           foodLogConsumed.totalText(),
           fontWeight = FontWeight.SemiBold,
           style = MaterialTheme.typography.bodyMedium
          )
         }
        }

        if (foodLogWasted.isNotEmpty()) {

         Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement =
           Arrangement.spacedBy(8.dp)
         ) {

          Text(
           "Wasted",
           modifier = Modifier.weight(1f),
           color = c.error,
           style = MaterialTheme.typography.bodySmall
          )

          Text(
           foodLogWasted.totalText(),
           fontWeight = FontWeight.SemiBold,
           style = MaterialTheme.typography.bodyMedium
          )
         }

         Text(
          "Waste cost: ${foodLogWasted.costText()}",
          color = c.error,
          style = MaterialTheme.typography.bodySmall
         )

         val foodLogUnknownCosts =
          foodLogWasted.count {
           it.wastedCost == null
          }

         if (foodLogUnknownCosts > 0) {

          Text(
           "$foodLogUnknownCosts record(s) " +
                   "with unknown cost",
           style = MaterialTheme.typography.bodySmall,
           color = c.onSurfaceVariant
          )
         }
        }

        HorizontalDivider(
         color = c.outlineVariant
        )

        Text(
         "${foodLogGroup.size} record(s) · " +
                 "Last recorded ${foodLogLatest.date}",
         style = MaterialTheme.typography.labelSmall,
         color = c.onSurfaceVariant
        )
       }

       Icon(
        Icons.Default.ChevronRight,
        contentDescription = "View history",
        tint = c.onSurfaceVariant
       )
      }
     }
    }
   }
  }
 }


 viewing?.let { r ->

  val foodLogHistory = vm.records
   .filter {
    it.foodName.trim().equals(
     r.foodName.trim(),
     ignoreCase = true
    )
   }
   .sortedWith(
    compareByDescending<FoodLog> { it.date }
     .thenByDescending { it.createdAt.orEmpty() }
     .thenByDescending { it.id ?: 0L }
   )

  if (foodLogHistory.isNotEmpty()) {

   FoodLogDetailScreen(
    selected = foodLogHistory.first(),
    history = foodLogHistory,
    onBack = { viewing = null },
    onEdit = { rec ->
     viewing = null
     onEdit(rec)
    },
    onDelete = { rec ->
     deleting = rec
    }
   )

  } else {

   LaunchedEffect(r) {
    viewing = null
   }
  }
 }


 deleting?.let { r ->
  DeleteDialog(
   onConfirm = { vm.delete(r); deleting = null },
   onCancel = { deleting = null }
  )
 }
}

@Composable
private fun SheetCard(title: String, content: @Composable ColumnScope.() -> Unit) {
 val c = MaterialTheme.colorScheme
 Surface(
  shape = RoundedCornerShape(20.dp),
  color = c.surfaceContainerLow,
  border = BorderStroke(1.dp, c.outlineVariant),
  modifier = Modifier.fillMaxWidth()
 ) {
  Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
   Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = c.primary)
   content()
  }
 }
}
@Composable
private fun DetailRow(label: String, value: String) {
 Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
  Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
  Text(value, fontWeight = FontWeight.Medium)
 }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SummaryCard(
 title: String,
 mainValue: String,
 subValue: String,
 isWasted: Boolean,
 modifier: Modifier = Modifier,
 selected: Boolean = false,
 onClick: () -> Unit = {}
) {
 val c = MaterialTheme.colorScheme
 Surface(
  onClick = onClick,
  modifier = modifier,
  shape = RoundedCornerShape(16.dp),
  color = if (isWasted) c.surfaceContainerLow else c.primaryContainer,
  border = if (selected) BorderStroke(2.dp, if (isWasted) c.error else c.primary) else null
 ) {
  Column(
   modifier = Modifier.padding(14.dp),
   verticalArrangement = Arrangement.spacedBy(6.dp)
  ) {
   Text(title, fontWeight = FontWeight.Bold)
   Text(
    mainValue,
    style = MaterialTheme.typography.titleMedium,
    fontWeight = FontWeight.Bold,
    maxLines = 1,
    softWrap = false,
    overflow = TextOverflow.Ellipsis
   )
   Text(subValue, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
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