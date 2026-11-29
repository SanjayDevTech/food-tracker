package com.example.foodtracker.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.example.foodtracker.data.TrainingLoad
import com.example.foodtracker.data.UserProfile
import com.example.foodtracker.data.trainingMixLabel
import com.example.foodtracker.ui.theme.AppText
import com.example.foodtracker.ui.theme.Spacing

/**
 * What share of training is endurance work rather than resistance work.
 *
 * Read by both halves of
 * [com.example.foodtracker.domain.GoalCalculator]: it sets what one session is
 * worth in calories, and it splits the protein bump by kind of training. The
 * calorie half is the bigger one — at five or six sessions a week the two ends
 * of this slider are 200 kcal a day apart, wider than a whole step on the
 * daily-movement list — which is why it is asked during onboarding and not
 * only in the profile editor. Leaving it alone is still a real choice: null
 * sits at the midpoint.
 *
 * Belongs directly under the training-frequency question wherever it appears.
 * Frequency says how many hours; this says what an hour costs, and the two
 * multiply. Putting another question between them implies they are unrelated.
 *
 * Disabled at [TrainingLoad.None], where there is no training to characterise
 * and dragging would change nothing.
 */
@Composable
fun TrainingMixRow(
    mix: Double?,
    enabled: Boolean,
    onChange: (Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val muted = scheme.onSurfaceVariant
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Training type",
                style = AppText.body,
                color = scheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                if (enabled) trainingMixLabel(mix) else "Not training",
                style = AppText.label,
                color = if (enabled) scheme.primary else muted,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Lifting", style = AppText.bodyS, color = muted)
            HapticSlider(
                value = (mix ?: UserProfile.TRAINING_MIX_BALANCED).toFloat(),
                onValueChange = { onChange(it.toDouble().coerceIn(0.0, 1.0)) },
                valueRange = 0f..1f,
                // Four intervals: lifting only / mostly lifting / even mix /
                // mostly cardio / cardio only. Matches [trainingMixLabel].
                steps = 3,
                granularity = 0.25f,
                enabled = enabled,
                modifier = Modifier.weight(1f).padding(horizontal = Spacing.s),
            )
            Text("Cardio", style = AppText.bodyS, color = muted)
        }
        Text(
            if (enabled) {
                "Weights at one end; running, cycling or swimming at the other. " +
                    "Set it by how your training time splits — cardio costs more " +
                    "calories, lifting asks more of protein."
            } else {
                "Set a training frequency above None to use this."
            },
            style = AppText.bodyS,
            color = muted,
        )
    }
}
