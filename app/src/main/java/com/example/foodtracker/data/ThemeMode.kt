package com.example.foodtracker.data

/**
 * The appearance setting. [System] is the default for a new install.
 *
 * It used to be [Light], which left the app as the only part of itself that
 * ignored the phone: `values-night` already overrides the window background,
 * the splash and the system-bar icons, so a dark-themed phone opened a dark
 * splash onto a light app. Following the system is both the platform
 * convention and the one answer that is never wrong for somebody who has
 * already told their phone what they want.
 *
 * Only unset profiles are affected. A stored value wins over this, so anyone
 * who picked Light or Dark explicitly keeps it.
 */
enum class ThemeMode(val displayName: String) {
    System("Match system"),
    Light("Light"),
    Dark("Dark");

    companion object {
        fun fromName(name: String?): ThemeMode = entries.firstOrNull { it.name == name } ?: System
    }
}
