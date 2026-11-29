package com.example.foodtracker.domain

import com.example.foodtracker.data.DailyMovement
import com.example.foodtracker.data.Goal
import com.example.foodtracker.data.Sex
import com.example.foodtracker.data.TrainingLoad
import com.example.foodtracker.data.UserProfile
import com.example.foodtracker.data.legacyActivityLevel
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
        goal: Goal = Goal.Maintain,
    ) = UserProfile(
        ageYears = 25,
        sex = Sex.Male,
        heightCm = 175,
        weightKg = 70.0,
        trainingLoad = load,
        dailyMovement = movement,
        trainingMix = mix,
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

    /** A cardio session is worth getting on for twice a lifting one. */
    @Test
    fun `training mix changes what a session is worth`() {
        val gym = GoalCalculator.tdee(profile(load = TrainingLoad.Frequent, mix = 0.0))
        val run = GoalCalculator.tdee(profile(load = TrainingLoad.Frequent, mix = 1.0))
        val bothEqually = GoalCalculator.tdee(profile(load = TrainingLoad.Frequent, mix = 0.5))

        assertTrue(run > gym)
        assertEquals("unset reads as the midpoint", bothEqually, GoalCalculator.tdee(profile(load = TrainingLoad.Frequent)), 0.01)
        val gymBump = gym - GoalCalculator.tdee(profile(load = TrainingLoad.None))
        val runBump = run - GoalCalculator.tdee(profile(load = TrainingLoad.None))
        // Pinned to the documented session costs — 0.22 for a typical cardio
        // session against 0.12 for a lifting one. Deliberately tight: moving
        // either constant should require coming back here and meaning it.
        assertEquals(0.22 / 0.12, runBump / gymBump, 0.01)
    }

    /**
     * The cardio end prices a *typical* session, not a full hour of running.
     *
     * It used to be 0.28 — an hour at 8-9 METs — while the tier labels only
     * ever said "sessions". A 30-minute runner was charged for 60 minutes:
     * 175 kcal a day too much at five or six a week, 255 at daily, and always
     * in the direction that quietly feeds someone.
     */
    @Test
    fun `cardio is priced as a typical session, not a full hour of running`() {
        val runner = profile(load = TrainingLoad.Frequent, movement = DailyMovement.Desk, mix = 1.0)
        assertEquals(1.4229, GoalCalculator.activityMultiplier(runner), 0.001)
        // What the old hour-priced pole would have given.
        assertTrue(GoalCalculator.tdee(runner) < 1673.75 * 1.47 - 50)
    }

    /** The scale still spans what it used to; you just reach the ends honestly. */
    @Test
    fun `multiplier stays in the range the literature supports`() {
        val lowest = GoalCalculator.activityMultiplier(profile(load = TrainingLoad.None, movement = DailyMovement.Desk))
        val highest = GoalCalculator.activityMultiplier(
            profile(load = TrainingLoad.Daily, movement = DailyMovement.Labour, mix = 1.0),
        )
        assertEquals(1.25, lowest, 0.001)
        assertTrue("top of the scale should still reach athlete territory", highest > 1.85)
        assertTrue(highest < 2.0)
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
}
