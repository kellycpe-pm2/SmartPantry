package com.example.smartpantry.Screen.CommunityScreen

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale

enum class DietaryMode {
    UNSPECIFIED,
    HALAL,
    VEGETARIAN,
    VEGAN
}

internal object DietaryCheckHelper {
    private val meatPoultrySeafoodCats = setOf(
        "meat", "poultry", "seafood"
    )

    private val dairyEggCats = setOf(
        "dairy &eggs", "dairy & eggs", "dairy and eggs", "dairy", "eggs"
    )

    private val porkAlcoholWords = setOf(
        "pork", "pig", "piglet", "bacon", "ham", "lard", "char siu", "charsiu",
        "prosciutto", "pancetta", "chorizo", "salami", "pepperoni", "gammon",
        "alcohol", "alcoholic", "beer", "lager", "ale", "stout", "wine",
        "red wine", "white wine", "rice wine", "shaoxing", "rum", "vodka",
        "whiskey", "whisky", "gin", "tequila", "brandy", "cognac", "sake",
        "mirin", "liqueur", "bourbon", "champagne"
    )

    private val meatSeafoodWords = setOf(
        // Meat & poultry
        "beef", "veal", "steak", "brisket", "sirloin", "ribeye", "tenderloin",
        "mince", "minced", "ground beef", "meatball", "meatballs", "patty", "patties",
        "pork", "pig", "bacon", "ham", "lard", "char siu", "charsiu", "sausage",
        "chicken", "hen", "rooster", "drumstick", "drumsticks", "wing", "wings",
        "chicken breast", "chicken thigh", "duck", "duckling", "turkey", "goose",
        "lamb", "mutton", "goat", "venison", "poultry", "meat",
        // Seafood
        "seafood", "fish", "fillet", "salmon", "tuna", "cod", "tilapia", "mackerel",
        "sardine", "sardines", "anchovy", "anchovies", "ikan bilis", "snapper",
        "halibut", "trout", "catfish", "bass", "shrimp", "shrimps", "prawn", "prawns",
        "udang", "crab", "ketam", "lobster", "crayfish", "squid", "sotong",
        "calamari", "octopus", "mussel", "mussels", "clam", "clams", "oyster",
        "oysters", "scallop", "scallops", "surimi", "fish cake", "fish ball",
        "fish sauce", "shrimp paste", "belacan"
    )

    private val veganAnimalWords = meatSeafoodWords + porkAlcoholWords + setOf(
        "dairy", "milk", "skim milk", "whole milk", "condensed milk", "evaporated milk",
        "cheese", "cheddar", "mozzarella", "parmesan", "cream cheese", "butter",
        "unsalted butter", "salted butter", "cream", "heavy cream", "whipping cream",
        "sour cream", "yogurt", "yoghurt", "curd", "ghee", "whey", "casein", "lactose",
        "egg", "eggs", "egg white", "egg yolk", "mayonnaise", "mayo", "custard",
        "honey", "gelatin", "gelatine"
    )

    fun resolve(veganFlag: Boolean, dietary: String): DietaryMode {
        if (veganFlag) return DietaryMode.VEGAN
        return when (dietary.trim().lowercase(Locale.US)) {
            "vegan" -> DietaryMode.VEGAN
            "vegetarian" -> DietaryMode.VEGETARIAN
            "halal" -> DietaryMode.HALAL
            else -> DietaryMode.UNSPECIFIED
        }
    }

    private fun cleanCategory(value: String): String =
        value.lowercase(Locale.US)
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun cleanName(value: String): String =
        value.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun matchesAnyTerm(cleanedName: String, nameTokens: Set<String>, terms: Set<String>): Boolean {
        if (cleanedName.isBlank()) return false
        return terms.any { term ->
            if (" " in term) {
                cleanedName.contains(term)
            } else {
                term in nameTokens
            }
        }
    }

    fun isBlocked(mode: DietaryMode, row: JsonObject): Boolean {
        if (mode == DietaryMode.UNSPECIFIED) return false
        val cat = cleanCategory(row["category"]?.jsonPrimitive?.contentOrNull.orEmpty())
        val rawName = row["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val cleanedName = cleanName(rawName)
        val nameTokens = if (cleanedName.isBlank()) emptySet() else cleanedName.split(" ").toSet()

        return when (mode) {
            DietaryMode.UNSPECIFIED -> false
            DietaryMode.HALAL ->
                matchesAnyTerm(cleanedName, nameTokens, porkAlcoholWords)
            DietaryMode.VEGETARIAN ->
                cat in meatPoultrySeafoodCats || matchesAnyTerm(cleanedName, nameTokens, meatSeafoodWords)
            DietaryMode.VEGAN ->
                cat in meatPoultrySeafoodCats ||
                        cat in dairyEggCats ||
                        matchesAnyTerm(cleanedName, nameTokens, veganAnimalWords)
        }
    }

    fun errorText(mode: DietaryMode, name: String): String {
        val label = name.trim().ifBlank { "This ingredient" }
        return when (mode) {
            DietaryMode.UNSPECIFIED -> ""
            DietaryMode.HALAL -> "\"$label\" isn't allowed for Halal."
            DietaryMode.VEGETARIAN -> "\"$label\" isn't allowed for Vegetarian."
            DietaryMode.VEGAN -> "\"$label\" isn't allowed for Vegan."
        }
    }
}