package com.bytelog.app.data.remote

import com.bytelog.app.data.local.model.FoodItem

/** Nutrition for one serving of a food. Null means "not recorded". */
data class FoodNutrients(
    val servingSize: Float = 100f,
    val servingUnit: String = "g",
    val calories: Float = 0f,
    val protein: Float = 0f,
    val carbs: Float = 0f,
    val fat: Float = 0f,
    val fiber: Float? = null,
    val sugars: Float? = null,
    val saturatedFat: Float? = null,
    val sodium: Float? = null,
    val cholesterol: Float? = null,
    val potassium: Float? = null
)

/** A food in the user's library: its details plus its default serving. */
data class LibraryFood(
    val id: String,
    val name: String,
    val brand: String? = null,
    val barcode: String? = null,
    val userId: String? = null,
    val isCustom: Boolean = false,
    val providerType: String? = null,
    val variantId: String? = null,
    val nutrients: FoodNutrients = FoodNutrients(),
    /** The food's other servings ("2 cookies", "1 cup"), relative to [nutrients]' serving. */
    val households: List<com.bytelog.app.recipes.HouseholdServing> = emptyList()
) {
    fun toFoodItem(base: FoodItem? = null): FoodItem = (base ?: FoodItem(id = id, name = name)).copy(
        id = id, name = name, brand = brand, barcode = barcode,
        servingSize = nutrients.servingSize, servingUnit = nutrients.servingUnit,
        calories = nutrients.calories, protein = nutrients.protein, carbs = nutrients.carbs, fat = nutrients.fat,
        fiber = nutrients.fiber ?: 0f,
        householdServings = com.bytelog.app.recipes.HouseholdServings.encode(households) ?: base?.householdServings
    )

    companion object {
        const val UNNAMED = "Unnamed food"
    }
}
