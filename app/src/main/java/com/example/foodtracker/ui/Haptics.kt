package com.example.foodtracker.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

/**
 * App-facing facade over Compose's [LocalHapticFeedback]. Keeping the call sites
 * on `haptics.confirm() / toggle() / light()` (rather than raw
 * `LocalHapticFeedback.current.performHapticFeedback(...)`) gives us:
 *
 *  - **One vocabulary** for the whole app — call sites stay short and semantic.
 *  - **One gating point** at the app root. `MainActivity` swaps the
 *    `LocalHapticFeedback` provider to a no-op `HapticFeedback` when the user
 *    disables haptics in Profile. That single override silences:
 *      • everything routed through this facade,
 *      • Material 3 components that use `LocalHapticFeedback` internally
 *        (e.g. `Slider`'s tick haptics, drag-and-drop, text-handle moves).
 *    A `Vibrator`-based helper would only silence the first group, and would
 *    also have to lie about its usage (`USAGE_UNKNOWN`) to get its extra punch,
 *    overriding the system touch-feedback setting the user already chose.
 *
 * ## A haptic has to earn its place
 *
 * Three cues, in descending weight. The rule for picking one is what the tap
 * *did*, not what it looked like:
 *
 *  - [confirm] — a rare milestone, reached once or a handful of times in the
 *    app's life. Finishing onboarding. **Not** for routine commits: if the user
 *    does it several times a day it is [toggle].
 *  - [toggle] — the core repeated action: a thing is now logged. Food into the
 *    diary, water into the day, an ingredient into a recipe.
 *  - [light] — adjusting a value before committing it. Steppers, segmented
 *    groups, option lists, chips, switches, slider and dial crossings, date
 *    picks, bottom-bar tabs, long-press, remove-with-undo, the primary
 *    Start/Add button that kicks off work.
 *
 * ## Nothing at all for
 *
 * Row navigation and back; opening a sheet, menu, dialog or system picker; a
 * visible mode switch (expand/collapse, show-all, month↔year); a form Save
 * button that closes the screen — the screen leaving *is* the feedback; text
 * entry. The screen already answered, so a buzz is noise.
 *
 * ## Consistency
 *
 * A shared control plays its own cue and callers never add one — see
 * `AppSwitch`, `NumberStepper`, `OptionList`, `ExclusiveButtonGroup`. The same
 * action plays the same cue everywhere. For an outcome with no visible result
 * (a barcode resolving), fire once on the transition.
 *
 * ## Mapping (Compose `HapticFeedbackType` → `HapticFeedbackConstants`)
 *
 * Chosen so the three stay distinct at every API level we ship to (minSdk 31).
 * `androidx.core`'s `HapticFeedbackConstantsCompat` silently degrades the API
 * 34 constants below 34, which collapses some of them onto each other:
 *
 *  - [confirm] → `Confirm` (`CONFIRM`, API 30) — the heavy one.
 *  - [toggle]  → `VirtualKey` (`VIRTUAL_KEY`, API 5) — the standard click
 *    primitive on essentially every HAL. Deliberately *not* `ToggleOn`, which
 *    falls back to `CONTEXT_CLICK` below API 34 and would then be
 *    indistinguishable from [light].
 *  - [light]   → `SegmentTick` (`SEGMENT_TICK`, API 34) — a true tick on 34+,
 *    falling back to `CONTEXT_CLICK` below it, which is what this cue used to
 *    be. Never weaker than before, better on new devices.
 *
 * There is no `reorder` cue: nothing in the app drag-reorders. There was a
 * `reject` cue with zero call sites; it went with this rewrite.
 */
class AppHaptics(private val delegate: HapticFeedback) {
    fun confirm() = delegate.performHapticFeedback(HapticFeedbackType.Confirm)
    fun toggle() = delegate.performHapticFeedback(HapticFeedbackType.VirtualKey)
    fun light() = delegate.performHapticFeedback(HapticFeedbackType.SegmentTick)
}

@Composable
fun rememberAppHaptics(): AppHaptics {
    val delegate = LocalHapticFeedback.current
    return remember(delegate) { AppHaptics(delegate) }
}

/**
 * Shared no-op [HapticFeedback] used by `MainActivity` to silence the whole
 * subtree when the user has haptics off. Exposing it as a top-level singleton
 * keeps recomposition cheap (same instance every frame the flag is `false`).
 */
val NoOpHapticFeedback: HapticFeedback = object : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {}
}
