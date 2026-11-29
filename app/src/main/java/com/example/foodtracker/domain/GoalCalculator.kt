package com.example.foodtracker.domain

import com.example.foodtracker.data.Goal
import com.example.foodtracker.data.NutrientGoals
import com.example.foodtracker.data.Sex
import com.example.foodtracker.data.UserProfile
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Computes daily nutrient goals from a user profile using Mifflin-St Jeor
 * for BMR and a configurable activity multiplier for TDEE. Protein is set
 * per kg of body weight (see [proteinPerKg]), fat takes 28% of calories, and
 * carbs absorb the remainder — so the split moves with the goal and the
 * training load rather than being fixed. Micronutrient goals follow the
 * Indian ICMR RDA where reasonable, with sensible defaults otherwise.
 */
object GoalCalculator {

    fun bmr(profile: UserProfile): Double {
        // Mifflin-St Jeor
        val base = (10.0 * profile.weightKg) + (6.25 * profile.heightCm) - (5.0 * profile.ageYears)
        return when (profile.sex) {
            Sex.Male -> base + 5.0
            Sex.Female -> base - 161.0
        }
    }

    /**
     * What one typical training session costs, as a fraction of a day's BMR,
     * net of the BMR that time would have cost anyway.
     *
     * Lifting and cardio are nowhere near equivalent, and the gap is the whole
     * reason this is a function rather than a constant. The Compendium of
     * Physical Activities puts weight training with ordinary rest periods at
     * about 3.5 METs: an hour costs a 70 kg person around 245 kcal gross, but
     * ~70 of those are the BMR they would have burned sitting in a chair, so
     * the session is worth about 175 kcal net - call it 0.11 of a day's BMR,
     * and 0.12 with the modest afterburn.
     *
     * Each end prices a *typical session of that kind*, which is the only
     * footing on which the two are comparable. An hour of each is not: gym
     * sessions really do run about an hour, cardio sessions usually do not, and
     * pricing both by the hour charged a 30-minute runner for 60 minutes of
     * running. At 8-9 METs that error ran to 175 kcal a day at five or six
     * sessions a week and 255 at daily - and it only ever ran one way, since
     * almost nobody runs two hours six times a week. Overstating TDEE is the
     * failure that quietly feeds people, which is the whole thing
     * [com.example.foodtracker.data.TrainingLoad] exists to stop doing.
     *
     * So the cardio end is 0.22: around 45 minutes at 8 METs, a committed but
     * ordinary session, rather than 0.28 for a full hour of running. Someone
     * whose sessions are much longer or shorter than typical should say so by
     * moving a frequency tier, not by dragging this slider - the slider is
     * about what kind of work it is.
     *
     * [UserProfile.trainingMix] already asks which of the two someone does, for
     * protein. It belongs here too, and an unset mix sits at the midpoint.
     */
    private fun sessionCost(mix: Double): Double = 0.12 + (0.10 * mix)

    /**
     * The TDEE multiplier: non-exercise movement, plus what the training on top
     * of it actually costs, averaged across the week.
     *
     * Additive rather than a single lookup, because the two inputs are
     * independent - see [com.example.foodtracker.data.TrainingLoad] for why
     * they used to be one dial and what that got wrong. The range still spans
     * roughly 1.25 to 1.9, so nobody's targets move house; what changes is that
     * you now reach the top by being someone who trains daily *and* moves all
     * day, rather than by picking one option that assumed both.
     */
    fun activityMultiplier(profile: UserProfile): Double {
        val mix = profile.trainingMix?.coerceIn(0.0, 1.0) ?: UserProfile.TRAINING_MIX_BALANCED
        val training = profile.trainingLoad.sessionEquivalents * sessionCost(mix) / 7.0
        return profile.dailyMovement.baseMultiplier + training
    }

    fun tdee(profile: UserProfile): Double = bmr(profile) * activityMultiplier(profile)

    /**
     * Signed daily kcal delta for the chosen goal at the chosen pace. Lose
     * subtracts, Gain adds, Maintain is always zero. Magnitude follows the
     * ~7700 kcal-per-kg rule scaled to a weekly target.
     */
    fun calorieAdjustment(profile: UserProfile): Double = when (profile.goal) {
        Goal.Maintain -> 0.0
        Goal.Lose -> -profile.weightChangeRate.kcalPerDay
        Goal.Gain -> profile.weightChangeRate.kcalPerDay
    }

    fun targetCalories(profile: UserProfile): Double =
        max(1200.0, tdee(profile) + calorieAdjustment(profile))

    /**
     * Grams of protein per kg of body weight. Protein is the one macro set
     * from body mass rather than from calories, so it has to account for
     * training: 1.2 g/kg is roughly the sedentary RDA and is far too low for
     * someone holding their weight while lifting. [UserProfile.trainingLoad]
     * carries that signal — a Maintain goal runs 1.0 g/kg untrained up to
     * 1.7 g/kg for someone training daily, which is where muscle gain at stable
     * weight actually sits. [UserProfile.dailyMovement] deliberately does *not*
     * appear here: walking to work raises what you burn, not what you need to
     * rebuild, and folding it in is what made the old single dial hand a
     * sedentary five-day lifter the protein target of someone who trains less.
     *
     * Lose and Gain start higher for different reasons: a deficit needs the
     * extra protein to spare lean mass, a surplus to build it.
     *
     * [UserProfile.trainingMix] then splits that bump by *kind* of training,
     * because the two are not equivalent: the ISSN puts strength athletes
     * around 1.6-2.0 g/kg and endurance athletes around 1.2-1.4. All gym takes
     * 125% of the bump, all running 75%, and the unset midpoint takes it whole
     * — so a profile that never touches the slider gets the same number it did
     * before the field existed. The two are multiplied rather than added, which
     * also means the mix correctly does nothing at [com.example.foodtracker.data.TrainingLoad.None]: there
     * is no training to characterise.
     */
    fun proteinPerKg(profile: UserProfile): Double {
        val base = when (profile.goal) {
            Goal.Maintain -> 1.0
            Goal.Gain -> 1.3
            Goal.Lose -> 1.5
        }
        val training = profile.trainingLoad.proteinBump
        val mix = profile.trainingMix?.coerceIn(0.0, 1.0) ?: UserProfile.TRAINING_MIX_BALANCED
        val emphasis = 1.25 - (0.5 * mix)
        // Clamped to the span the literature actually supports. Only the
        // extreme corner (hard cut, athlete, all gym) reaches the ceiling.
        return (base + training * emphasis).coerceIn(0.8, 2.4)
    }

    fun goalsFor(profile: UserProfile): NutrientGoals {
        val cals = targetCalories(profile)

        // Capped at 40% of calories. Body-weight protein and calorie-derived
        // fat are computed independently, so a heavy person pinned to the
        // 1200 kcal floor could otherwise be handed 200 g of protein and
        // almost no carbs. Inert for any realistic profile — a hard cut at
        // 2.3 g/kg still only reaches about 30%.
        val proteinG = min(profile.weightKg * proteinPerKg(profile), (cals * 0.40) / 4.0)
        val fatG = (cals * 0.28) / 9.0
        val proteinCals = proteinG * 4.0
        val fatCals = fatG * 9.0
        val carbCals = max(0.0, cals - proteinCals - fatCals)
        val carbsG = carbCals / 4.0
        val fiberG = max(25.0, cals / 1000.0 * 14.0)
        val sugarG = (cals * 0.10) / 4.0
        val satFatG = (cals * 0.10) / 9.0

        // ICMR-leaning micro RDA defaults
        val isFemale = profile.sex == Sex.Female
        return NutrientGoals(
            calories = cals.roundTo(0),
            carbs = carbsG.roundTo(0),
            protein = proteinG.roundTo(0),
            fat = fatG.roundTo(0),
            fiber = fiberG.roundTo(0),
            sugar = sugarG.roundTo(0),
            saturatedFat = satFatG.roundTo(0),
            omega3 = 1.6,
            // Deliberately zero, and deliberately not a target: the field is
            // NutrientTarget.Untargeted, so nothing reads this number. 300 mg
            // was the pre-2015 DGA cap and no current guideline has reinstated
            // it — see NutrientTarget.Untargeted for the three sources.
            cholesterol = 0.0,
            sodium = 2300.0,
            calcium = 1000.0,
            iron = if (isFemale) 21.0 else 11.0,
            magnesium = if (isFemale) 310.0 else 400.0,
            potassium = 3500.0,
            zinc = if (isFemale) 8.0 else 11.0,
            phosphorus = 700.0,
            selenium = 55.0,
            copper = 0.9,
            manganese = if (isFemale) 1.8 else 2.3,
            choline = if (isFemale) 425.0 else 550.0,
            vitaminA = 900.0,
            vitaminC = if (isFemale) 75.0 else 90.0,
            vitaminD = 15.0,
            vitaminE = 15.0,
            vitaminK = if (isFemale) 90.0 else 120.0,
            vitaminB12 = 2.4,
            folate = 400.0,
            vitaminB1 = if (isFemale) 1.1 else 1.2,
            vitaminB2 = if (isFemale) 1.1 else 1.3,
            vitaminB3 = if (isFemale) 14.0 else 16.0,
            vitaminB6 = 1.3,
            waterMl = (profile.weightKg * 35.0).roundToInt().coerceAtLeast(1500),
        )
    }

    private fun Double.roundTo(decimals: Int): Double {
        var factor = 1.0
        repeat(decimals) { factor *= 10.0 }
        return Math.round(this * factor) / factor
    }
}
