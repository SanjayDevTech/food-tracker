package com.example.foodtracker.ui.screens.addfood

import com.example.foodtracker.data.BarcodeProduct
import com.example.foodtracker.data.NutritionBasis
import com.example.foodtracker.data.Nutrients
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rule the barcode flow turns on: a packet's own figures are evidence and
 * an AI's are a guess, so the guess may land in gaps and nowhere else.
 */
class ScanCompletionTest {

    /** A packet that lists what a label must and nothing else. */
    private fun packet(
        calories: Double = 450.0,
        protein: Double = 7.0,
        servingGrams: Double = 40.0,
    ) = BarcodeProduct(
        name = "Crunchy Biscuit",
        brand = "Parle",
        barcode = "8901234567890",
        category = "Packaged",
        servingGrams = servingGrams,
        servingLabel = "1 pack (${servingGrams.toInt()} g)",
        perHundredG = Nutrients(calories = calories, protein = protein, carbs = 70.0, fat = 18.0),
        perServing = null,
        defaultBasis = NutritionBasis.Per100g,
    )

    private fun aiFilled(base: AddFoodFormState) = base.copy(
        calories = "999",
        protein = "99",
        iron = "2.1",
        vitaminB12 = "0.4",
        calcium = "",
    )

    @Test fun `the label survives an AI pass`() {
        val form = AddFoodFormState().withScannedProduct(packet(), NutritionBasis.Per100g)
        val merged = form.fillBlanksFrom(aiFilled(form))
        assertEquals("450", merged.calories)
        // formatField renders anything under 100 to two places.
        assertEquals("7.00", merged.protein)
    }

    @Test fun `AI lands only in the gaps`() {
        val form = AddFoodFormState().withScannedProduct(packet(), NutritionBasis.Per100g)
        assertEquals("", form.iron)
        val merged = form.fillBlanksFrom(aiFilled(form))
        assertEquals("2.1", merged.iron)
        assertEquals("0.4", merged.vitaminB12)
    }

    @Test fun `a gap the AI could not fill stays a gap`() {
        val form = AddFoodFormState().withScannedProduct(packet(), NutritionBasis.Per100g)
        val merged = form.fillBlanksFrom(aiFilled(form))
        assertEquals("", merged.calcium)
    }

    @Test fun `the form keeps its own serving, never the AI's`() {
        val form = AddFoodFormState().withScannedProduct(packet(servingGrams = 40.0), NutritionBasis.Per100g)
        val ai = form.copy(servingGrams = "30", servingLabel = "1 biscuit", basis = NutritionBasis.PerServing)
        val merged = form.fillBlanksFrom(ai)
        // Mixing the AI's serving scale into figures already on the pack's
        // scale is how micronutrients end up silently wrong by a factor.
        assertEquals("40", merged.servingGrams)
        assertEquals("1 pack (40 g)", merged.servingLabel)
        assertEquals(NutritionBasis.Per100g, merged.basis)
    }

    @Test fun `a macros-only packet has gaps worth offering to fill`() {
        val form = AddFoodFormState().withScannedProduct(packet(), NutritionBasis.Per100g)
        assertTrue(form.hasMissingNutrients)
    }

    @Test fun `a fully filled form is not offered the AI`() {
        var form = AddFoodFormState().withScannedProduct(packet(), NutritionBasis.Per100g)
        form = form.fillBlanksFrom(
            form.copy(
                iron = "1", calcium = "1", magnesium = "1", potassium = "1", zinc = "1",
                phosphorus = "1", selenium = "1", copper = "1", manganese = "1", choline = "1",
                vitaminA = "1", vitaminC = "1", vitaminD = "1", vitaminE = "1", vitaminK = "1",
                vitaminB12 = "1", folate = "1", vitaminB1 = "1", vitaminB2 = "1", vitaminB3 = "1",
                vitaminB6 = "1", omega3 = "1", cholesterol = "1", freeSugar = "1",
                solubleFiber = "1", insolubleFiber = "1", essentialAminoAcids = "1", leucine = "1",
            )
        )
        assertFalse(form.hasMissingNutrients)
    }

    @Test fun `the prompt pins the basis and carries the label's numbers`() {
        val form = AddFoodFormState().withScannedProduct(packet(), NutritionBasis.Per100g)
        val prompt = form.knownValuesPrompt()
        assertTrue(prompt, prompt.contains("per 100 g"))
        // formatField renders anything under 100 to two places, so protein is "7.00".
        assertTrue(prompt, prompt.contains("Calories 450 kcal"))
        assertTrue(prompt, prompt.contains("Protein 7.00 g"))
        assertTrue(prompt, prompt.contains("Carbs 70.00 g"))
        assertTrue(prompt, prompt.contains("Fat 18.00 g"))
    }

    @Test fun `the prompt carries the pack serving even on the per-100g basis`() {
        // The scan resolves per 100 g far more often than per serving, and the
        // pack size is what separates a 40 g sachet from the 300 g family pack.
        val form = AddFoodFormState().withScannedProduct(packet(), NutritionBasis.Per100g)
        val prompt = form.knownValuesPrompt()
        assertTrue(prompt, prompt.contains("pack serving is 40 g"))
        assertTrue(prompt, prompt.contains("1 pack (40 g)"))
    }

    @Test fun `the prompt carries the scanned barcode`() {
        val form = AddFoodFormState().withScannedProduct(packet(), NutritionBasis.Per100g)
        assertTrue(form.knownValuesPrompt(), form.knownValuesPrompt().contains("barcode 8901234567890"))
    }

    @Test fun `the prompt names what the scan left out`() {
        val form = AddFoodFormState().withScannedProduct(packet(), NutritionBasis.Per100g)
        val prompt = form.knownValuesPrompt()
        // Sodium and the micros are blank on this packet, so they are what the
        // model is being asked for — and Calories, which it has, is not.
        val asked = prompt.substringAfter("estimate them for this product: ")
        assertTrue(asked, asked.contains("Sodium"))
        assertTrue(asked, asked.contains("Iron"))
        assertTrue(asked, !asked.contains("Calories"))
    }

    @Test fun `a per-serving scan asks for per-serving values`() {
        val p = packet(servingGrams = 40.0).copy(
            perServing = Nutrients(calories = 180.0),
            defaultBasis = NutritionBasis.PerServing,
        )
        val form = AddFoodFormState().withScannedProduct(p, NutritionBasis.PerServing)
        val prompt = form.knownValuesPrompt()
        assertTrue(prompt, prompt.contains("Answer per serving"))
        assertTrue(prompt, prompt.contains("pack serving is 40 g"))
        assertTrue(prompt, prompt.contains("Calories 180 kcal"))
    }

    @Test fun `a scan seeds the barcode so the next scan finds it`() {
        val form = AddFoodFormState().withScannedProduct(packet(), NutritionBasis.Per100g)
        assertEquals("8901234567890", form.barcode)
        assertEquals("Crunchy Biscuit", form.name)
        assertEquals("Parle", form.brand)
    }
}
