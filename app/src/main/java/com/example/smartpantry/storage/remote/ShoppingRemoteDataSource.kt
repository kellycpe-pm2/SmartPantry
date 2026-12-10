package com.example.smartpantry.storage.remote

import android.content.Context
import com.example.smartpantry.model.Ingredient
import com.example.smartpantry.model.IngredientUser
import com.example.smartpantry.model.RemoteShoppingItem
import com.example.smartpantry.storage.local.ShoppingPhotoStorage
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.storage.storage
import io.ktor.http.ContentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.util.UUID

/** Supabase requests and photo uploads only; never mutates the offline queue. */
internal class ShoppingRemoteDataSource(private val owner: String, private val checkOwner: () -> Unit) {
    private val codec = Json { ignoreUnknownKeys = true }
    private val uploadedPhotos = mutableMapOf<String, String>()
    suspend fun rpc(action:String,payload:JsonObject=buildJsonObject{}):JsonObject = withContext(Dispatchers.IO) {
        checkOwner()
        Json.parseToJsonElement(supabase.postgrest.rpc("shopping_ingredients_v2",buildJsonObject{put("p_action",action);put("p_payload",buildJsonObject{payload.forEach{(k,v)->put(k,v)};put("owner_id",owner)})}).data).jsonObject
    }

    suspend fun transferBatch(payload: JsonObject) = withContext(Dispatchers.IO) {
        checkOwner()
        val result = Json.parseToJsonElement(supabase.postgrest.rpc(
            "shopping_add_batch_v1",
            buildJsonObject { put("p_payload", payload) }
        ).data).jsonObject
        val id = result["batchId"]?.jsonPrimitive?.longOrNull?.takeIf { it > 0 }
            ?: error("Couldn’t confirm the batch was saved. Try again.")
        checkOwner()
        supabase.from("Ingredient_User").select {
            filter { eq("IngredientUser_Id", id); eq("user_id", owner) }
        }.decodeSingle<IngredientUser>()
    }

    suspend fun items(): List<RemoteShoppingItem> =
        codec.decodeFromJsonElement(CommunityRepository().call("shopping_items")["rows"] ?: JsonArray(emptyList()))

    suspend fun catalog(): List<Ingredient> {
        val personal = codec.decodeFromJsonElement<List<Ingredient>>(rpc("personal_catalog")["rows"] ?: JsonArray(emptyList()))
        val shared = codec.decodeFromJsonElement<List<Ingredient>>(rpc("shared_catalog")["rows"] ?: JsonArray(emptyList()))
        return (personal + shared).distinctBy { it.ingredientId }
    }
    suspend fun pantry(): List<IngredientUser> {
        checkOwner()
        return supabase.from("Ingredient_User").select { filter { eq("user_id", owner) } }.decodeList<IngredientUser>()
    }
    suspend fun storedIds(): Set<Long> =
        (rpc("stored")["ids"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.longOrNull }?.toSet() ?: emptySet()

    suspend fun remove(id: Long) {
        checkOwner()
        supabase.from("shopping_list_item").delete { filter { eq("shopping_list_item_id", id); eq("user_id", owner) } }
    }
    suspend fun save(item: RemoteShoppingItem,name: String,requestId: String): RemoteShoppingItem {

        val payload=buildJsonObject {
            put("id",item.id);put("name",name);put("request_id",requestId)
            put("ingredient_id",item.ingredientId?.let(::JsonPrimitive) ?: JsonNull)
            put("planned_quantity",item.plannedQuantity);put("purchase_quantity",item.purchaseQuantity);put("unit",item.unit);put("is_purchased",item.isPurchased)
            put("unit_price",item.unitPrice?.let(::JsonPrimitive) ?: JsonNull)
            put("photo_path",item.photoPath?.let(::JsonPrimitive) ?: JsonNull);put("review_handled",item.reviewHandled)
        }
        return codec.decodeFromJsonElement(rpc("save",payload))
    }
    suspend fun uploadPhoto(context:Context,path:String?,inherited:Set<String>):String? = withContext(Dispatchers.IO) {
        val override=com.example.smartpantry.core.shoppingPhotoOverride(path,inherited)
        if(override.isNullOrBlank() || override.startsWith("https://",true) || override.startsWith("http://",true))return@withContext override
        val uploadPath=override
        val cacheKey="${owner}:$path"
        uploadedPhotos[cacheKey]?.let{return@withContext it}
        val bytes = ShoppingPhotoStorage.readUploadBytes(context, uploadPath)
        val key="${owner}/${UUID.randomUUID()}.jpg";val bucket=supabase.storage.from("shopping-images")
        bucket.upload(key,bytes){contentType=ContentType.Image.JPEG};bucket.publicUrl(key).also{uploadedPhotos[cacheKey]=it}
    }
}
