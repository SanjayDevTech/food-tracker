package com.example.foodtracker.ui.screens.trends

import com.example.foodtracker.data.Nutrients
import org.junit.Assert.assertEquals
import org.junit.Test

class TrendsMathTest {
    private val week = (100L..106L).toList()
    private fun day(kcal: Double, carbs: Double) = Nutrients.Zero.copy(calories = kcal, carbs = carbs)

    @Test fun macroBucketAveragesLoggedDaysOnly() {
        // 3 of 7 days logged, 60 g carbs each: the bar is 60, not 60 × 3/7.
        val byDay = mapOf(100L to day(2000.0, 60.0), 102L to day(1800.0, 60.0), 105L to day(1900.0, 60.0))
        val bars = bucketMacros(week, byDay, { it.toString() }, bucketSize = 7)
        assertEquals(1, bars.size)
        assertEquals(60.0, bars.single().carbs, 1e-9)
    }

    @Test fun anEmptyBucketIsZero() {
        val bars = bucketMacros(week, emptyMap(), { it.toString() }, bucketSize = 7)
        assertEquals(0.0, bars.single().carbs, 0.0)
    }

    @Test fun waterAveragesDaysWithWater() {
        // History shorter than the range: two days logged in a week.
        assertEquals(2000, waterAverage(week, mapOf(103L to 1500, 104L to 2500)))
        assertEquals(0, waterAverage(week, emptyMap()))
    }

    @Test fun livewindowLeavesTodayOut() {
        val logged = setOf(103L, 106L)
        val days = averagingDays(week, today = 106L, live = true) { it in logged }
        assertEquals(week.dropLast(1), days)
    }

    @Test fun todayCountsWhenItIsTheOnlyDay() {
        val days = averagingDays(week, today = 106L, live = true) { it == 106L }
        assertEquals(week, days)
    }

    @Test fun pastWindowsKeepEveryDay() {
        assertEquals(week, averagingDays(week, today = 200L, live = false) { true })
    }

    @Test fun averageOverLoggedDays() {
        val byDay = mapOf(100L to day(2000.0, 50.0), 101L to day(1000.0, 70.0))
        assertEquals(60.0, averageOverLogged(listOf(100L, 101L), byDay) { it.carbs }, 1e-9)
        assertEquals(0.0, averageOverLogged(emptyList(), byDay) { it.carbs }, 0.0)
    }
}
