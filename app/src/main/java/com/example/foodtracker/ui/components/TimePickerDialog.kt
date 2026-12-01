package com.example.foodtracker.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.example.foodtracker.ui.components.atoms.AppButton
import com.example.foodtracker.ui.components.atoms.AppTextButton
import com.example.foodtracker.ui.components.atoms.LocalBehind
import com.example.foodtracker.ui.components.atoms.softFill
import com.example.foodtracker.ui.rememberAppHaptics
import com.example.foodtracker.ui.theme.AppText

/**
 * Pick a reminder time. Reached from Reminders and from onboarding.
 *
 * An [AlertDialog] shaped like `ManualCodeDialog` in `BarcodeScreen`, which is
 * the dialog the rewrite actually finished: `surfaceContainer`, an `AppText`
 * title, and the button atoms. This one was missed and kept drawing a `Card` —
 * the container house rule 1 abolished — with Material typography and raw
 * 20/12dp gaps off the spacing scale.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimePickerDialog(
    initialHour: Int,
    initialMinute: Int,
    onDismiss: () -> Unit,
    onConfirm: (hour: Int, minute: Int) -> Unit,
) {
    val haptics = rememberAppHaptics()
    val pickerState = rememberTimePickerState(
        initialHour = initialHour,
        initialMinute = initialMinute,
        is24Hour = false,
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        title = { Text("Pick a time", style = AppText.titleL) },
        text = {
            // The dial itself is a fixed 256dp and does not move with the font
            // scale, but the time field above it is display type and does, so
            // at the top of the 0.85-2.0 range the picker is taller than a
            // short phone's dialog can show. House rule 7: a fixed height does
            // not shrink content, it crops it. Scrolling the slot costs nothing
            // when it fits and is the difference between reachable and not when
            // it does not — AlertDialog does not scroll this slot for us.
            // `softFill` asks what is behind it, and inside a dialog nobody
            // has said. It then assumes the grey canvas and returns white —
            // onto a dialog that is already white, which is how the dial and
            // the unselected field lost their backgrounds. `AppSheet` answers
            // the same question the same way for sheets.
            CompositionLocalProvider(
                LocalBehind provides MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    TimePicker(state = pickerState, colors = inkTimePickerColors())
                }
            }
        },
        confirmButton = {
            AppButton(
                text = "Set",
                onClick = {
                    haptics.confirm()
                    onConfirm(pickerState.hour, pickerState.minute)
                },
            )
        },
        dismissButton = { AppTextButton(text = "Cancel", onClick = onDismiss) },
    )
}

/**
 * Ink on the field you are editing, soft grey on the one you are not.
 *
 * Material's defaults draw the selected hour/minute field in
 * `primaryContainer` and the unselected one in `surfaceVariant`. This theme
 * maps **both of those to the same colour** in light mode
 * (`LightSurfaceHigh`), so the two fields came out identical: tapping the dial
 * moved the hand, and the readout gave no clue which half of "08 : 30" it was
 * moving. The content colours collided too — `onPrimaryContainer` and
 * `onSurface` are both near-black here.
 *
 * So the selected field is stated the way every other selected control in the
 * app is stated: an ink fill with its label knocked out (house rule 3 — ink is
 * for "selected toggles/chips/tabs"). The same goes for AM/PM, which had the
 * weaker version of the same problem: a pale box against no box at all.
 *
 * Nothing here is decoration. A picker whose two fields look alike is a picker
 * that does not say what it is about to change.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun inkTimePickerColors() = TimePickerDefaults.colors(
    clockDialColor = softFill(),
    selectorColor = MaterialTheme.colorScheme.primary,
    clockDialSelectedContentColor = MaterialTheme.colorScheme.onPrimary,
    clockDialContentColor = MaterialTheme.colorScheme.onSurface,
    timeSelectorSelectedContainerColor = MaterialTheme.colorScheme.primary,
    timeSelectorSelectedContentColor = MaterialTheme.colorScheme.onPrimary,
    timeSelectorContainerColor = softFill(),
    timeSelectorContentColor = MaterialTheme.colorScheme.onSurface,
    periodSelectorSelectedContainerColor = MaterialTheme.colorScheme.primary,
    periodSelectorSelectedContentColor = MaterialTheme.colorScheme.onPrimary,
    periodSelectorContainerColor = Color.Transparent,
    periodSelectorContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    periodSelectorBorderColor = MaterialTheme.colorScheme.outlineVariant,
)
