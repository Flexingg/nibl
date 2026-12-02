package com.bytelog.app.recipes

/**
 * Everyday ingredients most home recipes are built from, in the plain, generic form a recipe means (raw meat,
 * dry grains). The pantry builder checks these against the user's library and fills the gaps with accurate foods,
 * so recipes match right away instead of falling back to a guess. Roughly most-used first.
 */
object PantryStaples {
    val ALL: List<String> = listOf(
        // Proteins
        "Chicken breast, raw", "Chicken thigh, boneless skinless, raw", "Ground beef 90% lean, raw", "Ground beef 80% lean, raw",
        "Ground turkey 93% lean, raw", "Pork loin, raw", "Bacon, raw", "Salmon fillet, raw", "Shrimp, raw", "Tuna, canned in water",
        "Egg, whole, large", "Egg white", "Tofu, firm", "Black beans, canned, drained", "Chickpeas, canned, drained",
        "Kidney beans, canned, drained", "Lentils, dry",
        // Dairy
        "Milk, 2%", "Milk, whole", "Butter, salted", "Heavy cream", "Sour cream", "Greek yogurt, plain, nonfat",
        "Cheddar cheese", "Mozzarella cheese, part skim", "Parmesan cheese, grated", "Cream cheese",
        // Grains and starches
        "White rice, long grain, dry", "Brown rice, dry", "Rolled oats, dry", "Pasta, dry", "All-purpose flour", "Bread, white",
        "Bread, whole wheat", "Flour tortilla", "Corn tortilla", "Potato, russet, raw", "Sweet potato, raw", "Quinoa, dry",
        "Breadcrumbs, plain",
        // Vegetables and fruit
        "Onion, yellow, raw", "Garlic, raw", "Carrot, raw", "Celery, raw", "Bell pepper, red, raw", "Tomato, raw",
        "Tomatoes, canned, diced", "Tomato paste", "Tomato sauce, canned", "Broccoli, raw", "Spinach, raw", "Zucchini, raw",
        "Mushrooms, white, raw", "Cucumber, raw", "Lettuce, romaine, raw", "Green beans, raw", "Corn, frozen", "Peas, frozen",
        "Jalapeño pepper, raw", "Avocado, raw", "Lemon juice", "Lime juice", "Banana, raw", "Apple, raw", "Blueberries, raw",
        "Strawberries, raw", "Cilantro, fresh", "Parsley, fresh", "Ginger root, raw",
        // Fats, sauces and condiments
        "Olive oil", "Vegetable oil", "Coconut oil", "Peanut butter", "Mayonnaise", "Soy sauce", "Ketchup", "Yellow mustard",
        "Honey", "Maple syrup", "Salsa", "Hot sauce", "Chicken broth", "Beef broth", "Vinegar, apple cider",
        // Baking and sweeteners
        "Granulated sugar", "Brown sugar", "Baking powder", "Baking soda", "Vanilla extract", "Cocoa powder, unsweetened",
        "Chocolate chips, semisweet", "Cornstarch",
        // Nuts and seeds
        "Almonds", "Walnuts", "Chia seeds",
        // Seasonings (near zero, but recipes list them)
        "Salt", "Black pepper", "Cumin, ground", "Chili powder", "Paprika", "Garlic powder", "Onion powder", "Oregano, dried",
        "Cinnamon, ground", "Italian seasoning"
    )
}
