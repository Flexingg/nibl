package com.bytelog.app.data.remote

import com.bytelog.app.data.local.model.FoodItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Food search without a server (Google Play build): Open Food Facts and USDA FoodData Central, asked directly.
 * Foods are "off_<barcode>" and "usda_<fdcId>", per reference serving, like the Sparky build's search results.
 *
 * [usdaKey]: a FoodData Central key (from the build, never committed); blank uses USDA's shared DEMO_KEY, which is
 * rate limited. Requests carry the app's name only, nothing about the user.
 */
class DirectFoodSearch(
    usdaKey: String?,
    private val userAgent: String = "Salt/1.0 (Android; https://cor925.com)",
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build(),
    private val offBase: String = "https://world.openfoodfacts.org",
    private val usdaBase: String = "https://api.nal.usda.gov/fdc/v1",
) : FoodSearchRemote {
    private val key = usdaKey?.trim()?.takeIf { it.isNotEmpty() } ?: "DEMO_KEY"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun get(url: String): String? {
        val req = Request.Builder().url(url).header("User-Agent", userAgent).header("Accept", "application/json").build()
        http.newCall(req).execute().use { r ->
            if (r.code == 404) return null
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            return r.body?.string()
        }
    }

    // ----- USDA FoodData Central ------------------------------------------------------------------------------------

    override suspend fun searchServerFoods(query: String): Result<List<FoodItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "$usdaBase/foods/search".toHttpUrl().newBuilder()
                .addQueryParameter("api_key", key)
                .addQueryParameter("query", query.trim())
                .addQueryParameter("pageSize", "25")
                .addQueryParameter("dataType", "Foundation,SR Legacy,Survey (FNDDS),Branded")
                .build().toString()
            parseUsda(get(url) ?: return@runCatching emptyList())
        }
    }

    // ----- Open Food Facts --------------------------------------------------------------------------------------------

    override suspend fun searchOpenFoodFacts(query: String, page: Int): Result<List<FoodItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "$offBase/cgi/search.pl".toHttpUrl().newBuilder()
                .addQueryParameter("search_terms", query.trim())
                .addQueryParameter("search_simple", "1")
                .addQueryParameter("action", "process")
                .addQueryParameter("json", "1")
                .addQueryParameter("page", page.coerceAtLeast(1).toString())
                .addQueryParameter("page_size", "20")
                .addQueryParameter("fields", OFF_FIELDS)
                .build().toString()
            SparkyApiClient.parseOffProducts(get(url) ?: return@runCatching emptyList())
        }
    }

    override suspend fun getFoodByBarcode(barcode: String): Result<FoodItem?> = withContext(Dispatchers.IO) {
        runCatching {
            val code = barcode.filter { it.isDigit() }.ifEmpty { return@runCatching null }
            val off = get("$offBase/api/v2/product/$code.json?fields=$OFF_FIELDS")?.let { body ->
                val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
                val product = root?.get("product") as? JsonObject
                if (product == null || (root["status"] as? JsonPrimitive)?.contentOrNull == "0") null
                else SparkyApiClient.parseOffProducts(buildJsonObject { put("products", buildJsonArray { add(product) }) }.toString())
                    .firstOrNull()?.copy(id = "off_$code", barcode = code)
            }
            off ?: runCatching { searchServerFoods(code).getOrThrow() }.getOrNull()
                ?.firstOrNull { it.barcode?.trimStart('0') == code.trimStart('0') }
        }
    }

    // ----- parsing -----------------------------------------------------------------------------------------------------

    internal fun parseUsda(body: String): List<FoodItem> {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return emptyList()
        val foods = root["foods"] as? JsonArray ?: return emptyList()
        return foods.mapNotNull { el -> (el as? JsonObject)?.let(::usdaFood) }
    }

    private fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
    private fun JsonObject.f(k: String) = (this[k] as? JsonPrimitive)?.let { it.floatOrNull ?: it.contentOrNull?.toFloatOrNull() }

    private fun usdaFood(o: JsonObject): FoodItem? {
        val id = (o["fdcId"] as? JsonPrimitive)?.longOrNull ?: return null
        val name = o.s("description")?.let(::tidyName) ?: return null
        // Search results list nutrients per 100 g (or 100 ml)
        val per100 = HashMap<String, Float>()
        (o["foodNutrients"] as? JsonArray)?.forEach { n ->
            val nut = n as? JsonObject ?: return@forEach
            val number = nut.s("nutrientNumber") ?: return@forEach
            val unit = nut.s("unitName")?.uppercase()
            val value = nut.f("value") ?: return@forEach
            when (number) {
                "208" -> if (unit == null || unit == "KCAL") per100["kcal"] = value
                "957", "958" -> if (unit == null || unit == "KCAL") per100.putIfAbsent("atwater", value)
                "203" -> per100["protein"] = value
                "205" -> per100["carbs"] = value
                "204" -> per100["fat"] = value
                "291" -> per100["fiber"] = value
            }
        }
        val kcal = per100["kcal"] ?: per100["atwater"] ?: return null
        val unitRaw = o.s("servingSizeUnit")?.lowercase()
        val unit = when (unitRaw) { "g", "grm" -> "g"; "ml", "mlt" -> "ml"; else -> null }
        val size = o.f("servingSize")?.takeIf { it > 0f && unit != null }
        val ref = size ?: 100f
        val scale = ref / 100f
        val household = size?.let { SparkyApiClient.parseLabelHousehold(o.s("householdServingFullText")?.let { h -> "$h (${it.toInt()} $unit)" }, it, ref) }
        val brand = o.s("brandName") ?: o.s("brandOwner")
        return FoodItem(
            id = "usda_$id", name = name, brand = brand?.let(::tidyName), barcode = o.s("gtinUpc"),
            servingSize = ref, servingUnit = unit ?: "g",
            calories = kcal * scale, protein = (per100["protein"] ?: 0f) * scale, carbs = (per100["carbs"] ?: 0f) * scale,
            fat = (per100["fat"] ?: 0f) * scale, fiber = (per100["fiber"] ?: 0f) * scale,
            householdServings = household?.let { com.bytelog.app.recipes.HouseholdServings.encode(listOf(it)) },
        )
    }

    /** USDA names are often SHOUTED ("CHEERIOS"); keep normal casing as is. */
    private fun tidyName(s: String): String =
        if (s.any { it.isLowerCase() }) s else s.lowercase().split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.titlecase() } }

    companion object {
        private const val OFF_FIELDS = "code,product_name,product_name_en,brands,nutriments,serving_quantity,serving_quantity_unit,serving_size"
    }
}
