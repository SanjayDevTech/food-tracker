package com.example.foodtracker.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Today's epoch day, as a flow that moves when the date does.
 *
 * Screens that were open across midnight used to keep the day they were
 * created on: Today kept showing yesterday, the heatmap's window stayed put,
 * and Plan ticked lines into the wrong diary. Anything that needs "today" for
 * longer than one call reads it from here; a one-off read can still use
 * [DateUtil.todayEpochDay].
 *
 * Moved by the system's date, time and time-zone broadcasts while the process
 * is alive (see [register]), and by [refresh] whenever the app comes to the
 * foreground, which covers anything missed while the process slept.
 */
object DayClock {
    private val _today = MutableStateFlow(DateUtil.todayEpochDay())
    val today: StateFlow<Long> = _today.asStateFlow()

    /** Re-read the date. Cheap; a no-op for collectors when it hasn't changed. */
    fun refresh() {
        _today.value = DateUtil.todayEpochDay()
    }

    /**
     * Listen for the date changing while the process lives. [onChanged] runs
     * after [today] has moved, for work outside the UI such as the widgets.
     */
    fun register(context: Context, onChanged: () -> Unit) {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val before = _today.value
                refresh()
                if (_today.value != before) onChanged()
            }
        }
        // System broadcasts still arrive with NOT_EXPORTED; nothing else can send these.
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }
}
