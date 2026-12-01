package com.example.smartpantry.Screen.Shopping


import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.smartpantry.storage.remote.CommunityRepository
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val shoppingItemSaver = Saver<ListItem?, String>(save={Json.encodeToString(it)},restore={Json.decodeFromString<ListItem?>(it)})

private fun parseUnitPrice(value:String):Double? {
    val text=value.trim().replace(',','.')
    if(!text.matches(Regex("""[0-9]+(\.[0-9]{1,2})?""")))return null
    return text.toDoubleOrNull()?.takeIf{it.isFinite() && it>=0 && it<=9999999999.99}
}

@Composable
internal fun ShoppingEditor(
    item: ListItem,
    catalog: List<ListItem>,
    busy: Boolean,
    error: String?,
    onSave: (ListItem) -> Unit,
    onRemove: () -> Unit
) {
    var ingredient by rememberSaveable(item,stateSaver=shoppingItemSaver) {
        mutableStateOf(item.takeIf { it.name.isNotBlank() })
    }
    var quantityText by rememberSaveable { mutableStateOf(formatQuantity(item.quantity)) }
    var unit by rememberSaveable(item) {
        mutableStateOf(if (item.unit == "cartons") "carton" else item.unit)
    }
    var confirmRemove by remember { mutableStateOf(false) }
    val quantity = parseQuantity(quantityText, unit)
    val valid = ingredient != null && quantity != null && unit in shoppingUnits

    var priceText by rememberSaveable { mutableStateOf(item.unitPrice?.let{String.format(Locale.US,"%.2f",it)} ?: "") }
    val price=parseUnitPrice(priceText)
    val priceValid=priceText.isBlank() || price!=null
    ingredient?.let { selected ->
        ShoppingPhotoEditor(selected) { ingredient = selected.copy(photoUri = it) }
    }
    ShoppingIngredientPicker(catalog = catalog, selected = ingredient, onSelection = {
        ingredient = it
        if (it != null && item.id == 0L) unit = if (it.unit.equals("loaf", ignoreCase = true)) "pcs" else it.unit
    })
    ShoppingQuantityRow(quantityText, unit, { quantityText = it }, { unit = it })

    OutlinedTextField(value=priceText,onValueChange={if(it.length<=12)priceText=it},label={Text("Unit price (optional)")},prefix={Text("RM ")},suffix={Text("per $unit")},isError=!priceValid,singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(12.dp))
    Text("Price is per selected unit, with up to 2 decimal places.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

    Button(
        modifier = Modifier.fillMaxWidth(),
        enabled = valid && priceValid && !busy,
        onClick = {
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
                    photoUri = selected.photoUri,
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
    onSelection: (ListItem?) -> Unit
) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf(selected?.name.orEmpty()) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var creatingCustom by rememberSaveable { mutableStateOf(false) }
    var customName by rememberSaveable { mutableStateOf("") }
    var customUnit by rememberSaveable{mutableStateOf("pcs")}
    var customPhoto by rememberSaveable { mutableStateOf<String?>(null) }
    var photoError by rememberSaveable { mutableStateOf(false) }
    var photoLoading by remember { mutableStateOf(false) }

    val photoScope=rememberCoroutineScope()
    val photoPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null)photoScope.launch {
            photoLoading=true
            try { customPhoto=Uri.fromFile(java.io.File(CommunityRepository().importImage(context,uri))).toString();photoError=false } catch(cancelled:CancellationException){throw cancelled} catch(error:Exception){photoError=true}finally{photoLoading=false}
        }
    }

    val customCamera=com.example.smartpantry.hardware.rememberCameraCapture{uri->photoScope.launch{
        photoLoading=true
        try{customPhoto=Uri.fromFile(java.io.File(CommunityRepository().importImage(context,uri))).toString();photoError=false}catch(cancelled:CancellationException){throw cancelled}catch(_:Exception){photoError=true}finally{photoLoading=false}
    }}
    com.example.smartpantry.ui.theme.IngredientPickerField(
        query=query,onQuery={query=it;onSelection(null);expanded=true},expanded=expanded,onExpanded={expanded=it},
        choices=catalog.mapIndexed{i,row->com.example.smartpantry.ui.theme.IngredientChoice(i.toString(),row.name)},selectedKey=catalog.indexOfFirst{it.name.equals(selected?.name,true)}.takeIf{it>=0}?.toString(),
        onSelect={choice->val entry=catalog[choice.key.toInt()];query=entry.name;onSelection(entry);expanded=false},
        onCustom={customName=query.trim();customUnit=selected?.unit?:"pcs";customPhoto=null;photoError=false;expanded=false;creatingCustom=true},
        thumbnail={choice->FoodThumbnail(catalog[choice.key.toInt()],32)}
    )

    if(creatingCustom){
        val name=customName.trim()
        val existing=catalog.firstOrNull{it.name.equals(name,true)}
        com.example.smartpantry.ui.theme.CustomIngredientSheet(
            name=customName,onName={customName=it},unit=customUnit,onUnit={customUnit=it},units=shoppingUnits,busy=photoLoading,error=null,
            explanation=if(existing!=null)"Already in your list. Use ingredient will select the existing entry." else "Adds a custom ingredient to your shopping item. Pantry stock is unchanged.",
            onDismiss={creatingCustom=false},onConfirm={val chosen=existing?:ListItem(0,name,1.0,customUnit,photoUri=customPhoto);query=chosen.name;onSelection(chosen);creatingCustom=false},
            extra={
                com.example.smartpantry.ui.theme.IngredientPhotoActions(customPhoto.orEmpty(),photoLoading,
                    onCamera={try{customCamera()}catch(_:Exception){photoError=true}},
                    onPhotos={photoPicker.launch(arrayOf("image/*"))},onRemove={customPhoto=null})
                if(photoError)Text("Could not open this photo. Choose another or continue without it.",color=MaterialTheme.colorScheme.error)
            }
        )
    }

}
