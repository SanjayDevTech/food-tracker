package com.example.foodtracker.data

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The appearance default, and the rule that a stored choice beats it.
 *
 * Worth a test for a one-line default because of how it fails: silently, on
 * other people's phones, and only on a fresh install. Nobody developing the
 * app has an unset profile, so a regression here would survive every manual
 * pass and ship.
 */
class ThemeModeTest {

    /**
     * An unset profile follows the phone. `values-night` already overrides the
     * window background, the splash and the system-bar icons, so anything else
     * here means a dark-themed phone opens a dark splash onto a light app.
     */
    @Test
    fun `an unset appearance follows the system`() {
        assertEquals(ThemeMode.System, ThemeMode.fromName(null))
    }

    /** A stored choice wins, so changing the default never overrides anybody. */
    @Test
    fun `a stored choice beats the default`() {
        assertEquals(ThemeMode.Light, ThemeMode.fromName("Light"))
        assertEquals(ThemeMode.Dark, ThemeMode.fromName("Dark"))
        assertEquals(ThemeMode.System, ThemeMode.fromName("System"))
    }

    /** A value from a build that named them differently falls back, not crashes. */
    @Test
    fun `an unreadable value falls back to the default`() {
        assertEquals(ThemeMode.System, ThemeMode.fromName("Midnight"))
        assertEquals(ThemeMode.System, ThemeMode.fromName(""))
    }
}
