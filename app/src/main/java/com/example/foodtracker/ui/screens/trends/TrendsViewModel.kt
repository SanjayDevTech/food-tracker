package com.example.foodtracker.ui.screens.trends

import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers
import com.example.foodtracker.domain.MealTiming
import com.example.foodtracker.domain.planWeightPath
import com.example.foodtracker.domain.paceKgPerWeek
import com.example.foodtracker.domain.goalReachDay
import com.example.foodtracker.data.Goal
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.foodtracker.data.AllNutrientFields
import com.example.foodtracker.data.FoodRepository
import com.example.foodtracker.data.NutrientField
import com.example.foodtracker.data.NutrientGoals
import com.example.foodtracker.data.NutrientStatus
import com.example.foodtracker.data.Nutrients
import com.example.foodtracker.data.ProfileStore
import com.example.foodtracker.data.UserProfile
import com.example.foodtracker.data.db.DailyWaterTotal
import com.example.foodtracker.data.db.FoodLogWithFood
import com.example.foodtracker.data.db.WeightLogEntity
import com.example.foodtracker.data.db.nutrients
import com.example.foodtracker.data.onTrack
import com.example.foodtracker.data.statusFor
import com.example.foodtracker.domain.GoalCalculator
import com.example.foodtracker.ui.components.DailyValue
import com.example.foodtracker.ui.components.LinePoint
import com.example.foodtracker.util.DateUtil
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * The window every card on Trends summarises.
 *
 * Four stops, labelled the way the control shows them (`7d`, not `Week`): the
 * segmented control is four cells wide on a 412dp screen, and "3 months" does
 * not fit in one. The old set went 7/30/90/180; a year replaces six months
 * because the weight card is the one people scrub back through, and a year is
 * the window a weight trend actually means something over.
 */
enum class TrendsRange(val label: String, val days: Int) {
    Week("7d", 7),
    Month("30d", 30),
    Quarter("90d", 90),
    Year("1y", 365),
}

/**
 * One column of the macros chart: a day, or — over longer ranges — the daily
 * average of a bucket of days. See [bucketSizeFor].
 */
data class MacroBar(
    val label: String,
    val carbs: Double,
    val protein: Double,
    val fat: Double,
) {
    val total: Double get() = carbs + protein + fat
}

/**
 * One row of the nutrient heatmap: a nutrient, and how each day went for it.
 *
 * [missedDays] counts only days that were actually logged — see
 * [TrendsUiState.heatmapLoggedDays] for why that distinction matters.
 */
data class NutrientTrendRow(
    val field: NutrientField,
    val statuses: List<NutrientStatus>,
    val missedDays: Int,
)

/**
 * One food's share of the window: how often it was logged, and what it came to.
 *
 * Folded from the rows the screen already observes, not queried. A row is
 * priced by [com.example.foodtracker.data.db.nutrients], which reads the oil,
 * style and oil amount recorded *on that row* against the food's own defaults
 * — a samosa fried in palmolein is not the samosa fried in coconut oil.
 * None of that survives being rewritten as a SQL `SUM`, and a query that tried
 * would be a second copy of the pricing rule, free to drift from the first.
 */
data class FoodTally(
    val id: Long,
    val name: String,
    /** Log entries, not days: twice in one day is twice. */
    val times: Int,
    val calories: Double,
)

data class TrendsUiState(
    val range: TrendsRange = TrendsRange.Week,
    /**
     * How many whole periods back the window sits. 0 is the window ending
     * today, 1 is the [TrendsRange.days] before that, and so on.
     */
    val periodsBack: Int = 0,
    /** The last day of the window. [today] when [periodsBack] is 0. */
    val windowEnd: Long = 0,
    /** False once the window has walked past the oldest day with anything in it. */
    val canStepBack: Boolean = false,

    val calories: List<LinePoint> = emptyList(),
    val calorieAvg: Int = 0,
    val calorieGoal: Double = 0.0,

    val macroBars: List<MacroBar> = emptyList(),
    val macroAvgCarbs: Double = 0.0,
    val macroAvgProtein: Double = 0.0,
    val macroAvgFat: Double = 0.0,
    val proteinMetDays: Int = 0,
    val loggedDays: Int = 0,

    /** Worst-first by calories, capped at [TOP_FOODS_KEPT]. */
    val topFoods: List<FoodTally> = emptyList(),
    /** Every distinct food in the window, including the ones past the cap. */
    val distinctFoods: Int = 0,
    /** Everything eaten in the window, the denominator for a food's share. */
    val windowCalories: Double = 0.0,

    val heatmap: List<NutrientTrendRow> = emptyList(),
    val heatmapDays: Int = 0,
    val heatmapLoggedDays: Int = 0,
    val heatmapFirstLabel: String = "",
    val heatmapLastLabel: String = "",

    val weight: List<LinePoint> = emptyList(),
    val weightEntries: List<WeightLogEntity> = emptyList(),
    val weightChange: Double? = null,
    val latestWeightKg: Double? = null,
    val goalWeightKg: Double? = null,

    val water: List<LinePoint> = emptyList(),
    val waterBars: List<DailyValue> = emptyList(),
    val waterAvgMl: Int = 0,
    val waterGoalMl: Int = 0,

    // ---- Plan vs actual (time-based, so it can run past today) ----------
    val rangeStart: Long = 0,
    val today: Long = 0,
    /** How far the chart's axis runs. Past today on the live window; [windowEnd] on an older one. */
    val forecastEnd: Long = 0,
    /** Calories on each logged day — days with nothing logged are left out, not zeroed. */
    val calorieSeries: List<Pair<Long, Double>> = emptyList(),
    val weightSeries: List<Pair<Long, Double>> = emptyList(),
    /** The planned weight path from the goal and pace set in onboarding/profile. */
    val weightPlan: List<Pair<Long, Double>> = emptyList(),
    val goalReachDay: Long? = null,
    /** Planned kg/week, negative to lose. */
    val planRateKgPerWeek: Double = 0.0,
    /** kg/week your logged average implies against your burn; null until a day is logged. */
    val paceKgPerWeek: Double? = null,

    // ---- Meal timing -----------------------------------------------------
    /** Each logged day's meal times, as eating-day minutes (after midnight sorts last). */
    val timing: List<Pair<Long, List<Int>>> = emptyList(),
) {
    val timingDays: Int get() = timing.size
    /** Days whose last meal was late (see MealTiming.LATE_FROM). */
    val lateDays: Int get() = timing.count { (_, m) -> m.last() >= LATE_MINUTE }
    val avgFirstMinute: Int? get() = timing.takeIf { it.isNotEmpty() }?.map { it.second.first() }?.average()?.roundToInt()
    val avgLastMinute: Int? get() = timing.takeIf { it.isNotEmpty() }?.map { it.second.last() }?.average()?.roundToInt()
    /** Average hours between the first and last meal of a day. */
    val avgWindowHours: Double? get() = timing.takeIf { it.isNotEmpty() }
        ?.map { (it.second.last() - it.second.first()) / 60.0 }?.average()
    /** Nutrients missed on more than half of the logged days — the card's insight. */
    val chronicallyMissed: Int
        get() = heatmap.count { heatmapLoggedDays > 0 && it.missedDays * 2 > heatmapLoggedDays }

    /** What a food accounts for, as a fraction of the window. */
    fun shareOf(food: FoodTally): Float =
        if (windowCalories <= 0.0) 0f else (food.calories / windowCalories).toFloat()

    /** The live window — the only one whose charts have anything ahead of them. */
    val isCurrent: Boolean get() = periodsBack == 0

    /**
     * Where to draw the "today" marker, or null when today is not in frame.
     *
     * An older window is entirely behind us: shading it as forecast and
     * labelling its right edge "Today" would be a straight lie, and clamping
     * the marker to the edge is how that lie usually gets written.
     */
    val todayMarker: Long? get() = today.takeIf { it in rangeStart..forecastEnd }
}

/**
 * Trends. Was `ProgressViewModel`.
 *
 * It gained two things in the rename. The **macro bars**, which fold the day's
 * log into carbs/protein/fat so the chart can stack them instead of running
 * four separate sparklines; and the **nutrient heatmap**, which is the only
 * genuinely new analysis in the plan and the one that justifies tracking thirty
 * micronutrients at all — a single day's B12 is noise, a month of it is a
 * finding.
 *
 * Both are folded from [FoodRepository.observeLogForRange], which already
 * existed: the whole range comes back as rows, and a day's [Nutrients] is the
 * sum of its rows' [nutrients]. No new query, no new table.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TrendsViewModel(
    private val repository: FoodRepository,
    private val profileStore: ProfileStore,
) : ViewModel() {

    private val selectedRange = MutableStateFlow(TrendsRange.Week)

    /** Whole periods back from the live window. 0 is "ending today". */
    private val periodsBack = MutableStateFlow(0)

    /**
     * The floor for [stepBack], kept hot alongside the state so the guard does
     * not have to wait on a query at the moment of the tap.
     */
    private val firstLoggedDay: StateFlow<Long?> = repository.observeFirstLoggedDay()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /**
     * Changing the range returns to the live window.
     *
     * Keeping the count would mean "three back" silently becoming three *years*
     * back on the way from 7d to 1y. Keeping the dates instead would land you
     * on a window with no relationship to the one you asked for. Neither is
     * what anyone means by tapping `1Y`, which is "show me the last year".
     */
    fun setRange(range: TrendsRange) {
        selectedRange.value = range
        periodsBack.value = 0
    }

    /** Back one whole period, as far as the oldest logged day. */
    fun stepBack() {
        val next = periodsBack.value + 1
        val today = DateUtil.todayEpochDay()
        if (canStepBack(windowStart(selectedRange.value, periodsBack.value, today), firstLoggedDay.value)) {
            periodsBack.value = next
        }
    }

    /** Forward one period, never past the live one. */
    fun stepForward() {
        periodsBack.value = (periodsBack.value - 1).coerceAtLeast(0)
    }

    /** The weight card's history is editable in place, so it needs this one write. */
    fun deleteWeight(id: Long) {
        viewModelScope.launch { repository.deleteWeight(id) }
    }

    val state: StateFlow<TrendsUiState> = combine(selectedRange, periodsBack, ::Pair)
        .flatMapLatest { (range, back) ->
            val today = DateUtil.todayEpochDay()
            val start = windowStart(range, back, today)
            val end = start + range.days - 1
            combine(
                repository.observeLogForRange(start, end),
                repository.observeWeightsForRange(start, end),
                repository.observeWaterTotalsForRange(start, end),
                profileStore.profile,
                firstLoggedDay,
            ) { logs, weights, water, profile, firstLogged ->
                buildState(range, back, start, end, today, logs, weights, water, profile, firstLogged)
            }
        }
        // A year of rows is priced and folded per emission; keep it off the
        // main thread.
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TrendsUiState())

    private fun buildState(
        range: TrendsRange,
        back: Int,
        start: Long,
        end: Long,
        today: Long,
        logs: List<FoodLogWithFood>,
        weights: List<WeightLogEntity>,
        water: List<DailyWaterTotal>,
        profile: UserProfile,
        firstLogged: Long?,
    ): TrendsUiState {
        val days = (start..end).toList()
        // For a week the weekday reads best; longer windows need a date, or
        // repeated weekday names collapse into each other.
        val labelFor: (Long) -> String =
            if (range == TrendsRange.Week) DateUtil::shortDay else DateUtil::shortDate
        val goals = GoalCalculator.goalsFor(profile)

        // Price every row once.
        //
        // `nutrients()` rebuilds a fifty-field record from the food's per-100g
        // table and the row's own oil and style, and this screen folds the same
        // rows two ways — by day for the charts, by food for the tally. Doing
        // it here means a year's worth of rows is priced once per emission
        // rather than twice.
        val priced: List<Pair<FoodLogWithFood, Nutrients>> = logs.map { it to it.nutrients() }

        // One fold, four cards. Summing a day's rows into a single [Nutrients]
        // once is what lets the calorie line, the macro stack and the heatmap
        // all come off the same pass instead of three.
        val byDay: Map<Long, Nutrients> = priced
            .groupBy { (row, _) -> row.log.dateEpochDay }
            .mapValues { (_, rows) -> rows.fold(Nutrients.Zero) { acc, (_, n) -> acc + n } }

        val loggedDays = days.count { (byDay[it]?.calories ?: 0.0) > 0.0 }
        val windowCalories = days.sumOf { byDay[it]?.calories ?: 0.0 }

        // The days the averages are taken over: the window, less today while
        // it is still being eaten (see [averagingDays]).
        val avgDays = averagingDays(days, today, live = back == 0) { (byDay[it]?.calories ?: 0.0) > 0.0 }
        val avgLogged = avgDays.filter { (byDay[it]?.calories ?: 0.0) > 0.0 }
        val avgCalories = avgLogged.sumOf { byDay[it]?.calories ?: 0.0 }

        // ---- Calories --------------------------------------------------
        val calories = days.map { LinePoint(labelFor(it), byDay[it]?.calories ?: 0.0) }
        val calorieAvg = if (avgLogged.isNotEmpty()) (avgCalories / avgLogged.size).roundToInt() else 0

        // ---- What you actually ate ---------------------------------------
        val tallies = tallyFoods(priced)

        // ---- Macros ----------------------------------------------------
        val macroBars = bucketMacros(days, byDay, labelFor, bucketSizeFor(range))
        val proteinField = AllNutrientFields.first { it.key == "protein" }
        val proteinMetDays = days.count { day ->
            val n = byDay[day] ?: return@count false
            n.calories > 0.0 && proteinField.statusFor(n.protein, goals.protein).onTrack
        }

        // ---- Nutrient consistency --------------------------------------
        val heatmapDays = days.takeLast(HEATMAP_MAX_COLUMNS)
        val heatmap = buildHeatmap(heatmapDays, byDay, goals)

        // ---- Weight ----------------------------------------------------
        // Weight is logged sparsely, not daily — plot the weigh-ins themselves
        // so the line is measurements rather than zero-filled gaps.
        val weightSorted = weights.sortedBy { it.dateEpochDay }
        val weightPts = weightSorted.map { LinePoint(labelFor(it.dateEpochDay), it.weightKg) }
        val weightChange = if (weightSorted.size >= 2) {
            weightSorted.last().weightKg - weightSorted.first().weightKg
        } else null

        // ---- Water -----------------------------------------------------
        val waterByDay = water.associate { it.dateEpochDay to it.totalMl }
        val waterPts = days.map { LinePoint(labelFor(it), (waterByDay[it] ?: 0).toDouble()) }
        val waterAvgMl = waterAverage(averagingDays(days, today, live = back == 0) { (waterByDay[it] ?: 0) > 0 }, waterByDay)
        // The 7-day card draws bars, so it needs the last seven days whatever
        // the selected range is — see TrendsScreen's water card.
        val waterBars = days.takeLast(7).map {
            DailyValue(DateUtil.shortDay(it), (waterByDay[it] ?: 0).toDouble())
        }

        // ---- Plan vs actual ----------------------------------------------
        // The plan exists from the first day of onboarding, so these cards
        // never wait for data: they draw the plan and add the days you log.
        // Only the live window has anything ahead of it. An older one stops at
        // its own last day: running its axis to today + a week would draw a
        // month of blank forecast onto a window that has already happened.
        val forecastEnd = if (back == 0) today + maxOf(7L, range.days / 3L) else end
        val signedRate = when (profile.goal) {
            Goal.Lose -> -profile.weightChangeRate.kgPerWeek
            Goal.Gain -> profile.weightChangeRate.kgPerWeek
            Goal.Maintain -> 0.0
        }
        val anchor = weightSorted.firstOrNull()?.let { it.dateEpochDay to it.weightKg }
            ?: (end to profile.weightKg)
        val goalKg = profile.goalWeightKg ?: profile.weightKg.takeIf { profile.goal == Goal.Maintain }
        val weightPlan = planWeightPath(anchor.first, anchor.second, signedRate, goalKg, start, forecastEnd)
        val pace = if (avgLogged.isNotEmpty()) {
            paceKgPerWeek(avgCalories / avgLogged.size, GoalCalculator.tdee(profile))
        } else null

        // ---- Meal timing -------------------------------------------------
        val zone = DateUtil.zoneId()
        val timing = logs.groupBy { it.log.dateEpochDay }.toSortedMap().map { (day, rows) ->
            day to rows.map { MealTiming.eatingMinute(MealTiming.timeOf(it.log.loggedAtMillis, zone)) }.sorted()
        }

        return TrendsUiState(
            timing = timing,
            periodsBack = back,
            windowEnd = end,
            canStepBack = canStepBack(start, firstLogged),
            rangeStart = start,
            today = today,
            forecastEnd = forecastEnd,
            calorieSeries = days.mapNotNull { d -> byDay[d]?.calories?.takeIf { it > 0.0 }?.let { d to it } },
            weightSeries = weightSorted.map { it.dateEpochDay to it.weightKg },
            weightPlan = weightPlan,
            goalReachDay = goalReachDay(anchor.first, anchor.second, signedRate, goalKg),
            planRateKgPerWeek = signedRate,
            paceKgPerWeek = pace,
            range = range,
            calories = calories,
            calorieAvg = calorieAvg,
            calorieGoal = goals.calories,
            macroBars = macroBars,
            macroAvgCarbs = averageOverLogged(avgLogged, byDay) { it.carbs },
            macroAvgProtein = averageOverLogged(avgLogged, byDay) { it.protein },
            macroAvgFat = averageOverLogged(avgLogged, byDay) { it.fat },
            proteinMetDays = proteinMetDays,
            loggedDays = loggedDays,
            topFoods = tallies.take(TOP_FOODS_KEPT),
            distinctFoods = tallies.size,
            windowCalories = windowCalories,
            heatmap = heatmap,
            heatmapDays = heatmapDays.size,
            heatmapLoggedDays = heatmapDays.count { (byDay[it]?.calories ?: 0.0) > 0.0 },
            heatmapFirstLabel = heatmapDays.firstOrNull()?.let(DateUtil::shortDate).orEmpty(),
            heatmapLastLabel = heatmapDays.lastOrNull()?.let(DateUtil::shortDate).orEmpty(),
            weight = weightPts,
            weightEntries = weightSorted.reversed(),
            weightChange = weightChange,
            latestWeightKg = weightSorted.lastOrNull()?.weightKg,
            goalWeightKg = profile.goalWeightKg,
            water = waterPts,
            waterBars = waterBars,
            waterAvgMl = waterAvgMl,
            waterGoalMl = goals.waterMl,
        )
    }

    private companion object {
        /**
         * The widest the heatmap is allowed to get.
         *
         * A cell has to stay a finger wide enough to tap and a hairline apart
         * from its neighbour; past about thirty columns on a 412dp screen it is
         * neither, and the grid stops saying anything. Longer ranges therefore
         * show the most recent thirty days and the card says so — a heatmap
         * that quietly meant "last month" while the control said "1y" would be
         * worse than one that admits its window.
         */
        const val HEATMAP_MAX_COLUMNS = 30

        /**
         * How many foods the state carries.
         *
         * A year of eating can run to hundreds of distinct foods, and the
         * section lives in one lazy item, so every row it holds composes at
         * once whether or not it is expanded. Twenty is far past the point
         * where the ranking still says anything — the tail is a list of
         * things eaten once — and the card states the true count beside it
         * rather than quietly implying twenty is all there was.
         */
        const val TOP_FOODS_KEPT = 20

        /** Keep the macro chart under this many bars, whatever the range. */
        const val MACRO_MAX_BARS = 30

        /**
         * Days per column of the macro chart.
         *
         * 7d and 30d are a bar per day. 90d and 1y are not: ninety bars on a
         * 348dp card is under 4dp each, which is a texture, not a chart. Those
         * ranges average into buckets instead, so a bar stays wide enough to
         * read and the stack still shows the *composition* of a typical day —
         * which is the only thing the macros card is for.
         */
        fun bucketSizeFor(range: TrendsRange): Int =
            ((range.days + MACRO_MAX_BARS - 1) / MACRO_MAX_BARS).coerceAtLeast(1)

        /**
         * Every nutrient but calories, scored day by day and sorted worst-first.
         *
         * Calories are left out because they have their own card above, and a
         * row that duplicates it would push a real finding below the fold.
         *
         * A day with nothing logged scores [NutrientStatus.Unmet], which draws
         * in the same `outlineVariant` an empty cell would — so a gap in the
         * log *looks* like a gap. It is excluded from [NutrientTrendRow.missedDays]
         * all the same: a day you did not log is missing data, not a missed
         * nutrient, and counting it would accuse you of a shortfall on a day
         * the app knows nothing about.
         */
        fun buildHeatmap(
            days: List<Long>,
            byDay: Map<Long, Nutrients>,
            goals: NutrientGoals,
        ): List<NutrientTrendRow> = AllNutrientFields
            // Untargeted fields have no status to plot and no miss to count, so
            // a row for one would be 30 identical cells above a hard-coded zero.
            .filter { it.key != "calories" && it.scored }
            .map { field ->
                val goal = field.goal(goals)
                var missed = 0
                val statuses = days.map { day ->
                    val n = byDay[day]
                    val status = field.statusFor(n?.let(field.read) ?: 0.0, goal)
                    val logged = (n?.calories ?: 0.0) > 0.0
                    if (logged && !status.onTrack) missed++
                    status
                }
                NutrientTrendRow(field, statuses, missed)
            }
            // Worst-first: the point of the card is the nutrient you are
            // chronically short of, and it should never need scrolling to.
            .sortedByDescending { it.missedDays }
    }
}

/**
 * Every food in the window, heaviest first.
 *
 * **By calories, not by how often.** That is the whole thesis of the section:
 * the cards above it say a day averaged 2 300 kcal, and this one answers what
 * those calories were. Ranked by frequency the answer is the coffee — eaten
 * nine times, carrying 2% of the week — and the one dish that is a fifth of
 * it sits below the fold. The count still earns a place on the row, as the
 * detail line, because "once" and "eleven times" are different findings about
 * the same 600 kcal.
 *
 * Grouped on the food's id rather than its name, so two foods that happen to
 * share a name stay two foods.
 */
internal fun tallyFoods(priced: List<Pair<FoodLogWithFood, Nutrients>>): List<FoodTally> = priced
    .groupBy { (row, _) -> row.food.id }
    .map { (id, rows) ->
        FoodTally(
            id = id,
            name = rows.first().first.food.name,
            times = rows.size,
            calories = rows.sumOf { (_, n) -> n.calories },
        )
    }
    .sortedByDescending { it.calories }

/**
 * The first day of the window [back] whole periods before the one ending today.
 *
 * Periods are rolling, not calendar: one step back from a 7d window ending
 * Monday is the seven days ending the Monday before, not "last calendar week".
 * That is what the control promises — it reads `7D`, not `Week` — and it is
 * the only reading under which stepping back and forward lands you where you
 * started whatever day of the week it is.
 */
internal fun windowStart(range: TrendsRange, back: Int, today: Long): Long =
    today - back.toLong() * range.days - range.days + 1

/**
 * Whether there is logged history before the window.
 *
 * The floor is the oldest logged day rather than, say, the account's start
 * date: those are the days with something to show. A window that already
 * reaches past it has nothing further back to find, and the arrow greys out
 * instead of walking into years of empty charts.
 */
internal fun canStepBack(windowStart: Long, firstLoggedDay: Long?): Boolean =
    firstLoggedDay != null && windowStart > firstLoggedDay

/** MealTiming.LATE_FROM as an eating-day minute. */
private val LATE_MINUTE = MealTiming.eatingMinute(MealTiming.LATE_FROM)

/**
 * Macro bars, one per [bucketSize] days, each the average of the bucket's
 * logged days.
 *
 * Over logged days, not every day: a bucket with two logged days out of
 * twelve used to be drawn at a sixth of its height, so a week off read as a
 * week of eating almost nothing. A bucket with nothing logged is empty.
 */
internal fun bucketMacros(
    days: List<Long>,
    byDay: Map<Long, Nutrients>,
    labelFor: (Long) -> String,
    bucketSize: Int,
): List<MacroBar> = days.chunked(bucketSize).map { bucket ->
    val logged = bucket.filter { (byDay[it]?.calories ?: 0.0) > 0.0 }
    MacroBar(
        label = labelFor(bucket.last()),
        carbs = averageOverLogged(logged, byDay) { it.carbs },
        protein = averageOverLogged(logged, byDay) { it.protein },
        fat = averageOverLogged(logged, byDay) { it.fat },
    )
}

/** The mean of [pick] over [logged] days; zero when there are none. */
internal fun averageOverLogged(logged: List<Long>, byDay: Map<Long, Nutrients>, pick: (Nutrients) -> Double): Double =
    if (logged.isEmpty()) 0.0 else logged.sumOf { byDay[it]?.let(pick) ?: 0.0 } / logged.size

/**
 * The days an average is taken over.
 *
 * In the live window (the one ending today) today is left out: it is half
 * eaten, and averaging lunch in with whole days dragged every figure down
 * until bedtime. Unless today is the only day with data, so a first day's
 * averages are today's rather than zero.
 */
internal fun averagingDays(days: List<Long>, today: Long, live: Boolean, hasData: (Long) -> Boolean): List<Long> {
    if (!live || today !in days) return days
    val past = days.filter { it != today }
    return if (past.any(hasData)) past else days
}

/** Average water over the days that have any logged; zero when none do. */
internal fun waterAverage(days: List<Long>, waterByDay: Map<Long, Int>): Int {
    val withWater = days.mapNotNull { waterByDay[it]?.takeIf { ml -> ml > 0 } }
    return if (withWater.isEmpty()) 0 else (withWater.sum().toDouble() / withWater.size).roundToInt()
}
