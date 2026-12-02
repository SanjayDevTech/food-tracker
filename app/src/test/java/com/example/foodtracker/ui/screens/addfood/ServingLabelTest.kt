package com.example.foodtracker.ui.screens.addfood

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ServingLabelTest {
    private fun grams(s: AddFoodFormState, g: String) = followServingLabel(s, s.copy(servingGrams = g))
    private fun label(s: AddFoodFormState, l: String) = followServingLabel(s, s.copy(servingLabel = l))

    @Test fun autoLabelFollowsGrams() {
        var s = AddFoodFormState()
        s = grams(s, "")   // cleared on the way to a new number
        assertEquals("1 serving (100 g)", s.servingLabel)
        s = grams(s, "3")
        s = grams(s, "30")
        assertEquals("1 serving (30 g)", s.servingLabel)
        s = grams(s, "12.5")
        assertEquals("1 serving (12.5 g)", s.servingLabel)
    }

    @Test fun aTypedLabelIsNeverRewritten() {
        var s = label(AddFoodFormState(), "1 bowl")
        assertFalse(s.servingLabelIsAuto)
        s = grams(s, "250")
        assertEquals("1 bowl", s.servingLabel)
    }
}
