package com.example.foodtracker.ui.screens.you

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.roundToInt

class StepValueTest {
    private val range = 18f..200f
    private fun kg(f: Float) = (f * 10).roundToInt() / 10.0

    @Test fun thirtyStepsUpFrom72Reach75() {
        var v = 72f
        repeat(30) { v = kg(stepValue(v, 0.1f, range)).toFloat() }
        assertEquals(75.0, kg(v), 0.0)
    }

    @Test fun everyStepDownMovesOneTick() {
        var v = 130f
        repeat(100) { i ->
            v = kg(stepValue(v, -0.1f, range)).toFloat()
            assertEquals(130.0 - (i + 1) * 0.1, kg(v), 1e-9)
        }
    }

    @Test fun clampsAtTheEnds() {
        assertEquals(200f, stepValue(200f, 0.1f, range), 0f)
        assertEquals(18f, stepValue(18f, -0.1f, range), 0f)
    }
}
