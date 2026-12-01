package com.example.foodtracker.data.backup

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The date arithmetic behind the export window.
 *
 * Worth testing because every bug here is off-by-one and invisible: an export
 * that quietly covers six days instead of seven looks exactly like one that
 * covers seven, and the only way to notice is to count the entries by hand.
 */
class AnalysisWindowTest {

    /** 2026-12-01, the day this was written. Any fixed day would do. */
    private val today = LocalDate.of(2026, 12, 1).toEpochDay()

    private fun day(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).toEpochDay()

    /**
     * Both ends are inclusive, so "last week" is today plus the six before it.
     * The old code said `today - days + 1` and this is the same sum, kept
     * honest now that the subtraction lives somewhere else.
     */
    @Test
    fun `a preset covers its own number of days, ending today`() {
        AnalysisRange.entries.forEach { range ->
            val window = range.window(today)
            assertEquals("${range.name} ends today", today, window.endEpochDay)
            assertEquals("${range.name} spans ${range.days}", range.days, window.days)
        }
    }

    /** A window over one day is one day long, not zero. */
    @Test
    fun `a single day is one day`() {
        val window = AnalysisWindow.custom(today, today, today)
        assertEquals(1, window.days)
        assertEquals(today, window.startEpochDay)
        assertEquals(today, window.endEpochDay)
    }

    /**
     * Dragging a range backwards means the same range. Rejecting it would be
     * an error message for something the user expressed perfectly clearly.
     */
    @Test
    fun `dates given in reverse are the same window`() {
        val from = day(2026, 10, 12)
        val to = day(2026, 11, 3)
        assertEquals(
            AnalysisWindow.custom(from, to, today),
            AnalysisWindow.custom(to, from, today),
        )
    }

    /** There are no logs after today, so the end never reaches past it. */
    @Test
    fun `the end is clamped to today`() {
        val window = AnalysisWindow.custom(day(2026, 11, 20), day(2027, 6, 1), today)
        assertEquals(today, window.endEpochDay)
        assertEquals(day(2026, 11, 20), window.startEpochDay)
    }

    /**
     * A range picked entirely in the future collapses onto today rather than
     * inverting. An inverted window would hand the database a start after its
     * end, which returns nothing and looks like "you logged nothing" instead
     * of "there is nothing there yet".
     */
    @Test
    fun `a window entirely in the future collapses to today`() {
        val window = AnalysisWindow.custom(day(2027, 1, 1), day(2027, 2, 1), today)
        assertEquals(today, window.startEpochDay)
        assertEquals(today, window.endEpochDay)
        assertEquals(1, window.days)
        assertTrue("never inverted", window.startEpochDay <= window.endEpochDay)
    }

    /** The label drops the year the two ends agree on, and keeps it when they don't. */
    @Test
    fun `the label says what the dates are`() {
        assertEquals(
            "12 Oct – 3 Nov 2026",
            AnalysisWindow.custom(day(2026, 10, 12), day(2026, 11, 3), today).label,
        )
        assertEquals(
            "20 Dec 2025 – 3 Nov 2026",
            AnalysisWindow.custom(day(2025, 12, 20), day(2026, 11, 3), today).label,
        )
        assertEquals(
            "3 Nov 2026",
            AnalysisWindow.custom(day(2026, 11, 3), day(2026, 11, 3), today).label,
        )
    }

    /**
     * A preset reads fine lowercased mid-sentence; a date range does not.
     * "Export logs (10 nov - 20 nov 2026)" is what the first cut of this
     * shipped, because the custom label was run through the same
     * `.lowercase()` the presets needed.
     */
    @Test
    fun `a date range keeps its capitals mid-sentence`() {
        assertEquals("last week", AnalysisRange.Week.window(today).inlineLabel)
        val custom = AnalysisWindow.custom(day(2026, 11, 10), day(2026, 11, 20), today)
        assertEquals("10 Nov \u2013 20 Nov 2026", custom.inlineLabel)
        assertEquals(custom.label, custom.inlineLabel)
    }

    /**
     * "1 days" is what the picker read the first time a single date was
     * chosen on it, which is the only way this ever goes wrong.
     */
    @Test
    fun `one day is a day, not days`() {
        assertEquals(
            "1 day",
            AnalysisWindow.custom(day(2026, 11, 3), day(2026, 11, 3), today).daysLabel,
        )
        assertEquals(
            "11 days",
            AnalysisWindow.custom(day(2026, 11, 10), day(2026, 11, 20), today).daysLabel,
        )
        assertEquals("7 days", AnalysisRange.Week.window(today).daysLabel)
    }

    /** The tag lands in a filename, so it must carry nothing a file system minds. */
    @Test
    fun `the file tag is filename-safe`() {
        val tag = AnalysisWindow.custom(day(2026, 10, 12), day(2026, 11, 3), today).fileTag
        assertEquals("20261012-20261103", tag)
        AnalysisRange.entries.forEach { range ->
            assertTrue(
                "${range.name} tag '${range.fileTag}' is not filename-safe",
                range.fileTag.all { it.isLetterOrDigit() || it == '-' },
            )
        }
    }
}
