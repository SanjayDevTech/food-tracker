package com.example.foodtracker.util

import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * [DateTimeFormatter]s by pattern and locale, built once each.
 *
 * `DateTimeFormatter.ofPattern` re-parses the pattern string every call, and
 * these are called from list rows and chart axes — once per item scrolled into
 * view, per frame in the worst case. The formatters themselves are immutable
 * and thread-safe, so one instance serves every caller.
 *
 * Keyed by locale as well as pattern because the device locale can change under
 * a running process (the user changes it in Settings, or an app-specific
 * locale is applied), and a formatter built for the old one would quietly keep
 * formatting in it.
 */
object DateFormats {

    private val cache = ConcurrentHashMap<Pair<String, Locale>, DateTimeFormatter>()

    fun of(pattern: String, locale: Locale = Locale.getDefault()): DateTimeFormatter =
        cache.getOrPut(pattern to locale) { DateTimeFormatter.ofPattern(pattern, locale) }

    private fun <K, V> ConcurrentHashMap<K, V>.getOrPut(key: K, make: () -> V): V =
        get(key) ?: make().let { putIfAbsent(key, it) ?: it }
}
