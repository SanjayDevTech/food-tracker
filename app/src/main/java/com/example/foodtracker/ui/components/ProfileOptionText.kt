package com.example.foodtracker.ui.components

import com.example.foodtracker.data.DailyMovement
import com.example.foodtracker.data.TrainingLoad
import com.example.foodtracker.data.WeightChangeRate

/** "3–4 a week" — the row's title; [detail] says what counts. */
val TrainingLoad.title: String
    get() = when (this) {
        TrainingLoad.None -> "None"
        TrainingLoad.Occasional -> "1–2 a week"
        TrainingLoad.Regular -> "3–4 a week"
        TrainingLoad.Frequent -> "5–6 a week"
        TrainingLoad.Daily -> "Daily"
    }

/**
 * Deliberately says *sessions*, not "exercise days". The old copy asked how
 * many days a week you exercised and then priced in a day's walking on top,
 * which is the mistake this whole split exists to undo — so the captions now
 * describe only what happens in the session, and the walking is asked for
 * separately in [DailyMovement.detail].
 */
val TrainingLoad.detail: String
    get() = when (this) {
        TrainingLoad.None -> "No deliberate training"
        TrainingLoad.Occasional -> "A session or two most weeks, around an hour"
        TrainingLoad.Regular -> "Three or four sessions a week, around an hour"
        TrainingLoad.Frequent -> "Five or six sessions a week, around an hour"
        TrainingLoad.Daily -> "Every day, or sessions well over an hour"
    }

/**
 * Shown under the training list, because every tier carries an assumption
 * about session length and only [TrainingLoad.Daily] used to admit it.
 *
 * Saying it is most of the fix. The arithmetic has to assume *some* length,
 * and a reader who trains in half-hour blocks can only correct for it if they
 * know the assumption is there — at which point dropping a tier is exactly the
 * right move, and costs nothing.
 */
const val TRAINING_LENGTH_HINT: String =
    "Sessions much shorter than an hour? Pick the tier below."

val DailyMovement.title: String
    get() = when (this) {
        DailyMovement.Desk -> "Mostly seated"
        DailyMovement.Light -> "Some walking"
        DailyMovement.OnFeet -> "On your feet"
        DailyMovement.Labour -> "Always moving"
    }

val DailyMovement.detail: String
    get() = when (this) {
        DailyMovement.Desk -> "Desk job, drive or sit to commute, little walking"
        DailyMovement.Light -> "Errands, chores, a walk here and there"
        DailyMovement.OnFeet -> "Standing or walking much of the day"
        DailyMovement.Labour -> "Manual work, or on the move all day"
    }

/**
 * A rough daily step count for each movement level, shown as a dim third line.
 *
 * Reference only — nothing is derived from it, and it is deliberately vague.
 * Steps are the part of non-exercise movement people can actually see on a
 * phone, but they are not the whole of it: standing instead of sitting costs
 * something like 150 kcal over a working day without moving the counter at
 * all, and carrying, stairs and fidgeting are invisible to it too. So someone
 * who stands at a bench all day on 5,000 steps still belongs in
 * [DailyMovement.OnFeet]. The numbers are here to help people place themselves,
 * not to be matched exactly.
 */
val DailyMovement.steps: String
    get() = when (this) {
        DailyMovement.Desk -> "~3,000–4,000 steps"
        DailyMovement.Light -> "~5,000–7,000 steps"
        DailyMovement.OnFeet -> "~9,000–12,000 steps"
        DailyMovement.Labour -> "~12,000+ steps"
    }

/** "Standard" — the tile's title, short enough for one line in a grid; [detail] is the pace. */
val WeightChangeRate.title: String
    get() = when (this) {
        WeightChangeRate.Mild -> "Mild"
        WeightChangeRate.Standard -> "Standard"
        WeightChangeRate.Aggressive -> "Fast"
        WeightChangeRate.VeryAggressive -> "Very fast"
    }

val WeightChangeRate.detail: String
    get() = "${if (kgPerWeek % 1.0 == 0.0) kgPerWeek.toInt() else kgPerWeek} kg a week"
