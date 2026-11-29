package com.example.foodtracker.data

import androidx.compose.runtime.Immutable

@Immutable
data class UserProfile(
    val name: String = "",
    val ageYears: Int = 25,
    val sex: Sex = Sex.Male,
    val heightCm: Int = 170,
    val weightKg: Double = 65.0,
    /** How much someone trains. Drives protein, and the exercise half of TDEE. */
    val trainingLoad: TrainingLoad = TrainingLoad.Regular,
    /** How long a session usually runs. Scales the exercise half; protein ignores it. */
    val sessionLength: SessionLength = SessionLength.Hour,
    /** How much someone moves otherwise. Drives the other half, and nothing else. */
    val dailyMovement: DailyMovement = DailyMovement.Light,
    val goal: Goal = Goal.Maintain,
    val weightChangeRate: WeightChangeRate = WeightChangeRate.Standard,
    /**
     * Target weight in kg, only meaningful when [goal] is `Lose` or `Gain`.
     * Null = not set; the app then shows no progress banner and no goal marker
     * in the BMI visual. The caloric deficit/surplus is still driven entirely
     * by [weightChangeRate]; this field is purely for progress feedback.
     */
    val goalWeightKg: Double? = null,
    /**
     * What share of training time is endurance work rather than resistance
     * work: `0.0` = all lifting, `1.0` = all cardio, `0.5` = an even split.
     *
     * The ends are named for the *kind* of work, not the place it happens.
     * That distinction is the whole point: someone who spends half their gym
     * hour on a treadmill is at the midpoint, not at the lifting end, and
     * labelling the pole "Gym" invited exactly that mistake.
     *
     * Circuit and CrossFit-style training is the case this axis cannot
     * represent — resistance work by modality, cardio by what it costs. The
     * midpoint is the honest answer there rather than either end.
     *
     * Optional. [trainingLoad] already says *how much* someone trains; this
     * says *what kind*. It matters twice over: protein requirements turn on it
     * directly, and an hour of cardio costs well over twice an hour of lifting,
     * so it sets the calorie value of training time too.
     * Null means the question was never answered and is read as
     * [TRAINING_MIX_BALANCED], so skipping it leaves every target exactly as
     * it was before the field existed.
     */
    val trainingMix: Double? = null,
) {
    companion object {
        /** Equal parts resistance and endurance — the reading for an unset [trainingMix]. */
        const val TRAINING_MIX_BALANCED = 0.5
    }
}

/**
 * Human label for a [UserProfile.trainingMix] position. Written against the
 * five slider stops rather than exact equality, since the value round-trips
 * through a Float.
 */
fun trainingMixLabel(mix: Double?): String =
    when (mix ?: UserProfile.TRAINING_MIX_BALANCED) {
        in 0.0..0.125 -> "Lifting only"
        in 0.125..0.375 -> "Mostly lifting"
        in 0.375..0.625 -> "Even mix"
        in 0.625..0.875 -> "Mostly cardio"
        else -> "Cardio only"
    }
