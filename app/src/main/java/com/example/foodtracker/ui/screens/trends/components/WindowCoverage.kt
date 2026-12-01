package com.example.foodtracker.ui.screens.trends.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.foodtracker.ui.components.atoms.Meter
import com.example.foodtracker.ui.theme.AppText
import com.example.foodtracker.ui.theme.Spacing

/**
 * How much of the window has anything in it.
 *
 * This is the denominator under every figure below it. "871 kcal avg" is an
 * average over the days you logged, not over the window — on a 7d window with
 * six blank days it is one dinner wearing the word "average". Nothing on the
 * screen said how many days were behind a number until you scrolled three
 * cards to the nutrient card's insight, which is the wrong place for the one
 * fact that qualifies all the others.
 *
 * It is header furniture rather than a section for the same reason: it sits
 * with the controls that choose the window because it describes the window,
 * and a card of its own would make it compete with the findings it is only
 * meant to be read against. No percentage beside the meter — the meter *is*
 * the proportion, and printing it twice is two numbers for one fact.
 */
@Composable
fun WindowCoverage(
    loggedDays: Int,
    windowDays: Int,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier
            .fillMaxWidth()
            .semantics {
                contentDescription = "$loggedDays of $windowDays days logged in this window"
            },
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Days logged",
                style = AppText.eyebrow,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text("$loggedDays of $windowDays", style = AppText.label, color = scheme.onSurface)
        }
        Spacer(Modifier.height(Spacing.xs))
        Meter(
            fraction = if (windowDays > 0) loggedDays.toFloat() / windowDays else 0f,
            color = scheme.primary,
            // The floor Meter enforces anyway: this is a qualifier above the
            // page, not a reading inside a card, so it takes the thinnest bar
            // the atom will draw.
            height = 5.dp,
        )
    }
}
