package com.example.foodtracker.ui.components

import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * What the period pill says.
 *
 * It shares a row with the screen title, so the label's whole job is to name
 * the window in as few characters as will still be unambiguous — and the two
 * rules that buy that (months for long windows, no year when it is this one)
 * are exactly the kind that look right on the day you write them and wrong in
 * January.
 */
class PeriodLabelTest {

    /**
     * Fixed, not the device's. `Locale.UK` abbreviates September as "Sept"
     * and `Locale.US` as "Sep" \u2014 month-name data, not the thing under
     * test, and a JDK carrying a newer CLDR would fail on it.
     */
    private val uk = Locale.US
    private fun day(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).toEpochDay()

    /** Inside one month the month is printed once: "24 – 30 Nov". */
    @Test
    fun `a week inside a month names the month once`() {
        assertEquals(
            "24 – 30 Nov",
            periodLabel(day(2026, 11, 24), day(2026, 11, 30), thisYear = 2026, locale = uk),
        )
    }

    /** Across two months, both get named. */
    @Test
    fun `a week across two months names both`() {
        assertEquals(
            "27 Oct – 2 Nov",
            periodLabel(day(2026, 10, 27), day(2026, 11, 2), thisYear = 2026, locale = uk),
        )
    }

    /** Past a month the window reads in months — a quarter's exact first day is noise. */
    @Test
    fun `a quarter reads in months`() {
        assertEquals(
            "Sep – Nov",
            periodLabel(day(2026, 9, 2), day(2026, 11, 30), thisYear = 2026, locale = uk),
        )
    }

    /** A year back carries the year on the end that is not this one. */
    @Test
    fun `a year names the year it came from`() {
        assertEquals(
            "Dec '25 – Nov",
            periodLabel(day(2025, 12, 2), day(2026, 11, 30), thisYear = 2026, locale = uk),
        )
    }

    /**
     * 32 days is the first window that reads in months, 31 the last that reads
     * in days. The boundary is the thing worth pinning: either side of it the
     * label changes shape entirely.
     */
    @Test
    fun `thirty-two days is the boundary`() {
        val start = day(2026, 11, 1)
        assertEquals(
            "1 Nov – 2 Dec",
            periodLabel(start, start + 31, thisYear = 2026, locale = uk),
        )
        assertEquals(
            "Nov – Dec",
            periodLabel(start, start + 32, thisYear = 2026, locale = uk),
        )
    }

    /** A single day — Today's pill passes its own label, but the function still has to be right. */
    @Test
    fun `one day is one date`() {
        assertEquals("30 Nov", periodLabel(day(2026, 11, 30), day(2026, 11, 30), thisYear = 2026, locale = uk))
        assertEquals("30 Nov 2025", periodLabel(day(2025, 11, 30), day(2025, 11, 30), thisYear = 2026, locale = uk))
    }

    /** An older window inside one past year keeps its year on the end. */
    @Test
    fun `a past year is named`() {
        assertEquals(
            "24 – 30 Nov 2025",
            periodLabel(day(2025, 11, 24), day(2025, 11, 30), thisYear = 2026, locale = uk),
        )
    }
}
