package com.example.smartpantry.Screen.Shopping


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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.smartpantry.core.quantityInputProblem
import com.example.smartpantry.model.recipeUnits
import com.example.smartpantry.core.validShoppingQuantity

internal val shoppingUnits = recipeUnits

internal fun formatQuantity(quantity: Double): String =
    quantity.toBigDecimal().stripTrailingZeros().toPlainString()

internal fun parseQuantity(text: String, unit: String): Double? =
    text.trim().replace(',', '.').toDoubleOrNull()?.takeIf {
        quantityInputProblem(text, unit, 999.0) == null && validShoppingQuantity(it, unit)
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
                onValueChange = onQuantity,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                label = { Text("Quantity") },
                singleLine = true,
                isError = quantityInputProblem(quantity, unit, 999.0) != null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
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
        quantityInputProblem(quantity, unit, 999.0)?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun ShoppingIngredientPhoto(item: ListItem) {
    ShoppingPanel(tinted = true) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FoodThumbnail(item, 56)
            Text(item.name, fontWeight = FontWeight.Bold)
        }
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
