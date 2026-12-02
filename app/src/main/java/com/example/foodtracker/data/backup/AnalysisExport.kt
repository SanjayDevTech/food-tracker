package com.example.foodtracker.data.backup

import com.example.foodtracker.util.DateUtil
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.Serializable

/**
 * How far back a [AnalysisExport] reaches. Kept small and human-labelled so the
 * Profile UI can offer them directly.
 *
 * These are shortcuts, not the whole story: each one resolves to an
 * [AnalysisWindow], which is what the export actually works in. A window the
 * user picked by hand is the same kind of thing, so it travels the same path.
 */
enum class AnalysisRange(val days: Int, val label: String, val fileTag: String) {
    Week(7, "Last week", "1w"),
    Month(30, "Last month", "1m"),
    ThreeMonths(90, "Last 3 months", "3m");

    /** The dates this preset means, counted back from [today] inclusive. */
    fun window(today: Long = DateUtil.todayEpochDay()): AnalysisWindow =
        AnalysisWindow(today - days + 1, today, label, fileTag, label.lowercase(Locale.US))
}

/**
 * The two dates an export actually reads between, and how to name them.
 *
 * This exists so a preset and a hand-picked range are the same object by the
 * time anything acts on them. [AnalysisRange] used to be passed all the way
 * down to the database query, which meant "how far back" and "which dates"
 * were the same question — fine while every answer was "N days ending today",
 * and an obstacle the moment one of them was not.
 *
 * Both ends are inclusive: a window over a single day covers that day.
 */
data class AnalysisWindow(
    val startEpochDay: Long,
    val endEpochDay: Long,
    /** Shown on the button, and written into the export for the AI to read. */
    val label: String,
    /** Goes in the filename, so it has to survive a file system: no spaces or slashes. */
    val fileTag: String,
    /**
     * [label] as it reads inside a sentence — "Export logs (last week)".
     *
     * A preset's name lowercases cleanly; a date range does not, because
     * "10 nov" is not how a month is spelled. Carried rather than computed so
     * every caller gets the right casing without having to know which kind of
     * window it is holding.
     */
    val inlineLabel: String = label,
) {
    val days: Int get() = (endEpochDay - startEpochDay + 1).toInt()

    /**
     * [days] with its noun — "11 days", and "1 day" when the window is a
     * single date. Here rather than at the call sites because both the picker
     * and the row caption say it, and "1 days" shipped from one of them.
     */
    val daysLabel: String get() = if (days == 1) "1 day" else "$days days"

    companion object {
        private val LABEL_FULL = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)
        private val LABEL_SHORT = DateTimeFormatter.ofPattern("d MMM", Locale.US)
        private val TAG = DateTimeFormatter.ofPattern("yyyyMMdd", Locale.US)

        /**
         * A window from two dates the user picked, in either order.
         *
         * Nothing here rejects input. A reversed pair is swapped, because
         * dragging a range backwards is a way of saying the same thing rather
         * than a mistake worth an error message. The end is clamped to [today]
         * since there are no logs in the future, and the start is then pulled
         * back to meet it, so a range picked entirely in the future collapses
         * to today rather than inverting.
         */
        fun custom(
            firstEpochDay: Long,
            secondEpochDay: Long,
            today: Long = DateUtil.todayEpochDay(),
        ): AnalysisWindow {
            val end = minOf(maxOf(firstEpochDay, secondEpochDay), today)
            val start = minOf(minOf(firstEpochDay, secondEpochDay), end)
            return AnalysisWindow(start, end, label(start, end), tag(start, end))
        }

        /** "12 Oct – 3 Nov 2026", dropping what both ends already agree on. */
        private fun label(start: Long, end: Long): String {
            val from = DateUtil.epochDayToDate(start)
            val to = DateUtil.epochDayToDate(end)
            if (start == end) return LABEL_FULL.format(from)
            val fromText =
                if (from.year == to.year) LABEL_SHORT.format(from) else LABEL_FULL.format(from)
            return "$fromText \u2013 ${LABEL_FULL.format(to)}"
        }

        private fun tag(start: Long, end: Long): String =
            TAG.format(DateUtil.epochDayToDate(start)) + "-" +
                TAG.format(DateUtil.epochDayToDate(end))
    }
}

/**
 * A deliberately small, self-describing snapshot of the user's *food logs* over
 * a date range, shaped for feeding into an LLM ("analyse my eating habits").
 *
 * Size is kept down two ways:
 *  1. **Foods are referenced, not repeated.** Each distinct food appears once in
 *     [foods] (keyed by a short id); every entry in [logs] points at it by id.
 *     A food eaten 30 times costs one [AnalysisFood] + 30 tiny [AnalysisLog]s.
 *  2. **Zero nutrients are omitted.** [AnalysisFood.per100g] only lists nutrients
 *     the food actually contains, and values are rounded.
 *
 * This is NOT the backup format ([BackupPayload]) — it is lossy on purpose
 * (no ids/uuids/serving-variant metadata, rounded numbers) and is never
 * imported back. It exists solely to hand to an external AI.
 */
@Serializable
data class AnalysisExport(
    val app: String,
    val schema: String,
    val exportedOn: String,
    /** Plain-English description of the structure so any AI reads it correctly. */
    val readme: String,
    val range: AnalysisRangeInfo,
    /** Nutrient key → unit (e.g. "protein" → "g", "sodium" → "mg"). */
    val units: Map<String, String>,
    val profile: AnalysisProfile,
    /** The user's daily targets, for "am I on track / what to change" analysis. */
    val dailyGoals: Map<String, Double>,
    /** Distinct foods referenced by [logs], keyed by the id used in each log. */
    val foods: Map<String, AnalysisFood>,
    val logs: List<AnalysisLog>,
)

@Serializable
data class AnalysisRangeInfo(
    val label: String,
    val startDate: String,
    val endDate: String,
    val days: Int,
    val entries: Int,
    val distinctFoods: Int,
)

@Serializable
data class AnalysisProfile(
    val sex: String,
    val ageYears: Int,
    val heightCm: Int,
    val weightKg: Double,
    val goal: String,
    /** How much they train, and how much they move otherwise — see
     *  [com.example.foodtracker.data.TrainingLoad]. Two fields rather than one
     *  because an LLM reading "moderately active" cannot tell a daily lifter
     *  with a desk job from a postal worker who never trains. */
    val trainingLoad: String,
    val dailyMovement: String,
    /** Typical session length — training time is frequency times this. */
    val sessionLength: String,
    val goalWeightKg: Double? = null,
)

@Serializable
data class AnalysisFood(
    val name: String,
    val category: String,
    val brand: String? = null,
    /** True only for user-added foods; omitted (⇒ built-in) otherwise. Provenance
     *  doesn't affect analysis, so false is dropped to save space. */
    val custom: Boolean = false,
    /** Per-100 g nutrients; zero-valued nutrients are omitted. Units are in [AnalysisExport.units]. */
    val per100g: Map<String, Double>,
    /**
     * For a food the user built from ingredients: what one serving of it is
     * made of. Absent for everything else. [per100g] already includes all of
     * it, so this is for reading ("a fifth of this omelet is oil"), never for
     * adding on top.
     */
    val recipe: AnalysisRecipe? = null,
)

@Serializable
data class AnalysisRecipe(
    /** Grams of one serving as logged. */
    val servingG: Double,
    val ingredients: List<AnalysisIngredient>,
)

@Serializable
data class AnalysisIngredient(
    val name: String,
    /** Grams of this ingredient in one serving, as it went into the pan (raw). */
    val g: Double,
)

@Serializable
data class AnalysisLog(
    /** Date, ISO yyyy-MM-dd. */
    val d: String,
    val meal: String,
    /** Key into [AnalysisExport.foods]. */
    val food: String,
    /** Grams eaten. Multiply the food's per-100 g values by g/100 for this entry. */
    val g: Double,
)
