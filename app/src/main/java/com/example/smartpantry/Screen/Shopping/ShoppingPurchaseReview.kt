package com.example.smartpantry.Screen.Shopping


import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.smartpantry.core.PurchaseReviewRules
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

private fun reviewAmount(quantity: Double, unit: String): String {
    val compact = quantity>0 && quantity<1 && unit in listOf("kg","L")
    val value=if(compact) quantity.toBigDecimal().multiply(1000.toBigDecimal()).stripTrailingZeros().toPlainString() else formatQuantity(quantity)
    return "$value ${if(compact) (if(unit=="kg") "g" else "mL") else unit}"
}

internal data class ReviewSuggestion(
    val item: ListItem, val stock: Double, val buy: Double, val expiring: Double,
    val urgent: Double, val expired: Int, val batches: List<PantryBatch>,
    val differentUnit: Boolean, val possibleDuplicate: Boolean, val fingerprint: String
)
internal val ReviewSuggestion.needsReview: Boolean
    get() = buy + 0.0000001 < item.quantity || differentUnit || possibleDuplicate || expiring>0 || expired>0
internal fun reviewCountLabel(count: Int): String =
    "$count ${if (count == 1) "item" else "items"} worth reviewing"
internal fun buildReviewSuggestions(items: List<ListItem>, batches: List<PantryBatch>): List<ReviewSuggestion> {
    val byId=items.associateBy { it.id }
    return PurchaseReviewRules.calculate(
        items.map { PurchaseReviewRules.Item(it.id,it.ingredientId,it.name,it.plannedQuantity,it.quantity,it.unit) },
        batches.map { PurchaseReviewRules.Batch(it.batchId,it.ingredientId,it.name,it.quantity,it.unit,it.expiry) },
        LocalDate.now(ZoneId.of("Asia/Kuala_Lumpur"))
    ).map { r -> ReviewSuggestion(byId.getValue(r.item.id),r.stock,r.buy,r.soon,r.urgent,r.expired,
        r.batches.map { PantryBatch(it.name,it.quantity,it.unit,it.expiry,batchId=it.id,ingredientId=it.ingredientId) },
        r.manual,r.possibleDuplicate,r.fingerprint) }
}

@Composable
internal fun ShoppingReview(
    suggestions: List<ReviewSuggestion>,
    handled: Set<Long>,
    stockKnown: Boolean, checking: Boolean, stale: Boolean, lastUpdated: Long,
    onEdit: (ListItem) -> Unit,
    onKeep: (Long) -> Unit,
    onChange: (ListItem, Double) -> Unit,
    onRemove: (ListItem) -> Unit
) {
    var showUnchanged by remember { mutableStateOf(false) }
    var removal by remember { mutableStateOf<ListItem?>(null) }
    var adjustment by remember { mutableStateOf<ReviewSuggestion?>(null) }
    val pending = suggestions.filter {
        it.item.id !in handled && it.needsReview
    }.sortedBy { it.buy == 0.0 }
    val unchanged = suggestions.filter { it !in pending && it.item.id !in handled }
    val colors = MaterialTheme.colorScheme
    val warningBackground=if(colors.background.luminance()<0.5f)Color(0xFF463719) else Color(0xFFFFF4D8)
    val warningText=if(colors.background.luminance()<0.5f)Color(0xFFFFE0A2) else Color(0xFF795410)

    Text("Compare your shopping list with usable pantry stock to avoid buying more than you need.", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
    if(!stockKnown) {
        Text(if(checking) "Checking your pantry…" else "Pantry stock is unavailable. Pull down to retry.")
        return
    }
    if(stale) {
        val stamp=if(lastUpdated>0) java.time.format.DateTimeFormatter.ofPattern("d MMM, HH:mm",Locale.ENGLISH).withZone(ZoneId.of("Asia/Kuala_Lumpur")).format(Instant.ofEpochMilli(lastUpdated)) else "your last successful refresh"
        Text("Saved pantry snapshot from $stamp. Latest stock could not be confirmed. Check availability before changing your list.",style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
    }
    ShoppingPanel(tinted = true) {
        Text(if(checking) "Checking pantry…" else if (pending.isEmpty()) "No purchase review" else reviewCountLabel(pending.size),
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
    if(handled.isNotEmpty()) Text("${handled.size} reviewed for this list and pantry snapshot",style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
    if (pending.isNotEmpty()) {
        Text("Suggested changes", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    }
    pending.forEach { suggestion ->
        val item=suggestion.item
        key(item.id) {
            var showBatches by rememberSaveable { mutableStateOf(false) }
            Surface(shape=RoundedCornerShape(20.dp),border=BorderStroke(1.dp,colors.outlineVariant),color=colors.surface) {
                Column(Modifier.fillMaxWidth().padding(14.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                        FoodThumbnail(item,76)
                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(7.dp)) {
                            Text(item.name,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
                            Surface(shape=RoundedCornerShape(10.dp),color=colors.primaryContainer) {
                                Text(when {
                                    suggestion.differentUnit -> "Check package sizes and units"
                                    suggestion.buy==0.0 -> "You may be able to remove this item"
                                    suggestion.buy + 0.0000001 < item.quantity -> "Keep only ${reviewAmount(suggestion.buy,item.unit)} on your list"
                                    suggestion.possibleDuplicate -> "Check a possible duplicate ingredient"
                                    suggestion.expiring>0 -> "Use your pantry stock first"
                                    else -> "Expired stock is excluded"
                                },
                                    Modifier.padding(9.dp,6.dp),style=MaterialTheme.typography.titleSmall,fontWeight=FontWeight.Bold,color=colors.onPrimaryContainer)
                            }
                            Text("Planned: ${reviewAmount(item.plannedQuantity,item.unit)} · Available: ${reviewAmount(suggestion.stock,item.unit)}",style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
                            if(!suggestion.differentUnit) Text("Suggested list amount: ${reviewAmount(suggestion.buy,item.unit)}",style=MaterialTheme.typography.bodySmall,fontWeight=FontWeight.SemiBold)
                            if(suggestion.stock>item.plannedQuantity) Text("${reviewAmount(suggestion.stock-item.plannedQuantity,item.unit)} more than this plan needs. Use existing stock to avoid waste.",style=MaterialTheme.typography.bodySmall,color=colors.primary)
                            if(suggestion.differentUnit) Text("Some pantry units cannot be converted. Check stock manually.",style=MaterialTheme.typography.bodySmall)
                            if(suggestion.possibleDuplicate) Text("A similar name has a different ingredient ID. It has not been counted.",style=MaterialTheme.typography.bodySmall)
                            if(suggestion.expired>0) Text("${suggestion.expired} expired batch(es) excluded.",style=MaterialTheme.typography.bodySmall,color=colors.error)
                        }
                    }
                    if(suggestion.expiring>0) Surface(shape=RoundedCornerShape(10.dp),color=if(suggestion.urgent>0)colors.errorContainer else warningBackground) {
                        Row(Modifier.padding(10.dp),horizontalArrangement=Arrangement.spacedBy(7.dp),verticalAlignment=Alignment.Top) {
                            val tone=if(suggestion.urgent>0)colors.onErrorContainer else warningText
                            Icon(if(suggestion.urgent>0)Icons.Default.WarningAmber else Icons.Default.Schedule,null,Modifier.size(18.dp),tint=tone)
                            Column(verticalArrangement=Arrangement.spacedBy(3.dp)) {
                                val today=LocalDate.now(ZoneId.of("Asia/Kuala_Lumpur"))
                                val firstExpiry=suggestion.batches.filter{it.ingredientId==item.ingredientId && it.quantity>0 && !it.expiry.isBefore(today)}.minOfOrNull{it.expiry}
                                Text(when(firstExpiry){today->"Expires today — use existing batch first";today.plusDays(1)->"Expires tomorrow — use existing batch first";else->"Expires within 3 days — use existing batch first"},style=MaterialTheme.typography.labelLarge,fontWeight=FontWeight.Bold,color=tone)
                                Text("${reviewAmount(suggestion.expiring,item.unit)} expires within 3 days.${if(suggestion.urgent>0) " ${reviewAmount(suggestion.urgent,item.unit)} expires today or tomorrow." else ""} Reduce buying only if you can use it in time.",style=MaterialTheme.typography.bodySmall,color=tone)
                            }
                        }
                    }
                    if(suggestion.batches.isNotEmpty()) {
                        FilledTonalButton(onClick={showBatches=!showBatches},modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(12.dp)) {
                            Icon(Icons.Default.Inventory2,null,Modifier.size(20.dp));Spacer(Modifier.width(8.dp))
                            Text("${suggestion.batches.size} pantry batches",Modifier.weight(1f));ShoppingActionIcon(expanded=showBatches)
                        }
                        if(showBatches) suggestion.batches.forEach { batch ->
                            Column(verticalArrangement=Arrangement.spacedBy(3.dp)) {
                            if(batch.ingredientId!=item.ingredientId) Text("${batch.name} · different ingredient ID (not counted)",style=MaterialTheme.typography.labelSmall,color=colors.onSurfaceVariant)
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) { Text("${formatQuantity(batch.quantity)} ${batch.unit}",style=MaterialTheme.typography.bodySmall);Text(if(batch.expiry.isBefore(LocalDate.now(ZoneId.of("Asia/Kuala_Lumpur")))) "Expired · ${batch.expiry}" else "Expires ${batch.expiry}",style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant) }
                            }
                        }
                    }
                    if(suggestion.differentUnit || suggestion.possibleDuplicate) {
                        OutlinedButton(onClick={onEdit(item)},enabled=!checking,modifier=Modifier.fillMaxWidth()) { Text("Edit quantity or ingredient") }
                    }
                    if(!suggestion.differentUnit && suggestion.buy + 0.0000001 < item.quantity) {
                        Button(onClick={if(suggestion.buy==0.0)removal=item else adjustment=suggestion},enabled=!checking,modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(12.dp)) {
                            Text(if(suggestion.buy==0.0) "Remove from list" else "Change list to ${reviewAmount(suggestion.buy,item.unit)}")
                        }
                    }
                    OutlinedButton(onClick={onKeep(item.id)},enabled=!checking,modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(12.dp)) { Text("Keep current amount") }
                }
            }
        }
    }
    if(pending.isEmpty() && !checking)Text("No changes are suggested based on your current shopping list and usable pantry stock.",style=MaterialTheme.typography.bodyMedium,color=colors.onSurfaceVariant)
    adjustment?.let { suggestion ->
        val item = suggestion.item
        AlertDialog(
            onDismissRequest = { adjustment = null },
            title = { Text("Buy fewer ${item.name.lowercase(Locale.ROOT)}?") },
            text = {
                Text("Reduce the shopping list from ${formatQuantity(item.quantity)} ${item.unit} to ${reviewAmount(suggestion.buy,item.unit)}. Your plan stays at ${formatQuantity(item.plannedQuantity)} ${item.unit}. Use the pantry stock before it expires to avoid waste.")
            },
            confirmButton = {
                Button(onClick = {
                    adjustment = null
                    onChange(item, suggestion.buy)
                }) { Text("Apply change") }
            },
            dismissButton = { TextButton(onClick = { adjustment = null }) { Text("Cancel") } }
        )
    }
    removal?.let { item ->
        AlertDialog(
            onDismissRequest = { removal = null },
            title = { Text("Remove ${item.name}?") },
            text = { Text("Check that you can use the stock before it expires.") },
            confirmButton = {
                TextButton(onClick = { removal = null; onRemove(item) }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { removal = null }) { Text("Cancel") } }
        )
    }
}
