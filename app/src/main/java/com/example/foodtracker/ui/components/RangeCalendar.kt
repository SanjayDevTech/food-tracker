package com.example.foodtracker.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.ChevronLeft
import com.composables.icons.lucide.ChevronRight
import com.composables.icons.lucide.ChevronUp
import com.composables.icons.lucide.Lucide
import com.example.foodtracker.ui.components.atoms.deviceLocale
import com.example.foodtracker.ui.components.atoms.softFill
import com.example.foodtracker.ui.rememberAppHaptics
import com.example.foodtracker.ui.theme.AppText
import com.example.foodtracker.ui.theme.Radius
import com.example.foodtracker.ui.theme.Sizes
import com.example.foodtracker.ui.theme.Spacing
import com.example.foodtracker.util.DateUtil
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

/**
 * Two days, inclusive, with [end] unset while only the first has been chosen.
 *
 * Epoch days rather than millis: every caller of this already counts in days,
 * and a timestamp invites the time-zone bug where "the 10th" is the 9th at
 * 23:00 somewhere else.
 */
data class DayRange(val start: Long, val end: Long? = null) {
    /** Both ends count, so a one-day range is one day and not zero. */
    val days: Int get() = ((end ?: start) - start + 1).toInt()

    operator fun contains(day: Long): Boolean = day in start..(end ?: start)
}

/**
 * What a tap on [day] does to the range so far.
 *
 * Deliberately the same rule as Material's own range picker: with nothing
 * chosen, or with both ends chosen, the tap starts a new range; with only a
 * start, a later day closes the range and an earlier one moves the start.
 * People have learned this from every other calendar on the phone, and a
 * cleverer rule would only be a surprise.
 */
fun DayRange?.afterTap(day: Long): DayRange = when {
    this == null || end != null -> DayRange(day)
    day >= start -> DayRange(start, day)
    else -> DayRange(day)
}

/** Six rows always, so paging a month never resizes the dialog around it. */
private const val WEEKS = 6

/**
 * A month as six weeks of seven slots. Slots outside the month are null.
 *
 * Six rows covers the worst case — a 31-day month whose first day is the last
 * column — and rendering six every time is what keeps the grid from growing a
 * row when you page into such a month.
 */
internal fun monthGrid(month: YearMonth, firstDayOfWeek: DayOfWeek): List<LocalDate?> {
    val lead = (month.atDay(1).dayOfWeek.value - firstDayOfWeek.value + 7) % 7
    return List(WEEKS * 7) { slot ->
        val dayOfMonth = slot - lead + 1
        if (dayOfMonth in 1..month.lengthOfMonth()) month.atDay(dayOfMonth) else null
    }
}

/** The column headings, starting on whichever day the locale starts its week. */
internal fun weekdayInitials(firstDayOfWeek: DayOfWeek, locale: Locale): List<String> =
    List(7) { firstDayOfWeek.plus(it.toLong()).getDisplayName(TextStyle.NARROW, locale) }

/**
 * A calendar that picks a range of days, one month at a time.
 *
 * Material has a range picker, and this is not it. `DateRangePicker` renders
 * every month of its year range into one `LazyColumn`: no month arrows, no
 * year menu, nothing to do but scroll, and the scroll is not a setting that
 * can be turned off. `DatePicker` pages by month and has the year menu, but
 * holds one date. This is the other corner — paged like `DatePicker`, two
 * ended like `DateRangePicker` — which is the combination neither of them
 * offers and the only one that answers "export the first week of September"
 * in a couple of taps.
 *
 * The band between the two ends is drawn at the width of the whole cell and
 * the height of the endpoint circles, so neighbouring days join into one
 * continuous bar that meets the circles exactly. Rows break the band at the
 * week boundary, which is what every calendar does and reads as a wrap rather
 * than a gap.
 *
 * Days after [lastSelectableDay] are drawn dim and ignore taps. The caller
 * clamps too — this is the UI's opinion, not the rule — but offering a day
 * the export cannot cover would promise a file that comes back empty.
 */
@Composable
fun RangeCalendar(
    range: DayRange?,
    onTapDay: (Long) -> Unit,
    firstSelectableDay: Long,
    lastSelectableDay: Long,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = rememberAppHaptics()
    val locale = deviceLocale()
    val firstDayOfWeek = remember(locale) { WeekFields.of(locale).firstDayOfWeek }
    val monthLabel = remember(locale) { DateTimeFormatter.ofPattern("MMMM yyyy", locale) }

    val firstMonth = remember(firstSelectableDay) {
        YearMonth.from(DateUtil.epochDayToDate(firstSelectableDay))
    }
    val lastMonth = remember(lastSelectableDay) {
        YearMonth.from(DateUtil.epochDayToDate(lastSelectableDay))
    }
    // Open where the work is: on the range being edited, or on this month.
    var shown by remember {
        mutableStateOf(YearMonth.from(DateUtil.epochDayToDate(range?.start ?: lastSelectableDay)))
    }
    var pickingYear by remember { mutableStateOf(false) }

    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().padding(bottom = Spacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier
                    .clip(RoundedCornerShape(Radius.pill))
                    .clickable(onClickLabel = if (pickingYear) "Back to the month" else "Pick a year") {
                        haptics.light()
                        pickingYear = !pickingYear
                    }
                    .padding(horizontal = Spacing.s, vertical = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(monthLabel.format(shown), style = AppText.titleM, color = scheme.onSurface)
                Icon(
                    if (pickingYear) Lucide.ChevronUp else Lucide.ChevronDown,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = Spacing.xs).size(16.dp),
                )
            }
            Box(Modifier.weight(1f))
            // The arrows go away in the year view rather than greying out:
            // there is no month on screen for them to move.
            if (!pickingYear) {
                MonthArrow(Lucide.ChevronLeft, "Previous month", shown > firstMonth) {
                    shown = shown.minusMonths(1)
                }
                MonthArrow(Lucide.ChevronRight, "Next month", shown < lastMonth) {
                    shown = shown.plusMonths(1)
                }
            }
        }

        if (pickingYear) {
            YearGrid(
                selected = shown.year,
                years = firstMonth.year..lastMonth.year,
                onPick = { year ->
                    // Keep the month and move the year, then pull the
                    // result back inside the bounds — November of this year
                    // is fine, but November picked in the current year when
                    // today is in March is a month with nothing to show.
                    shown = shown.withYear(year).coerceIn(firstMonth, lastMonth)
                    pickingYear = false
                },
            )
        } else {
            Row(Modifier.fillMaxWidth()) {
                weekdayInitials(firstDayOfWeek, locale).forEach { initial ->
                    Text(
                        initial,
                        style = AppText.eyebrow,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f).padding(vertical = Spacing.s),
                    )
                }
            }
            val grid = remember(shown, firstDayOfWeek) { monthGrid(shown, firstDayOfWeek) }
            val today = remember { DateUtil.todayEpochDay() }
            grid.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEach { date ->
                        DayCell(
                            date = date,
                            range = range,
                            today = today,
                            selectable = date != null &&
                                date.toEpochDay() in firstSelectableDay..lastSelectableDay,
                            onTap = onTapDay,
                        )
                    }
                }
            }
        }
    }
}

/**
 * One day, or an empty slot.
 *
 * The band and the circle are drawn rather than laid out because they have to
 * reach past what the cell is: a half band runs to the cell's edge so it can
 * meet its neighbour's, and a `background` on a sized box cannot do that
 * without the gaps between cells showing up as breaks in the bar.
 */
@Composable
private fun RowScope.DayCell(
    date: LocalDate?,
    range: DayRange?,
    today: Long,
    selectable: Boolean,
    onTap: (Long) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = rememberAppHaptics()
    if (date == null) {
        Box(Modifier.weight(1f).heightIn(min = Sizes.touchTarget))
        return
    }
    val day = date.toEpochDay()
    val start = range?.start
    val end = range?.end
    val isStart = start != null && day == start
    val isEnd = end != null && day == end
    val inBetween = start != null && end != null && day > start && day < end
    // One day picked twice is not a band, it is a dot.
    val spans = start != null && end != null && start != end
    val ink = scheme.primary
    val band = ink.copy(alpha = 0.12f)

    Box(
        Modifier
            .weight(1f)
            .heightIn(min = Sizes.touchTarget)
            .drawBehind {
                // The circle is inset from the cell so that rows of band do
                // not touch each other vertically; the band takes the circle's
                // height for the same reason, and the full cell width so that
                // it meets the next day's.
                val diameter = size.height.coerceAtMost(size.width) - 4.dp.toPx()
                val top = (size.height - diameter) / 2f
                val half = Size(size.width / 2f, diameter)
                when {
                    inBetween -> drawRect(band, Offset(0f, top), Size(size.width, diameter))
                    // A half band on the inner side only, so the bar starts
                    // and ends at the circles instead of overshooting them.
                    isStart && spans -> drawRect(band, Offset(size.width / 2f, top), half)
                    isEnd && spans -> drawRect(band, Offset(0f, top), half)
                }
                val ring = 1.dp.toPx()
                when {
                    isStart || isEnd -> drawCircle(ink, radius = diameter / 2f)
                    day == today ->
                        drawCircle(ink, radius = (diameter - ring) / 2f, style = Stroke(ring))
                }
            }
            .semantics {
                role = Role.Button
                selected = isStart || isEnd
            }
            .clickable(enabled = selectable, onClickLabel = "Pick this day") {
                haptics.light()
                onTap(day)
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            date.dayOfMonth.toString(),
            style = AppText.body,
            color = when {
                isStart || isEnd -> scheme.onPrimary
                !selectable -> scheme.onSurface.copy(alpha = 0.38f)
                day == today -> ink
                else -> scheme.onSurface
            },
        )
    }
}

/**
 * The years, newest first.
 *
 * Material lists them oldest first, which puts the year people want — this
 * one — at the bottom of a list it then has to scroll for them. A food diary
 * is read backwards from today, so the grid is too.
 */
@Composable
private fun YearGrid(selected: Int, years: IntRange, onPick: (Int) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val haptics = rememberAppHaptics()
    Column(
        Modifier
            .fillMaxWidth()
            // Scrolls rather than crops when the font scale is large or the
            // range is long (house rule 9). A max on a scrolling box costs
            // nothing when the content fits.
            .heightIn(max = 320.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        years.reversed().chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                row.forEach { year ->
                    val isSelected = year == selected
                    Box(
                        Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(Radius.pill))
                            .background(if (isSelected) scheme.primary else softFill())
                            .semantics { role = Role.Button; this.selected = isSelected }
                            .clickable {
                                haptics.light()
                                onPick(year)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            year.toString(),
                            style = AppText.label,
                            color = if (isSelected) scheme.onPrimary else scheme.onSurface,
                        )
                    }
                }
                // Keeps the last row's pills the same width as the rest.
                repeat(4 - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

/** A month step. Disabled at the ends of the selectable range, not hidden. */
@Composable
private fun MonthArrow(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = rememberAppHaptics()
    Box(
        Modifier
            .size(Sizes.touchTarget)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClickLabel = label) {
                haptics.light()
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (enabled) scheme.onSurface else scheme.onSurface.copy(alpha = 0.38f),
            modifier = Modifier.size(20.dp),
        )
    }
}
