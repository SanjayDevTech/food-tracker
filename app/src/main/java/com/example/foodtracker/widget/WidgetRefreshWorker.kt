package com.example.foodtracker.widget

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit

/**
 * Refreshes the widgets once per day, right after midnight, so the date
 * rollover lands even when the user never opens the app. Active-use refreshes
 * (logging food, opening the app) are pushed separately via [WidgetUpdater];
 * this worker exists purely to cover the "widget sits idle across midnight"
 * gap — without it the widget would keep showing yesterday until the next
 * write or app launch.
 *
 * A chain of one-time requests, each aimed at the next 00:05, rather than a
 * 24-hour periodic one: a periodic job's runs drift later with every deferral
 * and Doze window, and after a few weeks "just past midnight" was mid-morning.
 */
class WidgetRefreshWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        WidgetUpdater.updateAll(applicationContext)
        // Queue tomorrow's run behind this one. APPEND, not REPLACE: replacing
        // the unique work from inside it would cancel the run in progress.
        enqueueNext(applicationContext, ExistingWorkPolicy.APPEND_OR_REPLACE)
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "widget-midnight-refresh"

        /** The periodic job this replaced; cancelled so upgraded installs don't run both. */
        private const val OLD_PERIODIC_NAME = "widget-daily-refresh"

        /**
         * Make sure a run is queued for the next 00:05. KEEP, so starting the
         * app doesn't push a queued run back.
         */
        fun schedule(context: Context) {
            val wm = WorkManager.getInstance(context)
            wm.cancelUniqueWork(OLD_PERIODIC_NAME)
            enqueueNext(context, ExistingWorkPolicy.KEEP)
        }

        private fun enqueueNext(context: Context, policy: ExistingWorkPolicy) {
            val request = OneTimeWorkRequestBuilder<WidgetRefreshWorker>()
                .setInitialDelay(minutesUntilNextRun(LocalDateTime.now()), TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, policy, request)
        }

        /**
         * A few minutes past the next midnight, which gives the clock time to
         * cross the date boundary before the widget reads today.
         */
        internal fun minutesUntilNextRun(now: LocalDateTime): Long {
            val nextRun = LocalDate.from(now).plusDays(1).atTime(LocalTime.of(0, 5))
            return Duration.between(now, nextRun).toMinutes().coerceAtLeast(1)
        }
    }
}
