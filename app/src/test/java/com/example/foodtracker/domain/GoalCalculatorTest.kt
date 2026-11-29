package com.example.foodtracker.domain

import com.example.foodtracker.data.AllNutrientFields
import com.example.foodtracker.data.DailyMovement
import com.example.foodtracker.data.Goal
import com.example.foodtracker.data.NutrientStatus
import com.example.foodtracker.data.NutrientTarget
import com.example.foodtracker.data.SessionLength
import com.example.foodtracker.data.Sex
import com.example.foodtracker.data.TrainingLoad
import com.example.foodtracker.data.UserProfile
import com.example.foodtracker.data.legacyActivityLevel
import com.example.foodtracker.data.statusFor
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Covers the TDEE model after the activity dial was split into
 * [TrainingLoad] and [DailyMovement].
 *
 * The reference body throughout is 70 kg / 175 cm / 25 y male, whose
 * Mifflin-St Jeor BMR is 1673.75 kcal. Numbers below are checked against that
 * rather than against the multiplier alone, since kcal is what the user sees.
 */
class GoalCalculatorTest {

    private fun profile(
        load: TrainingLoad = TrainingLoad.Regular,
        movement: DailyMovement = DailyMovement.Light,
        mix: Double? = null,
        length: SessionLength = SessionLength.Hour,
        goal: Goal = Goal.Maintain,
    ) = UserProfile(
        ageYears = 25,
        sex = Sex.Male,
        heightCm = 175,
        weightKg = 70.0,
        trainingLoad = load,
        dailyMovement = movement,
        trainingMix = mix,
        sessionLength = length,
        goal = goal,
    )

    @Test
    fun `bmr follows Mifflin-St Jeor`() {
        assertEquals(1673.75, GoalCalculator.bmr(profile()), 0.01)
    }

    /**
     * The case that prompted the split: five gym sessions a week and a desk
     * job. The old single dial called this "Moderate" and multiplied by 1.55
     * (2594 kcal) because the label only asked about exercise frequency. The
     * honest figure is a sedentary base plus what five hours of lifting
     * actually costs, which is a little over 300 kcal a day less.
     */
    @Test
    fun `hard training with no walking no longer buys an average person's NEAT`() {
        val lifter = profile(load = TrainingLoad.Frequent, movement = DailyMovement.Desk, mix = 0.0)
        val tdee = GoalCalculator.tdee(lifter)

        assertEquals(1.344, GoalCalculator.activityMultiplier(lifter), 0.001)
        assertEquals(2249.0, tdee, 1.0)
        assertTrue("must land well below the old 1.55 dial", tdee < 1673.75 * 1.55 - 300)
    }

    /** Movement and training move the number independently — the point of the split. */
    @Test
    fun `the two dials are independent`() {
        val base = profile(load = TrainingLoad.None, movement = DailyMovement.Desk)
        val trainsOnly = profile(load = TrainingLoad.Frequent, movement = DailyMovement.Desk)
        val walksOnly = profile(load = TrainingLoad.None, movement = DailyMovement.Labour)

        assertTrue(GoalCalculator.tdee(trainsOnly) > GoalCalculator.tdee(base))
        assertTrue(GoalCalculator.tdee(walksOnly) > GoalCalculator.tdee(base))
        // Walking all day beats five gym sessions, which is the uncomfortable
        // truth about how little resistance work costs.
        assertTrue(GoalCalculator.tdee(walksOnly) > GoalCalculator.tdee(trainsOnly))
    }

    /** An hour of cardio is worth well over twice an hour of lifting. */
    @Test
    fun `training mix changes what a session is worth`() {
        val gym = GoalCalculator.tdee(profile(load = TrainingLoad.Frequent, mix = 0.0))
        val run = GoalCalculator.tdee(profile(load = TrainingLoad.Frequent, mix = 1.0))
        val bothEqually = GoalCalculator.tdee(profile(load = TrainingLoad.Frequent, mix = 0.5))

        assertTrue(run > gym)
        assertEquals("unset reads as the midpoint", bothEqually, GoalCalculator.tdee(profile(load = TrainingLoad.Frequent)), 0.01)
        val gymBump = gym - GoalCalculator.tdee(profile(load = TrainingLoad.None))
        val runBump = run - GoalCalculator.tdee(profile(load = TrainingLoad.None))
        // Pinned to the documented per-hour costs — 0.28 for cardio against
        // 0.12 for lifting. Deliberately tight: moving either constant should
        // require coming back here and meaning it.
        assertEquals(0.28 / 0.12, runBump / gymBump, 0.01)
    }

    /**
     * Session length scales training linearly, because it is asked rather
     * than assumed.
     *
     * Two earlier attempts to dodge the question both failed, in opposite
     * directions. Pricing a notional hour charged a 30-minute runner for 60
     * minutes -- 175 kcal a day too much at five or six sessions a week.
     * Pricing a notional "typical session" instead only moved the error, since
     * length tracks frequency: a five-a-week runner does 45-60 minutes, a
     * once-a-week one does 30. No constant is right for both.
     */
    @Test
    fun `session length scales what training costs`() {
        val desk = DailyMovement.Desk
        val untrained = GoalCalculator.tdee(profile(load = TrainingLoad.None, movement = desk))
        val halfHour =
            profile(load = TrainingLoad.Frequent, movement = desk, mix = 1.0, length = SessionLength.Short)
        val fullHour =
            profile(load = TrainingLoad.Frequent, movement = desk, mix = 1.0, length = SessionLength.Hour)

        val halfBump = GoalCalculator.tdee(halfHour) - untrained
        val fullBump = GoalCalculator.tdee(fullHour) - untrained
        assertEquals("half the time, half the cost", fullBump / 2.0, halfBump, 0.01)

        // The 30-minute runner is no longer charged for an hour of running.
        assertEquals(1.36, GoalCalculator.activityMultiplier(halfHour), 0.001)
        assertTrue(GoalCalculator.tdee(halfHour) < GoalCalculator.tdee(fullHour) - 150)
    }

    /** Length is burn, not repair: the protein target must not move with it. */
    @Test
    fun `protein ignores session length`() {
        val short = profile(load = TrainingLoad.Frequent, length = SessionLength.Short)
        val long = profile(load = TrainingLoad.Frequent, length = SessionLength.Long)
        assertEquals(GoalCalculator.proteinPerKg(short), GoalCalculator.proteinPerKg(long), 0.0001)
    }

    /** The scale still spans what it used to; you just reach the ends honestly. */
    @Test
    fun `multiplier stays in the range the literature supports`() {
        val lowest = GoalCalculator.activityMultiplier(profile(load = TrainingLoad.None, movement = DailyMovement.Desk))
        val highest = GoalCalculator.activityMultiplier(
            profile(
                load = TrainingLoad.Daily,
                movement = DailyMovement.Labour,
                mix = 1.0,
                length = SessionLength.Long,
            ),
        )
        assertEquals(1.25, lowest, 0.001)
        // Manual work plus 90 minutes of cardio every day. A real person, and
        // inside the FAO/WHO "vigorously active" band of 2.0-2.4 -- but only
        // reachable by answering all four questions that way.
        assertEquals(2.07, highest, 0.001)
    }

    /** Movement is burn, not repair: it must not touch the protein target. */
    @Test
    fun `protein tracks training only`() {
        val desk = profile(load = TrainingLoad.Frequent, movement = DailyMovement.Desk)
        val labour = profile(load = TrainingLoad.Frequent, movement = DailyMovement.Labour)
        assertEquals(GoalCalculator.proteinPerKg(desk), GoalCalculator.proteinPerKg(labour), 0.0001)

        val untrained = profile(load = TrainingLoad.None)
        assertTrue(GoalCalculator.proteinPerKg(desk) > GoalCalculator.proteinPerKg(untrained))
    }

    /**
     * Five or six gym sessions a week should put a maintaining lifter inside
     * the ISSN's 1.6–2.0 g/kg band. Under the old dial the same person got
     * 1.5 g/kg, which was short of it.
     */
    @Test
    fun `a frequent lifter lands in the ISSN band`() {
        val gymLifter = profile(load = TrainingLoad.Frequent, mix = 0.0)
        val perKg = GoalCalculator.proteinPerKg(gymLifter)
        assertTrue("got $perKg", perKg in 1.6..2.0)
    }

    /** Old stored values must still read as something sane, never as a default. */
    @Test
    fun `legacy activity levels split into sensible pairs`() {
        assertEquals(TrainingLoad.None to DailyMovement.Desk, legacyActivityLevel("Sedentary"))
        assertEquals(TrainingLoad.Occasional to DailyMovement.Light, legacyActivityLevel("Light"))
        assertEquals(TrainingLoad.Regular to DailyMovement.Light, legacyActivityLevel("Moderate"))
        assertEquals(TrainingLoad.Frequent to DailyMovement.Light, legacyActivityLevel("Active"))
        assertEquals(TrainingLoad.Daily to DailyMovement.OnFeet, legacyActivityLevel("VeryActive"))
        // Unreadable or absent falls back to what the old default meant.
        assertEquals(TrainingLoad.Regular to DailyMovement.Light, legacyActivityLevel(null))
        assertEquals(TrainingLoad.Regular to DailyMovement.Light, legacyActivityLevel("nonsense"))
    }

    /** The 1200 kcal floor still wins over any combination of dials. */
    @Test
    fun `target never drops below the floor`() {
        val tiny = UserProfile(
            ageYears = 70,
            sex = Sex.Female,
            heightCm = 145,
            weightKg = 40.0,
            trainingLoad = TrainingLoad.None,
            dailyMovement = DailyMovement.Desk,
            goal = Goal.Lose,
        )
        assertTrue(GoalCalculator.targetCalories(tiny) >= 1200.0)
    }

    /**
     * WHO's 10% ceiling is a ceiling on *free* sugars, so it belongs on
     * `freeSugar` and nowhere else. Total sugar must carry no target at all:
     * a zero goal would be read as "you have met none of it", which is the
     * opposite of "there is nothing here to meet".
     */
    @Test
    fun `the sugar limit sits on free sugar and total sugar has none`() {
        val goals = GoalCalculator.goalsFor(profile())
        val cals = GoalCalculator.targetCalories(profile())
        assertEquals((cals * 0.10 / 4.0).roundToInt().toDouble(), goals.freeSugar, 0.5)
        assertEquals(0.0, goals.sugar, 0.0)

        val sugarField = AllNutrientFields.first { it.key == "sugar" }
        val freeField = AllNutrientFields.first { it.key == "freeSugar" }
        assertEquals(NutrientTarget.Untargeted, sugarField.target)
        assertEquals(NutrientTarget.Limit, freeField.target)
        // Untargeted means untracked, not failed — the distinction the whole
        // enum exists for.
        assertEquals(NutrientStatus.Untracked, sugarField.statusFor(40.0, goals.sugar))
    }
}
