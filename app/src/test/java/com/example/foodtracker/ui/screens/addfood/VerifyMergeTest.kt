package com.example.foodtracker.ui.screens.addfood

import com.example.foodtracker.data.NutritionBasis
import org.junit.Assert.assertEquals
import org.junit.Test

class VerifyMergeTest {
    private val first = AddFoodFormState(calories = "200", protein = "5.00", basis = NutritionBasis.PerServing)
    private val verified = first.copy(calories = "180", protein = "6.00")

    @Test fun untouchedFieldsTakeTheVerifiedValue() {
        val merged = mergeVerified(first, first, verified)
        assertEquals("180", merged.calories)
        assertEquals("6.00", merged.protein)
    }

    @Test fun anEditMadeWhileVerifyingStays() {
        val edited = first.copy(calories = "250")
        val merged = mergeVerified(edited, first, verified)
        assertEquals("250", merged.calories)
        assertEquals("6.00", merged.protein)
    }

    @Test fun aSwitchedBasisKeepsEverything() {
        val switched = first.copy(basis = NutritionBasis.Per100g)
        assertEquals(switched, mergeVerified(switched, first, verified))
    }
}
