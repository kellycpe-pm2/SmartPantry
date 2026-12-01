package com.example.smartpantry.Screen.Shopping


import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.smartpantry.core.measuredUnits
import com.example.smartpantry.core.shoppingQuantityHint
import com.example.smartpantry.core.validShoppingQuantity
import com.example.smartpantry.storage.remote.CommunityRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal val shoppingUnits = listOf("g", "kg", "mL", "L", "pcs", "bag", "carton")

internal fun formatQuantity(quantity: Double): String =
    quantity.toBigDecimal().stripTrailingZeros().toPlainString()

internal fun parseQuantity(text: String, unit: String): Double? =
    text.replace(',', '.').toDoubleOrNull()?.takeIf {
        validShoppingQuantity(it, unit)
    }

@Composable
internal fun FoodThumbnail(item: ListItem, size: Int = 38) {
    // Explicitly removed photos stay removed; failed URLs fall back to bundled art.
    var photoLoaded by remember(item.photoUri) { mutableStateOf(false) }
    Box(Modifier.size(size.dp),contentAlignment=Alignment.Center) {
        if(!photoLoaded && item.photoUri!="" && item.imageRes!=null) Image(painterResource(item.imageRes),null,Modifier.fillMaxSize(),contentScale=ContentScale.Fit)
        else if(!photoLoaded) Icon(Icons.Default.Eco,null,tint=MaterialTheme.colorScheme.primary,modifier=Modifier.size((size*0.6).dp))
        if(!item.photoUri.isNullOrBlank()) AsyncImage(model=if(item.photoUri.startsWith("/"))java.io.File(item.photoUri) else item.photoUri,
            contentDescription=item.name,modifier=Modifier.fillMaxSize(),contentScale=ContentScale.Fit,
            onSuccess={photoLoaded=true},onError={photoLoaded=false})
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShoppingQuantityRow(
    quantity: String,
    unit: String,
    onQuantity: (String) -> Unit,
    onUnit: (String) -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(4.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            OutlinedTextField(
                value = quantity,
                onValueChange = { if (it.length <= 12 && it.matches(if(unit in measuredUnits) Regex("[0-9]*([.,][0-9]{0,3})?") else Regex("[0-9]*"))) onQuantity(it) },
                modifier = Modifier.weight(1f),
                shape=RoundedCornerShape(12.dp),
                label = { Text("Quantity") },
                singleLine = true,
                isError = quantity.isNotEmpty() && parseQuantity(quantity, unit) == null,
                keyboardOptions = KeyboardOptions(keyboardType = if(unit in measuredUnits)KeyboardType.Decimal else KeyboardType.Number)
            )
            ExposedDropdownMenuBox(expanded=expanded,onExpandedChange={expanded=it},modifier=Modifier.weight(1f)) {
                OutlinedTextField(value=unit,onValueChange={},readOnly=true,label={Text("Unit")},singleLine=true,
                    trailingIcon={ExposedDropdownMenuDefaults.TrailingIcon(expanded=expanded)},shape=RoundedCornerShape(12.dp),
                    modifier=Modifier.menuAnchor(type = androidx.compose.material3.ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth())
                ExposedDropdownMenu(expanded=expanded,onDismissRequest={expanded=false}) {
                    shoppingUnits.forEach { option -> DropdownMenuItem(text={Text(option)},onClick={expanded=false;onUnit(option)}) }
                }
            }
        }
        if(quantity.isNotEmpty() && parseQuantity(quantity,unit)==null) {
            Text(shoppingQuantityHint(unit),color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun ShoppingPhotoEditor(item: ListItem, onPhotoChange: (String?) -> Unit) {
    val context = LocalContext.current
    var failed by remember { mutableStateOf(false) }
    val photoScope=rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null)photoScope.launch {
            try {
                val path= CommunityRepository().importImage(context,uri)
                onPhotoChange(Uri.fromFile(java.io.File(path)).toString());failed=false
            } catch(cancelled:CancellationException){throw cancelled} catch(error:Exception){failed=true}
        }
    }
    ShoppingPanel(tinted = true) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FoodThumbnail(item, 56)
            Column(Modifier.weight(1f)) {
                Text(item.name, fontWeight = FontWeight.Bold)
                Text("Photo (optional)", style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = { picker.launch(arrayOf("image/*")) }) {
                Icon(Icons.Default.PhotoLibrary,null,Modifier.size(20.dp));Spacer(Modifier.width(6.dp))
                Text(if (item.photoUri == null && item.imageRes == null) "Add photo" else "Change")
            }
        }
        if (item.photoUri != null || item.imageRes != null) {
            TextButton(onClick = { failed = false; onPhotoChange("") }) {
                Icon(Icons.Default.DeleteOutline,null,Modifier.size(20.dp));Spacer(Modifier.width(6.dp));Text("Remove photo")
            }
        }
        if (failed) Text("Could not keep access to this photo.", color = MaterialTheme.colorScheme.error)
    }
}

@Composable
internal fun ShoppingActionIcon(cart: Boolean = false, expanded: Boolean = false) {
    val tint = LocalContentColor.current
    Canvas(Modifier.size(24.dp)) {
        val scale = size.width / 24f
        fun segment(x1: Float, y1: Float, x2: Float, y2: Float) {
            drawLine(tint, Offset(x1 * scale, y1 * scale), Offset(x2 * scale, y2 * scale),
                strokeWidth = 1.8f * scale, cap = StrokeCap.Round)
        }
        if (cart) {
            segment(2f, 4f, 5f, 4f)
            segment(5f, 4f, 8f, 16f)
            segment(8f, 16f, 19f, 16f)
            segment(6f, 7f, 21f, 7f)
            segment(21f, 7f, 19f, 13f)
            segment(19f, 13f, 7.5f, 13f)
            drawCircle(tint, 1.3f * scale, Offset(9f * scale, 20f * scale))
            drawCircle(tint, 1.3f * scale, Offset(18f * scale, 20f * scale))
        } else {
            val outer = if (expanded) 15f else 9f
            val middle = if (expanded) 9f else 15f
            segment(6f, outer, 12f, middle)
            segment(12f, middle, 18f, outer)
        }
    }
}
