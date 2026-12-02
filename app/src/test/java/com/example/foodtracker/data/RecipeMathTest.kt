package com.example.foodtracker.data

import com.example.foodtracker.data.db.IndianFoodSeed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeMathTest {

    private fun seed(uuid: String) = IndianFoodSeed.ALL.first { it.clientUuid == uuid }

    private val egg = seed("f81ad5fa-49aa-416b-9a3b-edf50e4d873c")
    private val smallOnion = seed("b0015a92-af87-4c5b-ae4c-ca6d3acda839")
    private val groundnutOil = seed("1362fbab-d4ee-4714-8f53-75b2cca276e1")

    /** Two eggs, five small onions and about 6 ml of groundnut oil. */
    private val omelette = listOf(
        RecipeLine(egg, 100.0, "2 × Medium"),
        RecipeLine(smallOnion, 25.0),
        RecipeLine(groundnutOil, 5.5),
    )

    @Test fun omeletteAddsUpItsIngredients() {
        val n = RecipeMath.total(omelette)
        // 143 (egg) + 18 (onion) + 48.6 (oil)
        assertEquals(209.6, n.calories, 0.1)
        assertEquals(13.2, n.protein, 0.1)
        assertEquals(15.0, n.fat, 0.1)
        // The oil brings groundnut's saturated fat, not palmolein's.
        assertEquals(3.1 + 5.5 * 0.169, n.saturatedFat, 0.05)
    }

    @Test fun oneServingIsTheWholeDishByRawWeight() {
        val food = RecipeMath.toFood("Omelette", omelette, servings = 1.0, cookedGrams = null)
        assertTrue(food.isCustom)
        assertTrue(food.isRecipe)
        assertEquals(130.5, food.servingGrams, 0.01)
        assertEquals(209.6, food.servingCalories(), 0.2)
    }

    @Test fun cookedWeightChangesGramsNotTotals() {
        // Cooked down to 110 g: same calories per serving, denser per 100 g.
        val food = RecipeMath.toFood("Omelette", omelette, servings = 1.0, cookedGrams = 110.0)
        assertEquals(110.0, food.servingGrams, 0.01)
        assertEquals(209.6, food.servingCalories(), 0.2)
        assertEquals(209.6 / 1.1, food.calories, 0.2)
        assertEquals(110.0, food.recipeCookedGrams!!, 0.0)
    }

    @Test fun servingsSplitTheTotal() {
        val food = RecipeMath.toFood("Omelette", omelette, servings = 2.0, cookedGrams = null)
        assertEquals(65.25, food.servingGrams, 0.06)
        assertEquals(104.8, food.servingCalories(), 0.2)
        assertEquals(104.8, RecipeMath.perServing(omelette, 2.0).calories, 0.1)
    }

    @Test fun aBreakdownIsOnlyKeptWhenEveryIngredientHasOne() {
        // Egg carries an amino-acid profile; the onion has protein but none.
        val n = RecipeMath.total(omelette)
        assertEquals(0.0, n.essentialAminoAcids, 0.0)
        assertEquals(0.0, n.leucine, 0.0)
        // Egg alone keeps its own.
        val eggOnly = RecipeMath.total(listOf(RecipeLine(egg, 100.0)))
        assertTrue(eggOnly.essentialAminoAcids > 0.0)
    }

    @Test fun editingInPlaceKeepsTheRowsIdentity() {
        val first = RecipeMath.toFood("Omelette", omelette, 1.0, null)
            .copy(id = 42, isFavourite = true)
        val edited = RecipeMath.toFood("Omelette", omelette.dropLast(1), 1.0, null, existing = first)
        assertEquals(42L, edited.id)
        assertEquals(first.clientUuid, edited.clientUuid)
        assertTrue(edited.isFavourite)
        assertTrue(edited.calories < first.calories)
    }

    @Test fun emptyRecipeIsZeroNotNaN() {
        assertEquals(0.0, RecipeMath.per100g(emptyList(), null).calories, 0.0)
        assertEquals(0.0, RecipeMath.servingGrams(emptyList(), 1.0, null), 0.0)
        assertNull(RecipeMath.toFood("x", emptyList(), 1.0, 0.0).recipeCookedGrams)
    }

    @Test fun everyOilIngredientMatchesItsCookingOil() {
        val oils = mapOf(
            "1362fbab-d4ee-4714-8f53-75b2cca276e1" to CookingOil.Groundnut,
            "afc0721a-0ad7-4a2f-88c6-b9554dcad963" to CookingOil.Gingelly,
            "eb8a0b2a-2d2b-4b3a-865e-335de85b0e06" to CookingOil.Coconut,
            "4d73961c-5235-41cd-8baf-40a38f99e1d5" to CookingOil.Palmolein,
            "a99f3a4a-a676-4efa-bdef-6d3e1228934b" to CookingOil.Sunflower,
            "c722a6c5-fb42-4a6f-b27b-8cf98cca74bd" to CookingOil.Mustard,
        )
        for ((uuid, oil) in oils) {
            val f = seed(uuid)
            assertEquals(100.0, f.fat, 0.0)
            assertEquals(oil.saturatedFat, f.saturatedFat, 0.0)
            assertEquals(oil.omega3, f.omega3, 0.0)
            assertEquals(oil.vitaminE, f.vitaminE, 0.0)
        }
    }

    @Test fun commonIngredientsAllExist() {
        val catalogueUuids = java.io.File("src/main/assets/food_catalogue.json").readText()
        val seedUuids = IndianFoodSeed.ALL.map { it.clientUuid }.toSet()
        for (uuid in RecipeRepository.COMMON_INGREDIENTS) {
            assertTrue("$uuid is in neither the seed nor the catalogue", uuid in seedUuids || uuid in catalogueUuids)
        }
    }
}
