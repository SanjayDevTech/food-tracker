package com.example.foodtracker.ui.components

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The arithmetic under the range calendar: which slot a day lands in, and
 * what a tap means.
 *
 * Both are the kind of thing that looks right on the screen you developed on
 * and is wrong on somebody else's. The grid depends on which day the locale
 * starts its week, which is Sunday here and Monday across most of Europe; the
 * tap rule has four branches and only two of them come up in casual use.
 */
class RangeCalendarTest {

    private val monday = DayOfWeek.MONDAY
    private val sunday = DayOfWeek.SUNDAY

    private fun day(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d)

    /** Always six rows, so paging a month cannot resize the dialog. */
    @Test
    fun `every month is six weeks of seven`() {
        listOf(
            YearMonth.of(2026, 2), // 28 days, and 2026-02-01 is a Sunday
            YearMonth.of(2026, 11),
            YearMonth.of(2024, 2), // leap
            YearMonth.of(2026, 8), // 31 days starting on a Saturday
        ).forEach { month ->
            listOf(monday, sunday).forEach { first ->
                val grid = monthGrid(month, first)
                assertEquals("$month from $first", 42, grid.size)
                assertEquals(
                    "$month from $first keeps every day",
                    month.lengthOfMonth(),
                    grid.count { it != null },
                )
            }
        }
    }

    /**
     * The first of the month lands under the right column heading. November
     * 2026 opens on a Sunday: last in a week that starts on Monday, first in
     * one that starts on Sunday.
     */
    @Test
    fun `the month starts under its own weekday`() {
        assertEquals(day(2026, 11, 1), monthGrid(YearMonth.of(2026, 11), monday)[6])
        assertNull(monthGrid(YearMonth.of(2026, 11), monday)[5])
        assertEquals(day(2026, 11, 1), monthGrid(YearMonth.of(2026, 11), sunday)[0])
    }

    /** The days inside a month run in order with no gaps. */
    @Test
    fun `the days are consecutive`() {
        val days = monthGrid(YearMonth.of(2026, 11), monday).filterNotNull()
        assertEquals(30, days.size)
        days.zipWithNext { a, b -> assertEquals(a.plusDays(1), b) }
    }

    /** Seven headings, starting on the locale's own first day. */
    @Test
    fun `the headings start where the week does`() {
        assertEquals(7, weekdayInitials(monday, Locale.UK).size)
        assertEquals(
            weekdayInitials(sunday, Locale.US),
            weekdayInitials(monday, Locale.US).let { it.takeLast(1) + it.dropLast(1) },
        )
    }

    /** The first tap starts a range that has no end yet. */
    @Test
    fun `a tap on nothing starts a range`() {
        val range = (null as DayRange?).afterTap(100)
        assertEquals(DayRange(100), range)
        assertNull(range.end)
        assertEquals(1, range.days)
    }

    /** A later day closes the range. */
    @Test
    fun `a tap after the start closes the range`() {
        assertEquals(DayRange(100, 110), DayRange(100).afterTap(110))
    }

    /**
     * An earlier day moves the start rather than making a backwards range.
     * Material does the same, and the alternative — silently swapping the
     * ends — means a tap you meant as "no, start here" quietly becomes the
     * end of a range you did not ask for.
     */
    @Test
    fun `a tap before the start moves the start`() {
        assertEquals(DayRange(90), DayRange(100).afterTap(90))
    }

    /** Tapping once a range is complete begins a new one. */
    @Test
    fun `a tap on a finished range starts over`() {
        assertEquals(DayRange(105), DayRange(100, 110).afterTap(105))
    }

    /** The same day twice is a range of one day, not of zero. */
    @Test
    fun `one day is one day`() {
        val range = DayRange(100).afterTap(100)
        assertEquals(DayRange(100, 100), range)
        assertEquals(1, range.days)
    }

    /** Membership covers both ends, and a half-made range is just its start. */
    @Test
    fun `a range contains its own ends`() {
        val range = DayRange(100, 110)
        assertTrue(100 in range)
        assertTrue(105 in range)
        assertTrue(110 in range)
        assertFalse(99 in range)
        assertFalse(111 in range)

        val half = DayRange(100)
        assertTrue(100 in half)
        assertFalse(101 in half)
    }
}
