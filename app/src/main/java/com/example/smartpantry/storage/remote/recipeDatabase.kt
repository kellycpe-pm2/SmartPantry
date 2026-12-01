package com.example.smartpantry.storage.remote

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.smartpantry.model.Recipe
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.storage.storage
import io.ktor.http.ContentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

private const val TAG = "RecipeSync"
private const val TABLE = "Recipe"

private fun resolveUserId(explicitUserId: String? = null): String {
    val candidate = explicitUserId?.trim().orEmpty()
    if (candidate.isNotEmpty()) return candidate
    return supabase.auth.currentUserOrNull()?.id?.trim().orEmpty()
        .ifEmpty { throw IllegalStateException("Cannot perform recipe operation: user not authenticated") }
}

private fun isSameUser(left: String?, right: String?): Boolean {
    val a = left?.trim().orEmpty()
    val b = right?.trim().orEmpty()
    return a.isNotEmpty() && b.isNotEmpty() && a.equals(b, ignoreCase = true)
}

suspend fun createRecipe(recipe: Recipe): Recipe =
    withContext(Dispatchers.IO) {
        val uid = resolveUserId(recipe.userId)
        try {
            supabase.from(TABLE)
                .insert(recipe.copy(recipeId = null, userId = uid)) { select() }
                .decodeSingle<Recipe>()
        } catch (e: Exception) {
            Log.e(TAG, "createRecipe failed", e)
            throw e
        }
    }

suspend fun getRecipes(): List<Recipe> =
    withContext(Dispatchers.IO) {
        supabase.from(TABLE).select().decodeList<Recipe>()
    }

suspend fun getRecipeById(id: Long): Recipe? =
    withContext(Dispatchers.IO) {
        try {
            supabase.from(TABLE)
                .select { filter { eq("recipeId", id) } }
                .decodeSingleOrNull<Recipe>()
        } catch (e: Exception) {
            Log.e(TAG, "getRecipeById failed", e)
            null
        }
    }

/** Look up a recipe on Supabase by name + userId (used when the local id is not the server id). */
suspend fun getRecipeByNameAndUser(name: String, userId: String?): Recipe? =
    withContext(Dispatchers.IO) {
        try {
            val uid = resolveUserId(userId)
            supabase.from(TABLE)
                .select {
                    filter {
                        eq("recipeName", name.trim())
                        ilike("userId", uid)
                    }
                }
                .decodeSingleOrNull<Recipe>()
        } catch (e: Exception) {
            Log.e(TAG, "getRecipeByNameAndUser failed", e)
            null
        }
    }

suspend fun updateRecipe(id: Long, recipe: Recipe): Recipe =
    withContext(Dispatchers.IO) {
        val uid = resolveUserId(recipe.userId)
        try {
            val existing = supabase.from(TABLE)
                .select { filter { eq("recipeId", id) } }
                .decodeSingleOrNull<Recipe>()
            if (existing != null && !existing.userId.isNullOrBlank() && !isSameUser(existing.userId, uid)) {
                throw IllegalStateException("Cannot update recipe: user does not own this recipe")
            }
            supabase.from(TABLE)
                .update(recipe.copy(recipeId = id, userId = uid)) {
                    filter {
                        eq("recipeId", id)
                        ilike("userId", uid)
                    }
                    select()
                }
                .decodeSingle<Recipe>()
        } catch (e: Exception) {
            Log.e(TAG, "updateRecipe failed", e)
            throw e
        }
    }

suspend fun deleteRecipe(id: Long, userId: String? = null): Boolean =
    withContext(Dispatchers.IO) {
        val uid = resolveUserId(userId)
        try {
            val existing = supabase.from(TABLE)
                .select { filter { eq("recipeId", id) } }
                .decodeSingleOrNull<Recipe>()
            if (existing != null && !existing.userId.isNullOrBlank() && !isSameUser(existing.userId, uid)) {
                throw IllegalStateException("Cannot delete recipe: user does not own this recipe")
            }
            val deleted = supabase.from(TABLE)
                .delete {
                    filter {
                        eq("recipeId", id)
                        ilike("userId", uid)
                    }
                    select()
                }
                .decodeList<Recipe>()
            Log.d(TAG, "deleteRecipe id=$id userId=$uid → ${deleted.size} rows deleted")
            deleted.isNotEmpty()
        } catch (e: Exception) {
            Log.e(TAG, "deleteRecipe failed", e)
            throw e
        }
    }

suspend fun uploadRecipeImage(uri: Uri, context: Context): String? =
    withContext(Dispatchers.IO) {
        try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@withContext null
            val fileName = "recipes/${UUID.randomUUID()}.jpg"
            supabase.storage.from("recipe-images").upload(fileName, bytes) {
                contentType = ContentType.Image.JPEG
            }
            supabase.storage.from("recipe-images").publicUrl(fileName)
        } catch (e: Exception) {
            Log.e(TAG, "upload failed", e)
            null
        }
    }
