package com.example.foodtracker.ui.screens.trends

import com.example.foodtracker.data.Nutrients
import com.example.foodtracker.data.db.FoodEntity
import com.example.foodtracker.data.db.FoodLogEntity
import com.example.foodtracker.data.db.FoodLogWithFood
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * What the top-foods section ranks, and by what.
 *
 * Worth pinning because the ranking is a decision, not an implementation
 * detail: ranked by frequency this section answers "what am I eating" with the
 * coffee, and nothing in the code would look wrong afterwards.
 */
class TallyFoodsTest {

    private fun row(id: Long, name: String, kcal: Double, day: Long = 0) =
        FoodLogWithFood(
            log = FoodLogEntity(
                foodId = id,
                dateEpochDay = day,
                mealType = "LUNCH",
                servings = 1.0,
                grams = 100.0,
                loggedAtMillis = 0,
            ),
            food = FoodEntity(id = id, name = name, category = "test"),
        ) to Nutrients(calories = kcal)

    /** The thesis: one heavy meal outranks nine light ones. */
    @Test
    fun `heaviest first, not most frequent`() {
        val coffee = (1..9).map { row(1, "Coffee", 20.0) }
        val biryani = listOf(row(2, "Biryani", 900.0))

        val tally = tallyFoods(coffee + biryani)

        assertEquals(listOf("Biryani", "Coffee"), tally.map { it.name })
        assertEquals(900.0, tally[0].calories, 0.001)
        assertEquals(180.0, tally[1].calories, 0.001)
    }

    /** The count survives the ranking — it is the row's detail line. */
    @Test
    fun `times counts entries, not days`() {
        val tally = tallyFoods(
            listOf(
                row(1, "Idli", 60.0, day = 10),
                row(1, "Idli", 60.0, day = 10),
                row(1, "Idli", 60.0, day = 11),
            ),
        )
        assertEquals(1, tally.size)
        assertEquals(3, tally.single().times)
        assertEquals(180.0, tally.single().calories, 0.001)
    }

    /** Two foods that share a name are still two foods. */
    @Test
    fun `grouped by id, not by name`() {
        val tally = tallyFoods(listOf(row(1, "Dosa", 200.0), row(2, "Dosa", 150.0)))
        assertEquals(2, tally.size)
        assertEquals(listOf(1L, 2L), tally.map { it.id })
    }

    /** Nothing logged, nothing to rank. */
    @Test
    fun `an empty window tallies to nothing`() {
        assertEquals(emptyList<FoodTally>(), tallyFoods(emptyList()))
    }
}
