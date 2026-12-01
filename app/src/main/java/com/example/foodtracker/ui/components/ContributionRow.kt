package com.example.foodtracker.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import com.example.foodtracker.ui.components.atoms.Meter
import com.example.foodtracker.ui.components.atoms.ValueText
import com.example.foodtracker.ui.theme.AppText
import com.example.foodtracker.ui.theme.Spacing
import kotlin.math.roundToInt

/**
 * One contributor to a total: name and detail left, amount and share right,
 * a share meter under both.
 *
 * The meter is what makes a ranking legible — a column of numbers sorted
 * descending tells you the order, and the bars tell you whether the first one
 * is twice the second or forty times it.
 *
 * Which is why [meterFraction] can be scaled apart from [share]. Where a few
 * foods carry a nutrient, each one's share of the total fills a visible bar
 * and the two are the same number. Where a hundred foods carry a week of
 * calories, nothing clears 12% and every bar is the same sliver — so the
 * caller scales the bars against the leader instead, and the figure beside
 * them stays the honest share of everything.
 *
 * It was private to `NutrientContributionSheet`, where it answered "which
 * foods gave me today's iron". Trends' top-foods section asks the same shape
 * of question over a window ("which foods were my calories"), so this is one
 * component rather than two that drift — the same reason [Meter] itself exists.
 */
@Composable
fun ContributionRow(
    name: String,
    value: Double,
    unit: String,
    share: Float,
    color: Color,
    modifier: Modifier = Modifier,
    detail: String? = null,
    meterFraction: Float = share,
) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth().padding(vertical = Spacing.s)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    name,
                    style = AppText.titleM,
                    color = scheme.onSurface,
                    maxLines = 1,
                    // Food names run long where nutrient names do not — "Coconut
                    // Chutney (no onion)" has to end in an ellipsis, not in the
                    // number column.
                    overflow = TextOverflow.Ellipsis,
                )
                if (detail != null) {
                    Text(detail, style = AppText.bodyS, color = scheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.width(Spacing.inCard))
            Column(horizontalAlignment = Alignment.End) {
                ValueText(value, unit)
                Text(
                    "${(share * 100).roundToInt()}%",
                    style = AppText.bodyS,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(Spacing.s))
        Meter(fraction = meterFraction, color = color)
    }
}
