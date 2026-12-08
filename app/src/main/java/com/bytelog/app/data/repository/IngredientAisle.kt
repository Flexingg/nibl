package com.bytelog.app.data.repository

/**
 * Grocery aisle sections for cleanly grouping meal-plan and ad-hoc shopping list items.
 */
enum class IngredientAisle(val label: String, val sortOrder: Int) {
    PRODUCE("Produce", 0),
    MEAT_SEAFOOD("Meat & Seafood", 1),
    DAIRY_EGGS("Dairy & Eggs", 2),
    BAKERY("Bakery & Bread", 3),
    PANTRY("Pantry & Dry Goods", 4),
    FROZEN("Frozen", 5),
    BEVERAGES("Beverages", 6),
    OTHER("Other", 7);

    companion object {
        private val PRODUCE_KW = listOf(
            "apple", "banana", "berry", "blueberr", "strawberr", "raspberr", "spinach", "lettuce", "kale",
            "tomato", "onion", "garlic", "pepper", "broccoli", "carrot", "celery", "cucumber", "avocado",
            "potato", "sweet potato", "lemon", "lime", "orange", "grape", "mango", "peach", "pear",
            "mushroom", "zucchini", "squash", "corn", "cilantro", "parsley", "basil", "ginger", "cabbage",
            "asparagus", "cauliflower", "green bean", "salad", "herb", "jalapeno", "scallion", "chive",
        )
        private val MEAT_KW = listOf(
            "chicken", "beef", "steak", "pork", "turkey", "bacon", "sausage", "ham", "lamb", "salmon",
            "tuna", "shrimp", "tilapia", "cod", "fish", "ground", "breast", "thigh", "tenderloin", "rib",
            "meatball", "jerky", "salami", "prosciutto", "deli", "rotisserie",
        )
        private val DAIRY_KW = listOf(
            "milk", "cheese", "yogurt", "greek yogurt", "cottage", "butter", "cream", "egg", "eggs",
            "egg white", "sour cream", "mozzarella", "cheddar", "parmesan", "feta", "ricotta", "kefir",
            "half and half", "whey", "ghee",
        )
        private val BAKERY_KW = listOf(
            "bread", "bagel", "tortilla", "wrap", "bun", "roll", "pita", "english muffin", "croissant",
            "sourdough", "brioche", "naan", "ciabatta", "toast",
        )
        private val FROZEN_KW = listOf(
            "frozen", "ice cream", "edamame", "waffle", "popsicle", "sorbet", "tater tot", "fries",
        )
        private val BEV_KW = listOf(
            "water", "coffee", "tea", "juice", "soda", "sparkling", "kombucha", "almond milk", "oat milk",
            "energy drink", "espresso", "matcha", "broth", "stock", "la croix", "electrolyte",
        )
        private val PANTRY_KW = listOf(
            "rice", "pasta", "oat", "oats", "quinoa", "flour", "sugar", "oil", "olive oil", "vinegar",
            "sauce", "salsa", "bean", "lentil", "chickpea", "peanut butter", "almond butter", "honey",
            "maple", "spice", "salt", "cinnamon", "cumin", "paprika", "soy sauce", "teriyaki", "ketchup",
            "mustard", "mayo", "cereal", "granola", "cracker", "chip", "nut", "almond", "walnut",
            "cashew", "chia", "flax", "protein powder", "canned", "soup", "noodle", "ramen", "macaroni",
        )

        fun classify(name: String): IngredientAisle {
            val lower = name.trim().lowercase()
            return when {
                FROZEN_KW.any { lower.contains(it) } -> FROZEN
                MEAT_KW.any { lower.contains(it) } -> MEAT_SEAFOOD
                DAIRY_KW.any { lower.contains(it) } -> DAIRY_EGGS
                PRODUCE_KW.any { lower.contains(it) } -> PRODUCE
                BAKERY_KW.any { lower.contains(it) } -> BAKERY
                BEV_KW.any { lower.contains(it) } -> BEVERAGES
                PANTRY_KW.any { lower.contains(it) } -> PANTRY
                else -> OTHER
            }
        }
    }
}
