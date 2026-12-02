package com.example.foodtracker.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.foodtracker.ui.components.atoms.ConfirmDialog
import com.example.foodtracker.util.DateUtil
import com.example.foodtracker.util.DayClock
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Asks before anything dated before today is changed.
 *
 * A past day is a record: what you ate on Tuesday, what you weighed last week.
 * It can still be corrected, but never by accident, so every change to one
 * goes through a confirm dialog, every time, with no "don't ask again".
 * Today's changes run straight away.
 *
 * Use [run] around the write itself, not around opening a sheet: looking at a
 * past day is free, only changing it asks.
 */
@Stable
class PastDayGuard internal constructor() {
    internal class Pending(val day: Long, val action: () -> Unit, val onCancel: () -> Unit)

    internal var pending by mutableStateOf<Pending?>(null)

    /**
     * Run [action] now if [day] is today (or later), otherwise once the user
     * confirms. [onCancel] runs if they back out.
     */
    fun run(day: Long, onCancel: () -> Unit = {}, action: () -> Unit) {
        DayClock.refresh()
        if (day >= DayClock.today.value) action() else pending = Pending(day, action, onCancel)
    }
}

/** A [PastDayGuard] whose dialog shows wherever this is called. */
@Composable
fun rememberPastDayGuard(): PastDayGuard {
    val guard = remember { PastDayGuard() }
    guard.pending?.let { p ->
        ConfirmDialog(
            title = "Change a past day?",
            body = "${pastDayLabel(p.day)} is in the past. This changes that day's record.",
            confirmLabel = "Change it",
            destructive = false,
            onConfirm = {
                guard.pending = null
                p.action()
            },
            onDismiss = {
                guard.pending = null
                p.onCancel()
            },
        )
    }
    return guard
}

/** "Yesterday" or "Thu, 28 Nov", for the dialog's first words. */
internal fun pastDayLabel(day: Long): String =
    if (day == DayClock.today.value - 1) "Yesterday"
    else DateUtil.epochDayToDate(day).format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault()))

/**
 * When an entry for [day] was made, for a write on that day: the day itself
 * at the current time of day. Writing "now" into a past day's row would put
 * a Tuesday entry's timestamp on Thursday.
 */
fun loggedAtFor(day: Long): Long {
    val zone = DateUtil.zoneId()
    return DateUtil.epochDayToDate(day)
        .atTime(java.time.LocalTime.now(zone))
        .atZone(zone)
        .toInstant()
        .toEpochMilli()
}
