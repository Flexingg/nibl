package com.bytelog.app.data.remote

import com.bytelog.app.data.local.model.FoodItem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonObject

/** Reading Open Food Facts products, and merging food search results. */
object FoodJson {
    private val parseJson = Json { ignoreUnknownKeys = true; isLenient = true }

    /**
     * The original Open Food Facts search (raw products). Nutrition is per 100 g, so a product with a label
     * serving ("30 g") is described by that serving with its nutrition scaled to match, and a household
     * serving written on the label ("2 cookies (30 g)") is kept.
     */
    fun parseOffProducts(content: String): List<FoodItem> {
        val root = runCatching { parseJson.parseToJsonElement(content).jsonObject }.getOrNull() ?: return emptyList()
        val products = (root["products"] as? kotlinx.serialization.json.JsonArray) ?: return emptyList()
        fun kotlinx.serialization.json.JsonObject.num(k: String) =
            (this[k] as? kotlinx.serialization.json.JsonPrimitive)?.let { it.floatOrNull ?: it.contentOrNull?.toFloatOrNull() }
        fun kotlinx.serialization.json.JsonObject.str(k: String) =
            (this[k] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
        return products.mapNotNull { el ->
            val obj = el as? kotlinx.serialization.json.JsonObject ?: return@mapNotNull null
            val name = obj.str("product_name") ?: obj.str("product_name_en") ?: return@mapNotNull null
            val brand = obj.str("brands")?.split(',')?.firstOrNull()?.trim()
            val code = obj.str("code")
            val n = obj["nutriments"] as? kotlinx.serialization.json.JsonObject
            val per100 = listOf(
                n?.num("energy-kcal_100g") ?: n?.num("energy-kcal") ?: 0f,
                n?.num("proteins_100g") ?: n?.num("proteins") ?: 0f,
                n?.num("carbohydrates_100g") ?: n?.num("carbohydrates") ?: 0f,
                n?.num("fat_100g") ?: n?.num("fat") ?: 0f,
                n?.num("fiber_100g") ?: n?.num("fiber") ?: 0f
            )
            val label = obj.num("serving_quantity")?.takeIf { it > 0f }
            val unit = (obj.str("serving_quantity_unit") ?: "g").lowercase().let { if (it == "ml" || it == "l") "ml" else "g" }
            val size = label ?: 100f
            val scale = size / 100f
            val household = label?.let { parseLabelHousehold(obj.str("serving_size"), it, size) }
            FoodItem(
                id = code?.let { "off_$it" } ?: stableOffId(name, brand, per100[0]),
                name = name, brand = brand, barcode = code,
                servingSize = size, servingUnit = unit,
                calories = per100[0] * scale, protein = per100[1] * scale, carbs = per100[2] * scale,
                fat = per100[3] * scale, fiber = per100[4] * scale,
                householdServings = household?.let { com.bytelog.app.recipes.HouseholdServings.encode(listOf(it)) }
            )
        }
    }

    /** "2 cookies (28 g)" -> 2 cookies, each half of the 28 g serving; null for "28 g" or no label. */
    fun parseLabelHousehold(servingText: String?, labelAmount: Float, referenceSize: Float): com.bytelog.app.recipes.HouseholdServing? {
        val m = Regex("""^\s*([\d.,]+)\s+([^\d(][^(]*?)\s*\([^)]*\)\s*$""").find(servingText ?: return null) ?: return null
        val count = m.groupValues[1].replace(',', '.').toFloatOrNull()?.takeIf { it > 0f } ?: return null
        val unit = com.bytelog.app.recipes.HouseholdServings.singular(m.groupValues[2])
        if (unit.isBlank() || com.bytelog.app.recipes.UnitConverter.canonical(unit) != null) return null
        // The label amount is the whole household serving; the food's reference serving is that same amount
        return com.bytelog.app.recipes.HouseholdServing(unit, (labelAmount / referenceSize) / count, count)
    }

    /** An Open Food Facts product without a barcode, identified by its name, brand and calories. */
    fun stableOffId(name: String, brand: String?, calories: Float): String {
        val key = "${name.trim().lowercase()}|${brand?.trim()?.lowercase().orEmpty()}|${Math.round(calories)}"
        val digest = java.security.MessageDigest.getInstance("SHA-1").digest(key.toByteArray())
        return "off_n" + digest.take(8).joinToString("") { "%02x".format(it) }
    }

    /** [first] then the foods of [second] not already in it (same barcode, or same name and brand). */
    fun mergeFoodResults(first: List<FoodItem>, second: List<FoodItem>): List<FoodItem> {
        val seen = HashSet<String>()
        fun key(f: FoodItem) = (f.barcode?.takeIf { it.isNotBlank() } ?: "${f.name.lowercase()}_${f.brand?.lowercase()}").trim()
        return (first + second).filter { seen.add(key(it)) }
    }
}
