package com.example.foodtracker.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.ChevronLeft
import com.composables.icons.lucide.ChevronRight
import com.composables.icons.lucide.Lucide
import com.example.foodtracker.ui.components.atoms.cardColor
import com.example.foodtracker.ui.components.atoms.pressable
import com.example.foodtracker.ui.rememberAppHaptics
import com.example.foodtracker.ui.theme.AppText
import com.example.foodtracker.ui.theme.Radius
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * `‹ 24 – 30 Nov ›` — a compact pill sized to its label, with a chevron key
 * either side.
 *
 * Today has stepped days with this control since the beginning; Trends now
 * steps periods with it. Both are "move the window one notch", so they are one
 * component rather than two that drift apart — the alternative was a third copy
 * of [PillArrow], which is how the second one started.
 *
 * The label crossfades rather than cutting, so a step reads as the same pill
 * showing a new window, not as the header being replaced. [onLabelClick] makes
 * the label itself a target (Today opens a date picker from it); without it the
 * label is inert and only the chevrons move the window.
 */
@Composable
fun PeriodPill(
    label: String,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    canGoPrevious: Boolean,
    canGoNext: Boolean,
    modifier: Modifier = Modifier,
    previousLabel: String = "Previous period",
    nextLabel: String = "Next period",
    onLabelClick: (() -> Unit)? = null,
    onLabelClickLabel: String? = null,
) {
    val haptics = rememberAppHaptics()
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier
            .clip(RoundedCornerShape(Radius.pill))
            .background(cardColor()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PillArrow(Lucide.ChevronLeft, previousLabel, canGoPrevious) { haptics.light(); onPrevious() }
        AnimatedContent(
            targetState = label,
            transitionSpec = {
                fadeIn(tween(200, easing = FastOutSlowInEasing)) togetherWith
                    fadeOut(tween(200, easing = FastOutSlowInEasing))
            },
            label = "period",
            // fill = false so the pill stays sized to its label — it sits beside
            // a title, and a pill that greedily took the row would push it out.
            modifier = Modifier.weight(1f, fill = false),
        ) { text ->
            Text(
                text,
                style = AppText.label,
                color = scheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .then(
                        if (onLabelClick != null) {
                            Modifier.clickable(onClickLabel = onLabelClickLabel) { onLabelClick() }
                        } else Modifier,
                    )
                    .padding(vertical = 10.dp, horizontal = 2.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        PillArrow(Lucide.ChevronRight, nextLabel, canGoNext) { haptics.light(); onNext() }
    }
}

/** A 40dp key holding an 18dp chevron; faded, and announced as disabled, when it is. */
@Composable
private fun PillArrow(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier
            .size(40.dp)
            .semantics {
                role = Role.Button
                contentDescription = label
                if (!enabled) disabled()
            }
            .pressable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (enabled) scheme.onSurface else scheme.onSurface.copy(alpha = 0.25f),
            modifier = Modifier.size(18.dp),
        )
    }
}

private const val DAY_MONTH = "d MMM"
private const val DAY_MONTH_YEAR = "d MMM yyyy"
private const val MONTH_ONLY = "MMM"
private const val MONTH_SHORT_YEAR = "MMM ''yy"

private fun LocalDate.fmt(pattern: String, locale: Locale): String =
    format(DateTimeFormatter.ofPattern(pattern, locale))

/**
 * The window a [PeriodPill] names: `24 – 30 Nov`, `27 Oct – 30 Nov`,
 * `Sep – Nov`, `Dec '25 – Nov`.
 *
 * It has to stay short, because the pill shares a row with the screen title.
 * Two rules buy that. A window longer than a month reads in months — ninety
 * days is "Sep – Nov", and nobody paging a quarter wants its exact first day.
 * And a year that is the current one is dropped: within this year it is noise,
 * and when it is not, it is the whole point.
 */
fun periodLabel(
    start: Long,
    end: Long,
    thisYear: Int = LocalDate.now().year,
    locale: Locale = Locale.getDefault(),
): String {
    val from = LocalDate.ofEpochDay(start)
    val to = LocalDate.ofEpochDay(end)
    // Over a month: name the months and drop the days. The two ends are always
    // different months here \u2014 no month has 33 days \u2014 so there is no
    // one-month case to collapse.
    if (end - start > 31) {
        val a = from.fmt(if (from.year != thisYear) MONTH_SHORT_YEAR else MONTH_ONLY, locale)
        val b = to.fmt(if (to.year != thisYear) MONTH_SHORT_YEAR else MONTH_ONLY, locale)
        return "$a \u2013 $b"
    }
    if (from.year == thisYear && to.year == thisYear) {
        return when {
            from == to -> to.fmt(DAY_MONTH, locale)
            from.month != to.month -> "${from.fmt(DAY_MONTH, locale)} \u2013 ${to.fmt(DAY_MONTH, locale)}"
            // Same month: print it once. "24 – 30 Nov", not "24 Nov – 30 Nov".
            else -> "${from.dayOfMonth} \u2013 ${to.fmt(DAY_MONTH, locale)}"
        }
    }
    return when {
        from == to -> to.fmt(DAY_MONTH_YEAR, locale)
        from.year != to.year ->
            "${from.fmt(DAY_MONTH_YEAR, locale)} \u2013 ${to.fmt(DAY_MONTH_YEAR, locale)}"
        from.month != to.month -> "${from.fmt(DAY_MONTH, locale)} \u2013 ${to.fmt(DAY_MONTH_YEAR, locale)}"
        else -> "${from.dayOfMonth} \u2013 ${to.fmt(DAY_MONTH_YEAR, locale)}"
    }
}
