package com.example.foodtracker.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.example.foodtracker.ui.theme.AppText
import com.example.foodtracker.ui.theme.Spacing

/**
 * Heading for one question among several inside a single section.
 *
 * The Activity section asks four — how often, how long, what kind, and how
 * much someone moves otherwise — and without these they read as one
 * undifferentiated wall of options. The editor and onboarding both lay that
 * section out, so the heading lives here rather than in either of them.
 */
@Composable
fun SubLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = AppText.label,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(bottom = Spacing.s),
    )
}
