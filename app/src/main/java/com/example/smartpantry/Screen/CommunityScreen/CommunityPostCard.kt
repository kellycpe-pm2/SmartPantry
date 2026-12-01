package com.example.smartpantry.Screen.CommunityScreen

import com.example.smartpantry.Screen.CommunityScreen.*
import com.example.smartpantry.model.*

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.smartpantry.Screen.CommunityScreen.cleanDisplay
import kotlinx.serialization.json.*

@Composable
private fun RecommendationLabel(row: JsonObject) {
 val c = MaterialTheme.colorScheme
 if (row.flag("useSoon")) {
  Surface(shape = RoundedCornerShape(7.dp), color = androidx.compose.ui.graphics.Color(0xFFFFF1BA)) {
   Text(
    "Use up ${row.long("soonCount").coerceAtLeast(1)} ingredient${if (row.long("soonCount") == 1L) "" else "s"} expiring soon",
    Modifier.padding(6.dp, 3.dp),
    style = MaterialTheme.typography.labelMedium,
    color = androidx.compose.ui.graphics.Color(0xFF76520C),
    maxLines = 2
   )
  }
  Text(row.words("soonNames").joinToString(" · "), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
 } else Text(
  "${if (row.long("required") > 0) row.long("covered") * 100 / row.long("required") else 0}% pantry match",
  style = MaterialTheme.typography.labelMedium,
  color = c.primary
 )
}

@Composable
internal fun CommunityPostCard(
 row: JsonObject,
 userId: String,
 busy: Boolean,
 onOpen: () -> Unit,
 onFavourite: () -> Unit,
 onEditRecipe: () -> Unit,
 onRemove: () -> Unit,
 compact: Boolean = false,
 onLongPress: (() -> Unit)? = null
) {
 val c = MaterialTheme.colorScheme
 if (compact) {
  Surface(
   Modifier
    .fillMaxWidth()
    .clip(RoundedCornerShape(16.dp))
    .recipeCardLongPress(onOpen = onOpen, onLongPress = onLongPress),
   shape = RoundedCornerShape(16.dp),
   border = BorderStroke(1.dp, c.outlineVariant),
   color = c.surface
  ) {
   Row(
    Modifier.padding(10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp)
   ) {
    RecipePhoto(row.str("image"), Modifier.size(78.dp).clip(RoundedCornerShape(12.dp)))
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
     Text(row.str("title"), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
     Text(row.str("description"), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, color = c.onSurfaceVariant)
     Text(String.format(java.util.Locale.US, "★ %.1f", row.number("rating")) + " · " + row.str("author", "You"), style = MaterialTheme.typography.labelSmall, color = c.primary)
    }
    if (row["showFavourite"]?.jsonPrimitive?.booleanOrNull != false && row.flag("published")) {
     IconButton(onClick = onFavourite, enabled = !busy) {
      Icon(Icons.Default.Bookmark, "Remove favourite", tint = c.primary)
     }
    } else {
     Surface(shape = RoundedCornerShape(8.dp), color = c.surfaceContainerLow) {
      Text(
       if (row.flag("published")) "Published" else "Private",
       Modifier.padding(7.dp, 4.dp),
       style = MaterialTheme.typography.labelSmall,
       color = c.primary
      )
     }
    }
   }
  }
  return
 }

 Surface(
  Modifier
   .fillMaxWidth()
   .clip(RoundedCornerShape(18.dp))
   .recipeCardLongPress(onOpen = onOpen, onLongPress = onLongPress),
  shape = RoundedCornerShape(18.dp),
  border = BorderStroke(1.dp, c.outlineVariant),
  color = c.surface
 ) {
  Column {
   Box {
    RecipePhoto(row.str("image"), Modifier.fillMaxWidth().height(164.dp))
    if (row.flag("published") && row["showFavourite"]?.jsonPrimitive?.booleanOrNull != false) {
     Surface(Modifier.align(Alignment.TopEnd).padding(8.dp), shape = CircleShape, color = c.surface) {
      IconButton(onClick = onFavourite, enabled = !busy) {
       Icon(
        if (row.flag("favourite")) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
        if (row.flag("favourite")) "Remove favourite" else "Add favourite",
        tint = c.primary
       )
      }
     }
    }
   }
   Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
     Text(row.str("title"), Modifier.weight(1f), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
     Text(String.format(java.util.Locale.US, "★ %.1f", row.number("rating")), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = c.onSurface)
    }
    val description = row.str("description")
    if (description.isNotBlank()) Text(cleanDisplay(description), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
    if (row.flag("forYou")) RecommendationLabel(row)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
     Box(Modifier.size(30.dp).clip(CircleShape), contentAlignment = Alignment.Center) {
      if (row.str("avatar").isNotBlank()) RecipePhoto(row.str("avatar"), Modifier.fillMaxSize(), false)
      else Surface(shape = CircleShape, color = c.primaryContainer, modifier = Modifier.fillMaxSize()) {
       Box(contentAlignment = Alignment.Center) {
        Text(row.str("author", "Member").take(1).uppercase(), fontWeight = FontWeight.Bold)
       }
      }
     }
     Column(Modifier.weight(1f)) {
      Text(if (row.str("owner") == userId) "You" else row.str("author", "Member"), style = MaterialTheme.typography.labelMedium)
      Text(row.str("createdAt").take(10), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
     }
     if (row["showFavourite"]?.jsonPrimitive?.booleanOrNull == false) {
      Surface(
       shape = RoundedCornerShape(8.dp),
       color = if (row.flag("published")) c.primaryContainer else c.surfaceContainerLow
      ) {
       Text(
        if (row.flag("published")) "Published" else "Private",
        Modifier.padding(7.dp, 4.dp),
        style = MaterialTheme.typography.labelSmall,
        color = c.primary
       )
      }
     }
    }
   }
  }
 }
}
