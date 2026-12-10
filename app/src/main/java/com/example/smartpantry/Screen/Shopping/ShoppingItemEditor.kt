package com.example.smartpantry.Screen.Shopping


import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.smartpantry.core.numericInputProblem
import com.example.smartpantry.model.normalizedUnit
import java.util.Locale
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val shoppingItemSaver = Saver<ListItem?, String>(save={Json.encodeToString(it)},restore={Json.decodeFromString<ListItem?>(it)})

@Composable
internal fun ShoppingEditor(
    item: ListItem,
    catalog: List<ListItem>,
    busy: Boolean,
    error: String?,
    onSave: (ListItem) -> Unit,
    reopenIngredientPicker: Boolean,
    onPickerReopened: () -> Unit,
    onCreateIngredient: (String) -> Unit,
    onRemove: () -> Unit
) {
    var ingredient by rememberSaveable(item,stateSaver=shoppingItemSaver) {
        mutableStateOf(item.takeIf { it.name.isNotBlank() })
    }
    var quantityText by rememberSaveable { mutableStateOf(formatQuantity(item.quantity)) }
    var unit by rememberSaveable(item) {
        mutableStateOf(normalizedUnit(item.unit))
    }
    var unitEdited by rememberSaveable(item.id) { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    val quantity = parseQuantity(quantityText, unit)
    val valid = ingredient != null && quantity != null && unit in shoppingUnits

    var priceText by rememberSaveable { mutableStateOf(item.unitPrice?.let{String.format(Locale.US,"%.2f",it)} ?: "") }
    val priceError = if (priceText.isBlank()) null else numericInputProblem(
        priceText, 2, true, 9_999_999_999.99, "Enter a price from RM 0 to RM 9,999,999,999.99.", "Enter a price."
    )
    val price = priceText.trim().replace(',', '.').toDoubleOrNull()
    val priceValid = priceError == null
    ingredient?.let { selected ->
        ShoppingIngredientPhoto(catalog.firstOrNull { it.ingredientId == selected.ingredientId && it.ingredientId != null } ?: selected)
    }
    ShoppingIngredientPicker(
        catalog = catalog, selected = ingredient, reopen = reopenIngredientPicker,
        onReopened = onPickerReopened, onCreateIngredient = onCreateIngredient, onSelection = {
        ingredient = it
        if (it != null && item.id == 0L && !unitEdited) {
            unit = normalizedUnit(it.unit).takeIf { candidate -> candidate in shoppingUnits } ?: "pcs"
        }
    })
    ShoppingQuantityRow(quantityText, unit, { quantityText = it }, { unit = it; unitEdited = true })

    OutlinedTextField(
        value = priceText, onValueChange = { priceText = it },
        label = { Text("Unit price (optional)") }, prefix = { Text("RM ") }, suffix = { Text("per $unit") },
        isError = priceError != null, supportingText = { Text(priceError ?: "Price is per selected unit.") },
        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)
    )
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

    Button(
        modifier = Modifier.fillMaxWidth(),
        enabled = valid && priceValid && !busy,
        onClick = {
            if (!valid || !priceValid) return@Button
            val selected = ingredient ?: return@Button
            val newQuantity = quantity ?: return@Button

            onSave(
                item.copy(
                    name = selected.name,
                    quantity = newQuantity,
                    unit = unit,
                    plannedQuantity = if (
                        item.id == 0L || item.quantity != newQuantity || item.unit != unit ||
                        item.ingredientId != selected.ingredientId
                    ) newQuantity else item.plannedQuantity,
                    ingredientId = selected.ingredientId,
                    legacyCustomIngredientId = selected.legacyCustomIngredientId,
                    imageRes = selected.imageRes,
                    photoUri = null,
                    unitPrice=if(priceText.isBlank())null else price,
                    handled=if(!item.name.trim().equals(selected.name.trim(),true) || item.quantity!=newQuantity || item.unit!=unit || item.ingredientId!=selected.ingredientId) false else item.handled
                )
            )
        }
    ) {
        Text(if(busy) "Saving…" else if (item.id == 0L) "Add item" else "Save changes")
    }

    if (item.id != 0L) {
        TextButton(onClick = { confirmRemove = true }) {
            Text("Remove item", color = MaterialTheme.colorScheme.error)
        }
    }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Remove ${item.name}?") },
            text = { Text("This removes the item from your shopping list.") },
            confirmButton = { TextButton(onClick = onRemove) { Text("Remove") } },
            dismissButton = {
                TextButton(onClick = { confirmRemove = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ShoppingIngredientPicker(
    catalog: List<ListItem>,
    selected: ListItem?,
    reopen: Boolean,
    onReopened: () -> Unit,
    onCreateIngredient: (String) -> Unit,
    onSelection: (ListItem?) -> Unit
) {
    var query by rememberSaveable { mutableStateOf(selected?.name.orEmpty()) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(reopen) {
        if (reopen) {
            expanded = true
            onReopened()
        }
    }
    com.example.smartpantry.ui.theme.IngredientPickerField(
        query = query,
        onQuery = { query = it; onSelection(null); expanded = true },
        expanded = expanded,
        onExpanded = { expanded = it },
        choices = catalog.mapIndexed { index, row -> com.example.smartpantry.ui.theme.IngredientChoice(index.toString(), row.name) },
        selectedKey = catalog.indexOfFirst { it.name.equals(selected?.name, true) }.takeIf { it >= 0 }?.toString(),
        onSelect = { choice ->
            catalog.getOrNull(choice.key.toInt())?.let {
                query = it.name
                onSelection(it)
                expanded = false
            }
        },
        onCustom = { expanded = false; onCreateIngredient(query.trim()) },
        thumbnail = { choice -> catalog.getOrNull(choice.key.toInt())?.let { FoodThumbnail(it, 32) } }
    )
}
