package com.example.smartpantry.Screen.Admin

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.smartpantry.storage.remote.supabase
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

@Serializable data class ModerationRow(val id: Long, val name: String, val image: String? = null, val author: String? = null, val body: String? = null, val created: String? = null, val quantity: Double? = null, val unit: String? = null, @kotlinx.serialization.SerialName("report_count") val reportCount: Long = 0, @kotlinx.serialization.SerialName("post_id") val postId: Long? = null, @kotlinx.serialization.SerialName("recipe_owner") val recipeOwner: String? = null)

@Serializable private data class ReviewReport(val reason: String, val description: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminModerationScreen(mode: String, target: String, onBack: () -> Unit, onOpen: (Long) -> Unit = {}) {
    val scheme = MaterialTheme.colorScheme
    var rows by remember(mode,target) { mutableStateOf<List<ModerationRow>>(emptyList()) }
    var recipeInfo by remember(mode, target) {
        mutableStateOf<ModerationRow?>(null)
    }
    var loading by remember(mode,target) { mutableStateOf(true) }
    var saving by remember(mode,target) { mutableStateOf(false) }
    var error by remember(mode,target) { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var query by rememberSaveable(mode,target) { mutableStateOf("") }
    var removed by rememberSaveable(target) { mutableStateOf(arrayListOf<Long>()) }
    var confirm by rememberSaveable(mode,target) { mutableStateOf(false) }
    var flagged by rememberSaveable(mode,target) { mutableStateOf(true) }
    var page by rememberSaveable(mode,target) { mutableIntStateOf(0) }
    var hasMore by remember { mutableStateOf(false) }
    var reports by remember(target) { mutableStateOf<List<ReviewReport>>(emptyList()) }
    var dismissing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val editing = mode == "edit"
    val detail = mode == "review"
    val recipes = mode == "recipes"
    val visible = rows.filter { it.id !in removed && (!recipes || (it.name+" "+it.author.orEmpty()+" "+it.body.orEmpty()).contains(query.trim(),true)) }
    LaunchedEffect(mode,target,retry,flagged,page,if(mode == "reviews") query else "") {
        loading = true
        error = null

        if (editing) {
            recipeInfo = null
            rows = emptyList()
        }

        try {
            if (editing) {
                recipeInfo = supabase.postgrest.rpc(
                    "admin_recipe_info",
                    buildJsonObject {
                        put("target", target.toLong())
                    }
                ).decodeList<ModerationRow>().firstOrNull()

                if (recipeInfo == null) {
                    removed = arrayListOf()
                    error = "This recipe is no longer published or is unavailable."
                    return@LaunchedEffect
                }
            }

            if (!recipes && !editing) {
                if (!detail) kotlinx.coroutines.delay(350)
                val result = supabase.postgrest.rpc("admin_review_queue", buildJsonObject {
                    put("q", if(detail) "" else query.trim()); put("flagged", !detail && flagged); put("page_offset", if(detail) 0 else page*20)
                    if(detail) put("target", target.toLong())
                }).decodeList<ModerationRow>()
                rows = result
                hasMore = result.size == 20
                if(detail) reports = supabase.postgrest.rpc("admin_review_reports", buildJsonObject { put("target",target.toLong()) }).decodeList<ReviewReport>()
            } else {
                val rpc = when(mode) { "recipes" -> "admin_recipes"; "edit" -> "admin_recipe_items"; else -> "admin_reviews" }
                val args = buildJsonObject { if(recipes) put("target",target) else if(editing) put("target",target.toLong()) }
                rows = supabase.postgrest.rpc(rpc,args).decodeList<ModerationRow>().let { if(detail) it.filter { row -> row.id.toString() == target } else it }
            }
            if (editing) removed = ArrayList(removed.filter { id -> rows.any { it.id == id } })
        } catch(e: CancellationException) { throw e } catch(e: Exception) { error = "Could not load data. Please try again." } finally { loading = false }
    }
    Scaffold(containerColor = scheme.background, topBar = {
        TopAppBar(title = { Text(when(mode) { "recipes" -> "Published Recipes"; "edit" -> "Edit Recipe"; "review" -> "Review Detail"; else -> "Recipe Reviews" }, fontWeight = FontWeight.Bold) }, navigationIcon = {
            if (mode != "reviews") {
                IconButton(onClick = onBack, enabled = !saving) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            }
        }, colors = TopAppBarDefaults.topAppBarColors(containerColor = scheme.background))
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if(loading || saving) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let { Text(it,color=scheme.error); TextButton(onClick={retry++},enabled=!loading && !saving) { Text("Reload") } }
            if(!editing && !detail) {
                OutlinedTextField(query,{query=it; page=0},placeholder={Text(if(recipes) "Search published recipes" else "Search reviews")},leadingIcon={Icon(Icons.Default.Search,null)},shape=RoundedCornerShape(16.dp),modifier=Modifier.fillMaxWidth(),singleLine=true)
                if(!recipes) Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected=flagged,onClick={flagged=true;page=0},label={Text("Flagged")})
                    FilterChip(selected=!flagged,onClick={flagged=false;page=0},label={Text("All reviews")})
                }
                Text("${visible.size} ${if(recipes) "recipes" else "reviews"}",style=MaterialTheme.typography.labelMedium,color=scheme.onSurfaceVariant)
            }
            if (editing) {
                recipeInfo?.let { recipe ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = scheme.primaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            ModerationImage(
                                row = recipe,
                                modifier = Modifier.size(76.dp)
                            )

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Published recipe",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = scheme.onPrimaryContainer
                                )

                                Text(
                                    text = recipe.name,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = scheme.onPrimaryContainer
                                )

                                Text(
                                    text = "Published by ${recipe.recipeOwner ?: "Unknown user"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }

                if (recipeInfo != null && !loading) {
                    Text(
                        text = "Ingredients · ${visible.size} items",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            if(!loading && error==null && visible.isEmpty()) {
                Box(Modifier.fillMaxWidth().weight(1f),contentAlignment=Alignment.Center) { Text(
                    text = when {
                        recipes && query.isBlank() ->
                            "This user has not published any recipes."

                        recipes ->
                            "No matching published recipes found."

                        mode == "reviews" && flagged ->
                            "No flagged reviews"

                        else ->
                            "No results found."
                    },
                    color = scheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                ) }
            } else LazyColumn(Modifier.weight(1f).fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(10.dp),contentPadding=PaddingValues(bottom=16.dp)) {
                items(visible,key={it.id}) { row ->
                    when {
                        editing -> Surface(shape=RoundedCornerShape(12.dp),border=BorderStroke(1.dp,scheme.outlineVariant),color=scheme.surface) {
                            Row(Modifier.fillMaxWidth().padding(start=14.dp,end=4.dp,top=4.dp,bottom=4.dp),verticalAlignment=Alignment.CenterVertically) {
                                Text(row.name,Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium,fontWeight=FontWeight.Medium)
                                Text("${row.quantity ?: ""} ${row.unit.orEmpty()}",style=MaterialTheme.typography.bodySmall,color=scheme.onSurfaceVariant)
                                IconButton(onClick={removed=ArrayList(removed + row.id)},enabled=!loading && !saving && visible.size>1) { Icon(Icons.Default.Delete,"Remove ingredient",tint=if(visible.size>1) scheme.error else scheme.onSurfaceVariant) }
                            }
                        }
                        detail -> Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
                            ModerationImage(row,Modifier.fillMaxWidth().aspectRatio(16f/9f))
                            Text(row.name,style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
                            Text("Recipe by ${row.recipeOwner ?: "Unknown user"} · Post #${row.postId ?: "—"}",style=MaterialTheme.typography.bodySmall,color=scheme.onSurfaceVariant)
                            Surface(shape=RoundedCornerShape(16.dp),border=BorderStroke(1.dp,scheme.outlineVariant),color=scheme.surface) {
                                Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                                    Text("Reviewed by ${row.author.orEmpty()}",fontWeight=FontWeight.SemiBold)
                                    Text(row.created.orEmpty().take(10),style=MaterialTheme.typography.labelSmall,color=scheme.onSurfaceVariant)
                                    HorizontalDivider()
                                    Text(row.body.orEmpty(),style=MaterialTheme.typography.bodyMedium)
                                    HorizontalDivider()
                                    Text("Pending reports (${row.reportCount})",fontWeight=FontWeight.SemiBold)
                                    reports.forEach { report -> Text(report.reason, fontWeight=FontWeight.Medium); if(report.description.isNotBlank()) Text(report.description) }
                                }
                            }
                        }
                        else -> Surface(modifier=Modifier.fillMaxWidth().clickable(enabled=!loading && !saving){onOpen(row.id)},shape=RoundedCornerShape(16.dp),border=BorderStroke(1.dp,scheme.outlineVariant),color=scheme.surface) {
                            Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                                    ModerationImage(row,Modifier.size(76.dp))
                                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                                        Text(row.name,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold,maxLines=2,overflow=TextOverflow.Ellipsis)
                                        if(recipes) Text("Edit Recipe ›",style=MaterialTheme.typography.labelMedium,color=scheme.primary)
                                        else { Text("Recipe by ${row.recipeOwner ?: "Unknown user"}",style=MaterialTheme.typography.bodySmall,color=scheme.onSurfaceVariant,maxLines=1,overflow=TextOverflow.Ellipsis); Text("Post #${row.postId ?: "—"}",style=MaterialTheme.typography.labelSmall,color=scheme.onSurfaceVariant); Text("Reviewed by ${row.author.orEmpty()}",style=MaterialTheme.typography.bodySmall,color=scheme.onSurfaceVariant,maxLines=1,overflow=TextOverflow.Ellipsis); Text(row.created.orEmpty().take(10),style=MaterialTheme.typography.labelSmall,color=scheme.onSurfaceVariant) }
                                    }
                                }
                                if(!recipes && row.reportCount>0) Text("${row.reportCount} pending reports",color=scheme.error,style=MaterialTheme.typography.labelMedium)
                                if(!recipes) Text(row.body.orEmpty(),style=MaterialTheme.typography.bodyMedium,maxLines=2,overflow=TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            if(mode=="reviews") Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                TextButton(onClick={page--},enabled=page>0 && !loading){Text("Previous")}
                Text("Page ${page+1}")
                TextButton(onClick={page++},enabled=hasMore && !loading){Text("Next")}
            }
            if(detail && reports.isNotEmpty()) OutlinedButton(onClick={dismissing=true},enabled=!loading && !saving,modifier=Modifier.fillMaxWidth()){Text("Dismiss Reports")}
            if(editing) {
                Text("At least one ingredient must remain. Changes apply only after saving.",style=MaterialTheme.typography.bodySmall,color=scheme.onSurfaceVariant)
                if(removed.isNotEmpty()) TextButton(onClick={removed=arrayListOf()},enabled=!saving){Text("Undo removals (${removed.size})")}
                Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom=12.dp),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    Button(onClick={confirm=true},enabled = !loading &&
                            !saving &&
                            error == null &&
                            recipeInfo != null &&
                            removed.isNotEmpty(),modifier=Modifier.weight(1f),shape=RoundedCornerShape(14.dp)){Text("Save Changes")}
                    OutlinedButton(onClick=onBack,enabled=!saving,modifier=Modifier.weight(1f),shape=RoundedCornerShape(14.dp)){Text("Cancel")}
                }
            }
            if(detail && rows.isNotEmpty()) OutlinedButton(onClick={confirm=true},enabled=!loading && !saving,modifier=Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom=12.dp),shape=RoundedCornerShape(14.dp),colors=ButtonDefaults.outlinedButtonColors(contentColor=scheme.error),border=BorderStroke(1.dp,scheme.error.copy(alpha=.5f))) { Icon(Icons.Default.Delete,null); Spacer(Modifier.width(8.dp)); Text("Delete Review") }
            if(!editing && !detail) Spacer(Modifier.height(if(recipes) 8.dp else 96.dp))
        }
    }
    if(dismissing) AlertDialog(onDismissRequest={dismissing=false},title={Text("Dismiss reports?")},text={Text("The review will remain visible.")},dismissButton={TextButton(onClick={dismissing=false}){Text("Cancel")}},confirmButton={TextButton(onClick={dismissing=false;saving=true;scope.launch { try { supabase.postgrest.rpc("admin_dismiss_review_reports",buildJsonObject{put("target",target.toLong())});onBack() } catch(e:CancellationException){throw e} catch(e:Exception){error="Could not dismiss reports."} finally{saving=false} } }){Text("Dismiss")}})
    if(confirm) AlertDialog(onDismissRequest={confirm=false},title={Text(if(editing) "Save changes?" else "Delete review?")},text={Text(if(editing) "Remove the selected ingredients from this recipe?" else "This review will be permanently deleted.")},dismissButton={TextButton(onClick={confirm=false}){Text("Cancel")}},confirmButton={TextButton(enabled=!loading && !saving && (!editing || removed.isNotEmpty()),onClick={confirm=false; saving=true; error=null; scope.launch { try { supabase.postgrest.rpc(if(editing) "admin_remove_recipe_items" else "admin_delete_review",buildJsonObject { put("target",target.toLong()); if(editing) put("items",buildJsonArray { removed.forEach { add(JsonPrimitive(it)) } }) }); onBack() } catch(e:CancellationException){throw e} catch(e:Exception){error="Could not save changes. Reload and try again."} finally{saving=false} } }){Text("Confirm")}})
}

@Composable
private fun ModerationImage(row: ModerationRow, modifier: Modifier) {
    val shape = RoundedCornerShape(12.dp)
    Box(modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceVariant),contentAlignment=Alignment.Center) {
        if(!row.image.isNullOrBlank()) AsyncImage(model=row.image,contentDescription=row.name,modifier=Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
        else Text("No  image",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
