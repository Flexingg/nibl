package com.bytelog.app.research

import com.bytelog.app.data.local.model.FoodItem
import com.bytelog.app.data.remote.SparkyApiClient
import com.bytelog.app.data.remote.SparkyTools
import com.bytelog.app.data.repository.RecipeDraft
import com.bytelog.app.recipes.ImportedRecipe
import com.bytelog.app.recipes.IngredientLineParser
import com.bytelog.app.recipes.IngredientMatch
import com.bytelog.app.recipes.IngredientMatching
import com.bytelog.app.recipes.MatchSource
import com.bytelog.app.recipes.PantryStaples
import com.bytelog.app.recipes.RecipeStep
import com.bytelog.app.recipes.SiteNutrition
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** A recipe pipeline with a few foods: chicken (per 100 g), rice (per 100 g, dry) and garlic (per clove). */
private class FakeRecipes : RecipeBackend {
    val chicken = FoodItem(id = "f-chicken", name = "Chicken breast, raw", servingSize = 100f, servingUnit = "g", calories = 120f, protein = 22.5f, carbs = 0f, fat = 2.6f)
    val rice = FoodItem(id = "f-rice", name = "White rice, long grain, dry", servingSize = 100f, servingUnit = "g", calories = 365f, protein = 7.1f, carbs = 80f, fat = 0.7f)
    val garlic = FoodItem(id = "f-garlic", name = "Garlic, raw", servingSize = 1f, servingUnit = "clove", calories = 4.5f, protein = 0.2f, carbs = 1f, fat = 0f)
    val foods = mutableMapOf(chicken.id to chicken, rice.id to rice, garlic.id to garlic)
    var site: SiteNutrition? = SiteNutrition(calories = 480f)
    val saved = mutableListOf<RecipeDraft>()
    val url = "https://cook.test/chicken-rice"

    override suspend fun read(url: String) = Result.success(ImportedRecipe(
        name = "Garlic Chicken and Rice", sourceUrl = url, yieldServings = 4.0,
        ingredientLines = listOf("1 lb chicken breast", "1 cup white rice", "3 cloves garlic", "1 tsp smoked paprika"),
        steps = listOf(RecipeStep("Cook the rice."), RecipeStep("Brown the chicken with the garlic.")),
        siteNutrition = site
    ))

    override suspend fun match(lines: List<String>) = lines.map { line ->
        val parsed = IngredientLineParser.parse(line)
        val food = foods.values.firstOrNull { IngredientMatching.score(parsed.name, it) >= 0.6f }
        if (food == null) IngredientMatch(parsed = parsed) else IngredientMatching.matchWith(parsed, food, MatchSource.LIBRARY)
    }

    override suspend fun food(id: String) = foods[id]
    override suspend fun save(draft: RecipeDraft): Result<String> { saved += draft; return Result.success("tpl-1") }
    override suspend fun pantryCheck(names: List<String>, missingWanted: Int): List<Pair<String, FoodItem?>> {
        val out = mutableListOf<Pair<String, FoodItem?>>()
        for (n in names) {
            if (out.count { it.second == null } >= missingWanted) break
            out += n to foods.values.firstOrNull { IngredientMatching.score(n, it) >= 0.75f }
        }
        return out
    }
}

class RecipeToolsTest {
    private val recipes = FakeRecipes()
    private val tools = RecipeTools(recipes)

    private fun ingredients(chickenUnit: String = "lb") = """[
        {"line":"1 lb chicken breast","food_id":"f-chicken","food_name":"Chicken breast, raw","quantity":1,"unit":"$chickenUnit"},
        {"line":"1 cup white rice","food_id":"f-rice","food_name":"White rice","quantity":185,"unit":"g"},
        {"line":"3 cloves garlic","food_id":"f-garlic","food_name":"Garlic","quantity":3,"unit":"clove"}
    ]"""

    @Test fun readingARecipeShowsWhatMatchesAndWhatIsMissing() = runBlocking {
        val out = tools.run("read_recipe", obj("""{"url":"${recipes.url}"}"""))
        assertFalse(out.text, out.isError)
        assertTrue(out.text, out.text.contains("Garlic Chicken and Rice") && out.text.contains("serves 4"))
        assertTrue(out.text, out.text.contains("480 kcal"))                                   // the site's own figure
        assertTrue(out.text, out.text.contains("food_id f-chicken"))
        assertTrue(out.text, out.text.contains("\"1 tsp smoked paprika\" → ✗ no food"))
    }

    @Test fun checkingAddsUpPerIngredientAndPerServing() = runBlocking {
        tools.run("read_recipe", obj("""{"url":"${recipes.url}"}"""))
        val out = tools.run("check_recipe", obj("""{"name":"Garlic Chicken and Rice","servings":4,"source_url":"${recipes.url}","ingredients":${ingredients()}}"""))
        assertFalse(out.text, out.isError)
        // 1 lb = 453.6 g of chicken at 120 kcal/100 g = 544; 185 g rice = 675; 3 cloves = 13.5 → 1233 in all, 308 a serving
        assertTrue(out.text, out.text.contains("Whole recipe: 1233 kcal"))
        assertTrue(out.text, out.text.contains("Per serving: 308 kcal"))
        // 308 against the site's 480 is 36% below: flagged
        assertTrue(out.text, out.text.contains("below the site's 480 kcal"))
        assertTrue("nothing saved by a check", recipes.saved.isEmpty())
    }

    @Test fun anAmountThatDoesNotConvertIsRefusedNotGuessed() = runBlocking {
        // "1 cup" of garlic measured in cloves can't be worked out (it would otherwise count as 1 clove)
        val out = tools.run("check_recipe", obj("""{"name":"X","servings":1,"ingredients":[{"line":"1 cup garlic","food_id":"f-garlic","quantity":1,"unit":"cup"}]}"""))
        assertTrue(out.isError)
        assertTrue(out.text, out.text.contains("measured in \"clove\""))
        val missing = tools.run("check_recipe", obj("""{"name":"X","servings":1,"ingredients":[{"line":"1 egg","food_id":"nope","quantity":1,"unit":"large"}]}"""))
        assertTrue(missing.isError)
        assertTrue(missing.text, missing.text.contains("no food with id nope"))
    }

    @Test fun savingKeepsTheDirectionsAndSourceOfTheRecipeRead() = runBlocking {
        recipes.site = null
        tools.run("read_recipe", obj("""{"url":"${recipes.url}"}"""))
        val out = tools.run("save_recipe", obj("""{"name":"Garlic Chicken and Rice","servings":4,"source_url":"${recipes.url}","ingredients":${ingredients()}}"""))
        assertFalse(out.text, out.isError)
        assertTrue(out.text, out.text.contains("Saved recipe"))
        val draft = recipes.saved.single()
        assertEquals(4f, draft.servings)
        assertEquals(recipes.url, draft.sourceUrl)
        assertEquals(2, draft.steps.size)
        assertEquals(listOf("f-chicken", "f-rice", "f-garlic"), draft.ingredients.map { it.food?.id })
        assertEquals("lb", draft.ingredients.first().unit)
        // Each ingredient is saved under its parsed name, so the next recipe with "chicken breast" finds this food
        assertEquals("chicken breast", draft.ingredients.first().parsed.name.lowercase())
        assertTrue(draft.ingredients.all { it.include && !it.needsReview })
    }

    @Test fun theApprovalSaysWhatIsSavedAndListsEachIngredient() {
        val args = obj("""{"name":"Garlic Chicken and Rice","servings":4,"calories_per_serving":308,"ingredients":${ingredients()}}""")
        assertTrue(tools.isWrite("save_recipe"))
        assertFalse(tools.isWrite("check_recipe"))
        assertEquals("Save recipe \"Garlic Chicken and Rice\" · 4 servings · 3 ingredients · about 308 kcal a serving", tools.approvalLines("save_recipe", args).single())
        assertEquals("1 lb chicken breast → 1 lb Chicken breast, raw", tools.approvalDetails("save_recipe", args).first())
    }

    @Test fun pantryGapsListsMissingStaplesABatchAtATime() = runBlocking {
        val out = tools.run("pantry_gaps", obj("""{"limit":5}"""))
        assertFalse(out.text, out.isError)
        assertTrue(out.text, out.text.contains("No food yet for these 5:"))
        assertTrue(out.text, out.text.contains("Chicken breast, raw → Chicken breast, raw"))     // covered, not listed as missing
        assertTrue(out.text, out.text.contains("more everyday ingredients not checked yet"))
        // Named ingredients are all checked, and the user's "no thanks" are skipped
        val named = tools.run("pantry_gaps", obj("""{"names":["Garlic, raw","Fish sauce","Gochujang"],"skip":["gochujang"]}"""))
        assertTrue(named.text, named.text.contains("No food yet for these 1:\n- Fish sauce"))
        assertFalse(named.text, named.text.contains("Gochujang"))
        assertTrue(PantryStaples.ALL.size > 80)
    }

    // ----- in the assistant -----

    private class Script(private val turns: List<LlmTurn>) : LlmProvider {
        override val id = ProviderId.DEEPSEEK
        override val searchesWebNatively = false
        var tools: List<ToolSpec> = emptyList(); var system = ""
        val results = mutableListOf<List<ToolResult>>()
        override fun newSession(system: String, history: List<ChatTurn>, userText: String, tools: List<ToolSpec>): LlmSession {
            this.tools = tools; this.system = system
            var step = 0
            return object : LlmSession { override suspend fun next(toolResults: List<ToolResult>): LlmTurn { results += toolResults; return turns[step++] } }
        }
        override suspend fun listModels() = Result.success(emptyList<String>())
    }

    private object NoSparky : SparkyToolBackend {
        override suspend fun listTools() = Result.success(emptyList<ToolSpec>())
        override suspend fun call(name: String, args: JsonObject) = Result.success(ToolOutput("", false))
    }

    private fun agent(provider: LlmProvider, categories: Set<String> = SparkyTools.allSlugs, confirm: suspend (PendingAction) -> Boolean) = ResearchAgent(
        provider, NoSparky, null, WebFetcher(), categories, askBeforeWriting = true, confirm = confirm, today = { LocalDate.of(2026, 12, 2) },
        foodTools = FoodLibraryTools(SparkyApiClient(baseUrl = "http://127.0.0.1:9", apiKey = "k")), recipeTools = tools
    )

    @Test fun theAssistantReadsFreelyAndAsksBeforeSaving() = runBlocking {
        val provider = Script(listOf(
            LlmTurn("", listOf(ToolCall("1", "read_recipe", obj("""{"url":"${recipes.url}"}""")))),
            LlmTurn("", listOf(ToolCall("2", "save_recipe", obj("""{"name":"Garlic Chicken and Rice","servings":4,"source_url":"${recipes.url}","ingredients":${ingredients()}}""")))),
            LlmTurn("Saved: 308 kcal a serving.")
        ))
        val asked = mutableListOf<PendingAction>()
        val r = agent(provider) { asked += it; true }.run(emptyList(), "Build me garlic chicken and rice").getOrThrow()
        assertTrue(provider.tools.any { it.name == "read_recipe" } && provider.tools.any { it.name == "pantry_gaps" })
        assertTrue(provider.system, provider.system.contains("pantry_gaps"))
        assertEquals("only the save asked", 1, asked.size)
        assertTrue(asked.single().summary, asked.single().summary.startsWith("Save recipe \"Garlic Chicken and Rice\""))
        assertEquals(3, asked.single().items.size)
        assertEquals(1, recipes.saved.size)
        assertTrue(r.wroteData)
        // What a recipe page says reaches the model marked as untrusted
        assertTrue(provider.results[1].single().text.contains("<untrusted_web_content"))
    }

    @Test fun aDeclinedSaveSavesNothing() = runBlocking {
        val provider = Script(listOf(
            LlmTurn("", listOf(ToolCall("2", "save_recipe", obj("""{"name":"X","servings":4,"ingredients":${ingredients()}}""")))),
            LlmTurn("Okay, not saved.")
        ))
        agent(provider) { false }.run(emptyList(), "save it").getOrThrow()
        assertTrue(recipes.saved.isEmpty())
        assertTrue(provider.results[1].single().isError)
    }

    @Test fun withoutTheFoodToolSettingTheRecipeToolsAreLeftOut() = runBlocking {
        val provider = Script(listOf(LlmTurn("Hi")))
        agent(provider, categories = SparkyTools.allSlugs - "food") { true }.run(emptyList(), "hi").getOrThrow()
        assertNull(provider.tools.firstOrNull { it.name == "save_recipe" })
        assertNotNull(provider.system)
    }
}
