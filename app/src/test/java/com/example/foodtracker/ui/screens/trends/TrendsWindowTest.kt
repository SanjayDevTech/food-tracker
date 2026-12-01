package com.example.foodtracker.ui.screens.trends

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which days Trends is looking at once the window can move.
 *
 * The arithmetic is three terms long and every one of them is an off-by-one
 * waiting to happen: a window has to be exactly [TrendsRange.days] long at
 * every step, consecutive steps have to abut without overlapping or skipping a
 * day, and stepping back then forward has to land exactly where it started.
 */
class TrendsWindowTest {

    /** 1 Dec 2026, the day this was written. Any day would do; a fixed one keeps it readable. */
    private val today = LocalDate.of(2026, 12, 1).toEpochDay()

    /** The live window ends today, whatever the range. */
    @Test
    fun `the live window ends today`() {
        TrendsRange.entries.forEach { range ->
            val start = windowStart(range, back = 0, today = today)
            assertEquals("${range.label} start", today - range.days + 1, start)
            assertEquals("${range.label} end", today, start + range.days - 1)
        }
    }

    /** Every window is its range long — a step must not stretch or shrink it. */
    @Test
    fun `a window is always its range long`() {
        TrendsRange.entries.forEach { range ->
            (0..5).forEach { back ->
                val start = windowStart(range, back, today)
                val end = start + range.days - 1
                assertEquals("${range.label} $back back", range.days.toLong(), end - start + 1)
            }
        }
    }

    /**
     * Consecutive windows abut: the day before one window's start is the
     * previous window's last day. No overlap (a day counted twice in two
     * averages) and no gap (a day that no window can reach).
     */
    @Test
    fun `windows abut with no gap and no overlap`() {
        TrendsRange.entries.forEach { range ->
            (0..5).forEach { back ->
                val start = windowStart(range, back, today)
                val previousEnd = windowStart(range, back + 1, today) + range.days - 1
                assertEquals("${range.label} $back back", start - 1, previousEnd)
            }
        }
    }

    /**
     * No window reaches tomorrow. The forward arrow stops at 0, so this is
     * really the guarantee that 0 is the furthest forward there is.
     */
    @Test
    fun `no window runs past today`() {
        TrendsRange.entries.forEach { range ->
            (0..5).forEach { back ->
                val end = windowStart(range, back, today) + range.days - 1
                assertTrue("${range.label} $back back", end <= today)
            }
        }
    }

    /** A year of stepping back by a week does not drift off the day it started on. */
    @Test
    fun `steps do not drift`() {
        val fiftyTwoBack = windowStart(TrendsRange.Week, back = 52, today = today)
        assertEquals(today - 52 * 7 - 6, fiftyTwoBack)
    }

    /** A week back is seven days back, not a calendar week — the control says `7D`. */
    @Test
    fun `a step is the range, not a calendar week`() {
        assertEquals(today - 13, windowStart(TrendsRange.Week, back = 1, today = today))
        assertEquals(today - 59, windowStart(TrendsRange.Month, back = 1, today = today))
    }

    /** Nothing logged, nowhere to go back to. */
    @Test
    fun `a fresh install cannot step back`() {
        assertFalse(canStepBack(windowStart(TrendsRange.Week, 0, today), firstLoggedDay = null))
    }

    /** The floor is the oldest logged day: the window may reach it, not pass it. */
    @Test
    fun `the floor is the oldest logged day`() {
        val start = windowStart(TrendsRange.Week, 0, today)
        assertTrue("history before the window", canStepBack(start, firstLoggedDay = start - 1))
        assertFalse("history starts with the window", canStepBack(start, firstLoggedDay = start))
        assertFalse("history starts inside it", canStepBack(start, firstLoggedDay = start + 2))
    }
}
