package com.example.foodtracker.data

enum class MealType(val displayName: String, val emoji: String) {
    Breakfast("Breakfast", "🌞"),
    Lunch("Lunch", "🍛"),
    Snack("Snack", "🍪"),
    Dinner("Dinner", "🌙");

    companion object {
        fun fromName(name: String): MealType = entries.firstOrNull { it.name == name } ?: Snack

        /**
         * The meal the wall clock says you are in.
         *
         * One definition, because there were two and they disagreed: Today's
         * FAB called 18:00–19:00 dinner while the deep-link router called it a
         * snack, so the same tap landed in different meals depending on which
         * screen you came from. 19:00 wins — filter coffee and an evening
         * tiffin are the overwhelmingly more likely 18:30, and a wrong guess
         * costs one tap on a footer chip either way.
         *
         * Drives Today's auto-expanded row and FAB, the reminder deep links,
         * and the meal an any-time plan line is checked off into.
         */
        fun currentForTime(): MealType {
            val hour = java.time.LocalTime.now().hour
            return when {
                hour < 11 -> Breakfast
                hour < 15 -> Lunch
                hour < 19 -> Snack
                else -> Dinner
            }
        }
    }
}

enum class FoodCategory(val displayName: String) {
    SouthIndian("South Indian"),
    NorthIndian("North Indian"),
    Snack("Snack"),
    Beverage("Beverage"),
    Dairy("Dairy"),
    Fruit("Fruit"),
    Vegetable("Vegetable"),
    Grain("Grain"),
    Protein("Protein"),
    Packaged("Packaged"),
    Custom("Custom"),
    Other("Other");

    companion object {
        fun fromName(name: String): FoodCategory = entries.firstOrNull { it.name == name } ?: Other
    }
}

enum class ActivityType(val displayName: String, val metValue: Double) {
    Walking("Walking", 3.5),
    BriskWalking("Brisk Walking", 4.5),
    Running("Running", 9.8),
    Cycling("Cycling", 7.5),
    Swimming("Swimming", 8.0),
    Yoga("Yoga", 3.0),
    WeightTraining("Weight Training", 5.0),
    HIIT("HIIT", 9.0),
    Dancing("Dancing", 5.0),
    Cardio("Cardio", 7.0),
    Other("Other", 4.0);

    companion object {
        fun fromName(name: String): ActivityType = entries.firstOrNull { it.name == name } ?: Other
    }
}

enum class Sex(val displayName: String) {
    Male("Male"), Female("Female");

    companion object {
        fun fromName(name: String): Sex = entries.firstOrNull { it.name == name } ?: Male
    }
}

/**
 * How much deliberate training someone does in a typical week.
 *
 * This is *training only*. How much someone moves the rest of the day is
 * [DailyMovement], and the two are genuinely independent: a desk job with five
 * gym sessions and a postal round with none are different people who used to
 * get the same answer.
 *
 * They used to be one dial, `ActivityLevel`, and that was a real bug rather
 * than a simplification. Its options were labelled by exercise frequency
 * ("Moderate - exercise 3-5 days a week") but its multipliers came straight
 * from Harris-Benedict, where they stand for *total* daily activity: job,
 * walking, fidgeting and training together. So picking an option by the only
 * thing its label mentioned also, silently, bought you the non-exercise
 * movement of an average person. Someone who trains hard and otherwise sits
 * still was overfed by it - about 400 kcal a day at the middle setting - and
 * had no way to say so. Splitting the dial is the fix.
 *
 * [sessionsPerWeek] is exactly that and nothing more. It used to carry a
 * second, unstated job - the top tier was eight rather than seven because
 * people who train daily also tend to train longer - and that fudge is gone
 * now [SessionLength] asks the question outright. One field, one meaning.
 *
 * [proteinBump] is the g/kg this tier adds to the goal baseline; see
 * [com.example.foodtracker.domain.GoalCalculator.proteinPerKg]. Note it keys
 * off frequency and not off [SessionLength]: the ISSN bands this was
 * calibrated against are stated per training day rather than per minute, and
 * the tiers already land inside them. Folding length in would need the whole
 * thing re-derived, so it is left alone deliberately.
 */
enum class TrainingLoad(
    val displayName: String,
    val sessionsPerWeek: Double,
    val proteinBump: Double,
) {
    None("No training", 0.0, 0.0),
    Occasional("1-2 sessions a week", 1.5, 0.2),
    Regular("3-4 sessions a week", 3.5, 0.4),
    Frequent("5-6 sessions a week", 5.5, 0.55),
    Daily("Every day", 7.0, 0.7);

    companion object {
        fun fromName(name: String?): TrainingLoad = entries.firstOrNull { it.name == name } ?: Regular
    }
}

/**
 * How long a training session usually runs, in hours.
 *
 * Asked because the arithmetic cannot avoid assuming *something*, and every
 * silent assumption here has been wrong for somebody. Pricing a notional hour
 * charged a 30-minute runner for 60 minutes of running - 175 kcal a day too
 * much at five or six sessions a week - and pricing a notional "typical
 * session" instead only moved the error around, because session length tracks
 * how often someone trains: a five-a-week runner does 45-60 minutes, a
 * once-a-week one does 30. No single constant is right for both, so the
 * constant is gone and this is a question.
 *
 * That lets [com.example.foodtracker.domain.GoalCalculator.sessionCost] go
 * back to pricing an honest *hour* of each kind of work, straight off the
 * Compendium's MET values, with [hours] doing the scaling.
 *
 * [Hour] is the default, which is what every frequency caption already implied
 * before this question existed.
 */
enum class SessionLength(val displayName: String, val hours: Double) {
    Short("About 30 minutes", 0.5),
    Medium("About 45 minutes", 0.75),
    Hour("About an hour", 1.0),
    Long("90 minutes or more", 1.5);

    companion object {
        fun fromName(name: String?): SessionLength = entries.firstOrNull { it.name == name } ?: Hour
    }
}

/**
 * Everything someone burns beyond their BMR that isn't training: the walk to
 * work, standing, stairs, chores, fidgeting. NEAT, in the literature, and for
 * most people it is a bigger number than their exercise.
 *
 * [baseMultiplier] is the whole TDEE multiplier *before* training is added, so
 * it carries BMR itself, the thermic effect of food, and this much movement.
 * [Desk] sits at 1.25 rather than the textbook 1.2 because 1.2 describes
 * someone who does not get up, which is a hospital bed and not a desk job.
 * Training is added on top in
 * [com.example.foodtracker.domain.GoalCalculator.activityMultiplier], so the
 * top of the old scale is now reached by a combination - a physical job plus
 * daily training lands near 1.9, where "Very Active (athlete)" used to sit on
 * its own.
 */
enum class DailyMovement(val displayName: String, val baseMultiplier: Double) {
    Desk("Sitting most of the day", 1.25),
    Light("Some walking", 1.35),
    OnFeet("On your feet a lot", 1.47),
    Labour("Moving all day", 1.65);

    companion object {
        fun fromName(name: String?): DailyMovement = entries.firstOrNull { it.name == name } ?: Light
    }
}

/**
 * Reads a value stored by the old single `ActivityLevel` dial as the
 * [TrainingLoad] / [DailyMovement] pair that replaces it.
 *
 * Each old option is mapped to the training frequency its *label* promised,
 * paired with the movement its *multiplier* was quietly assuming - ordinary
 * walking for the middle of the range, more than that for "athlete or physical
 * job". The resulting calorie targets are a little lower than the old ones at
 * the top of the scale. That is the correction, not a regression: the old
 * numbers were counting exercise twice for anyone who did not also walk.
 *
 * Kept for stored profiles and for backups written before the split; both
 * supply the raw string, and an unrecognised one reads as the old default.
 */
fun legacyActivityLevel(stored: String?): Pair<TrainingLoad, DailyMovement> = when (stored) {
    "Sedentary" -> TrainingLoad.None to DailyMovement.Desk
    "Light" -> TrainingLoad.Occasional to DailyMovement.Light
    "Active" -> TrainingLoad.Frequent to DailyMovement.Light
    "VeryActive" -> TrainingLoad.Daily to DailyMovement.OnFeet
    // "Moderate", and anything unreadable: the old default.
    else -> TrainingLoad.Regular to DailyMovement.Light
}

enum class Goal(val displayName: String) {
    Lose("Lose weight"),
    Maintain("Maintain weight"),
    Gain("Gain weight");

    companion object {
        fun fromName(name: String): Goal = entries.firstOrNull { it.name == name } ?: Maintain
    }
}

/**
 * Pace selector for Lose / Gain goals. The kcal delta per day is derived from
 * the kg/week target using the rule of thumb ~7700 kcal per kilogram of body
 * mass — direction (deficit vs surplus) is taken from the [Goal]. Ignored when
 * the goal is [Goal.Maintain].
 */
enum class WeightChangeRate(val displayName: String, val kgPerWeek: Double) {
    Mild("Mild · 0.25 kg/week", 0.25),
    Standard("Standard · 0.5 kg/week", 0.5),
    Aggressive("Aggressive · 0.75 kg/week", 0.75),
    VeryAggressive("Very aggressive · 1 kg/week", 1.0);

    /** Approximate daily kcal delta needed to hit this weekly rate (unsigned). */
    val kcalPerDay: Double get() = kgPerWeek * 7700.0 / 7.0

    companion object {
        fun fromName(name: String?): WeightChangeRate =
            entries.firstOrNull { it.name == name } ?: Standard
    }
}
