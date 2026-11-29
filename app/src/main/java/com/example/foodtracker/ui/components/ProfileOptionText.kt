package com.example.foodtracker.ui.components

import com.example.foodtracker.data.DailyMovement
import com.example.foodtracker.data.SessionLength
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
 * which is the mistake this whole split exists to undo — so the captions
 * describe only what happens in the session, the walking is asked for
 * separately in [DailyMovement.detail], and how long a session runs is asked
 * for separately again in [SessionLength.title].
 *
 * These said "around an hour" for a while, back when the arithmetic had to
 * assume a length and the honest thing was to admit which. That is a question
 * now, so the captions are back to saying only what they know.
 */
val TrainingLoad.detail: String
    get() = when (this) {
        TrainingLoad.None -> "No deliberate training"
        TrainingLoad.Occasional -> "A session or two, most weeks"
        TrainingLoad.Regular -> "Three or four sessions a week"
        TrainingLoad.Frequent -> "Five or six sessions a week"
        TrainingLoad.Daily -> "A session every day"
    }

/** "45 min" — short enough for one line in a two-column grid. */
val SessionLength.title: String
    get() = when (this) {
        SessionLength.Short -> "30 min"
        SessionLength.Medium -> "45 min"
        SessionLength.Hour -> "An hour"
        SessionLength.Long -> "90 min+"
    }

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
