package com.example.foodtracker.ui.screens.addfood

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.foodtracker.data.AiModel
import com.example.foodtracker.data.AiNutrition
import com.example.foodtracker.data.AiProvider
import com.example.foodtracker.data.BarcodeProduct
import com.example.foodtracker.data.BarcodeSource
import com.example.foodtracker.data.FoodCategory
import com.example.foodtracker.data.FoodRepository
import com.example.foodtracker.data.NutritionBasis
import com.example.foodtracker.data.AllNutrientFields
import com.example.foodtracker.data.Nutrients
import com.example.foodtracker.data.ProfileStore
import com.example.foodtracker.data.ScannedProduct
import com.example.foodtracker.data.ServingVariant
import com.example.foodtracker.data.db.FoodEntity
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

data class AddFoodFormState(
    val name: String = "",
    val brand: String = "",
    val barcode: String? = null,
    val category: FoodCategory = FoodCategory.Custom,
    val servingGrams: String = "100",
    val servingLabel: String = autoServingLabel("100")!!,
    /**
     * The label is still the generated "1 serving (X g)", so it follows the
     * grams. Turned off as soon as the label is typed over (or an AI result
     * names the serving), and never touched again after that.
     */
    val servingLabelIsAuto: Boolean = true,
    /**
     * Named sizes for this food, when it has them — from the AI autofill or
     * carried over from a scanned product. Empty is the common case and lets
     * [FoodEntity.fromNutrientsPer100g] build its usual defaults on save.
     */
    val servingVariants: List<ServingVariant> = emptyList(),
    /** Which basis the user is entering values in; we scale to per-100g on save. */
    val basis: NutritionBasis = NutritionBasis.Per100g,
    val calories: String = "",
    val carbs: String = "",
    val sugar: String = "",
    val freeSugar: String = "",
    val fiber: String = "",
    val protein: String = "",
    val fat: String = "",
    val saturatedFat: String = "",
    val omega3: String = "",
    val sodium: String = "",
    val cholesterol: String = "",
    val calcium: String = "",
    val iron: String = "",
    val magnesium: String = "",
    val potassium: String = "",
    val zinc: String = "",
    val phosphorus: String = "",
    val selenium: String = "",
    val copper: String = "",
    val manganese: String = "",
    val choline: String = "",
    val vitaminA: String = "",
    val vitaminC: String = "",
    val vitaminD: String = "",
    val vitaminE: String = "",
    val vitaminK: String = "",
    val vitaminB12: String = "",
    val folate: String = "",
    val vitaminB1: String = "",
    val vitaminB2: String = "",
    val vitaminB3: String = "",
    val vitaminB6: String = "",
    // Optional detail. Blank is the normal state: most foods have no
    // published breakdown, and a blank saves as 0, which reads as unknown.
    val solubleFiber: String = "",
    val insolubleFiber: String = "",
    val essentialAminoAcids: String = "",
    val leucine: String = "",
    /**
     * This form was opened by the scanner, not by "Add custom food".
     *
     * Only a scan earns the completion prompt and the fill-blanks-only AI
     * pass. Deliberately *not* `barcode != null`: a barcode can be typed into
     * a hand-built food, and that food's blank fields are blank because the
     * user has not filled them in yet, not because a packet failed to list
     * them.
     */
    val fromScan: Boolean = false,
    /** The scan's source, for the provenance line. Null unless [fromScan]. */
    val scanSource: BarcodeSource? = null,
    /** The completion prompt is on screen, waiting for Fill or Skip. */
    val offerAiCompletion: Boolean = false,
    val saved: Boolean = false,
    /** A save is in flight: a second tap must not insert the food twice. */
    val saving: Boolean = false,
    /** Whether the "Ask AI" affordance is available (global setting is on). */
    val aiEnabled: Boolean = false,
    /** Current stage of the two-pass AI autofill (Idle when not running). */
    val aiStep: AiStep = AiStep.Idle,
    /** Whether this run includes the verify pass (skipped for premium models). */
    val aiVerifies: Boolean = true,
    val aiError: String? = null,
    /**
     * The provider and model this screen would use, mirrored out of settings so
     * the model can be read — and changed — without leaving the form. The
     * provider is shown but not switchable here: a provider needs its own API
     * key, so changing it mid-lookup would just fail differently.
     */
    val aiProvider: AiProvider = AiProvider.Gemini,
    val aiModel: AiModel = AiProvider.Gemini.defaultModel,
    /**
     * When the current lookup started, for the elapsed reading in the progress
     * dialog. Zero while idle. Wall clock, not uptime: it is only ever
     * subtracted from another wall-clock reading taken seconds later.
     */
    val aiStartedAt: Long = 0L,
)

/** Stages of the AI autofill, surfaced as an animated progress dialog. */
enum class AiStep { Idle, Fetching, Verifying, Done }

class AddFoodViewModel(
    private val repository: FoodRepository,
    private val profileStore: ProfileStore,
) : ViewModel() {

    private val _state = MutableStateFlow(AddFoodFormState())
    val state: StateFlow<AddFoodFormState> = _state.asStateFlow()

    /** The running lookup, so [cancelAi] can stop one that is taking too long. */
    private var aiJob: Job? = null

    init {
        viewModelScope.launch {
            combine(
                profileStore.aiEnabled,
                profileStore.aiProvider,
                profileStore.aiModelId,
            ) { enabled, provider, modelId ->
                Triple(enabled, provider, provider.modelFromId(modelId))
            }.collect { (enabled, provider, model) ->
                _state.update {
                    it.copy(aiEnabled = enabled, aiProvider = provider, aiModel = model)
                }
            }
        }
    }

    /**
     * Switch the model the next lookup uses.
     *
     * Written straight through to settings rather than held as a form-local
     * override: a model picked here because the cheap one is rate-limited is a
     * model the user wants next time too, and two sources of truth for one
     * setting is how the add-food screen and the settings sheet end up
     * disagreeing about which model is selected.
     */
    fun setAiModel(model: AiModel) {
        viewModelScope.launch { profileStore.setAiModel(model.id) }
    }

    /**
     * Abandon a lookup in flight.
     *
     * The dialog used to be uncancelable, which assumed the request always
     * ends. It does end — but three attempts against a provider that is
     * shedding load is up to three minutes of a modal the user cannot leave,
     * and the fix for that case is to pick another model, which they cannot
     * reach while it is up. Anything the first pass already filled in stays:
     * it is in the form, not in the job.
     */
    fun cancelAi() {
        aiJob?.cancel()
        aiJob = null
        _state.update { it.copy(aiStep = AiStep.Idle, aiStartedAt = 0L, aiError = null) }
    }

    fun update(transform: (AddFoodFormState) -> AddFoodFormState) {
        _state.update { old -> followServingLabel(old, transform(old)) }
    }

    /**
     * Two-pass AI autofill for the food the user named:
     *  1. Fetch — an AI proposes a typical serving + per-serving nutrition, which
     *     is prefilled into the form immediately.
     *  2. Verify — a second AI pass fact-checks and corrects those values; if it
     *     succeeds the form is updated with the verified numbers, otherwise the
     *     prefilled values are kept.
     * Progress is surfaced via [AddFoodFormState.aiStep]. The form stays fully
     * editable throughout. No-op unless the user typed a name / AI is enabled.
     */
    fun autofillFromAi(instructions: String = "", fillBlanksOnly: Boolean = false) {
        val name = _state.value.name.trim()
        val brand = _state.value.brand.trim()
        if (name.isBlank() || _state.value.aiStep != AiStep.Idle) return
        _state.update {
            it.copy(
                aiStep = AiStep.Fetching,
                aiError = null,
                aiStartedAt = System.currentTimeMillis(),
            )
        }
        aiJob = viewModelScope.launch {
            try {
                runAutofill(name, brand, instructions, fillBlanksOnly)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // Anything unexpected ends the lookup with a message instead of
                // taking the screen down with it.
                android.util.Log.w("AddFoodViewModel", "AI autofill failed", e)
                _state.update {
                    it.copy(
                        aiStep = AiStep.Idle,
                        aiStartedAt = 0L,
                        aiError = "Couldn't fetch nutrition. Check your key and connection, then try again.",
                    )
                }
                aiJob = null
            }
        }
    }

    private suspend fun runAutofill(
        name: String,
        brand: String,
        instructions: String,
        fillBlanksOnly: Boolean,
    ) {
        run {
            val provider = profileStore.aiProvider.first()
            val key = profileStore.aiApiKey.first()
            val aiModel = provider.modelFromId(profileStore.aiModelId.first())
            val model = aiModel.id
            // Premium models are strong enough on the first pass — skip the
            // extra verify call to save cost/latency.
            val verifies = !aiModel.premium
            if (key.isNullOrBlank()) {
                _state.update {
                    it.copy(
                        aiStep = AiStep.Idle,
                        aiStartedAt = 0L,
                        aiError = "Add your ${provider.displayName} API key in Settings first.",
                    )
                }
                return
            }
            _state.update { it.copy(aiVerifies = verifies) }

            val first = repository.fetchAiNutrition(name, brand, instructions, provider, model, key)
            if (first == null) {
                _state.update {
                    it.copy(
                        aiStep = AiStep.Idle,
                        aiStartedAt = 0L,
                        aiError = repository.lastAiError()
                            ?: "Couldn't fetch nutrition. Check your key and connection, then try again.",
                    )
                }
                return
            }
            // Prefill immediately, then run the verification pass unless skipped.
            applyResult(first, fillBlanksOnly)

            if (verifies) {
                // What the first pass wrote, so the verify result only replaces
                // fields still holding it: the form stays editable while
                // "Verifying…" runs, and an edit made then is the user's.
                val firstPass = _state.value
                _state.update { it.copy(aiStep = AiStep.Verifying) }
                val verified =
                    repository.verifyAiNutrition(name, brand, first, instructions, provider, model, key)
                if (verified != null) {
                    _state.update { current ->
                        val corrected =
                            if (fillBlanksOnly) firstPass.fillBlanksFrom(firstPass.withResult(verified))
                            else firstPass.withResult(verified)
                        mergeVerified(current, firstPass, corrected)
                    }
                }
            }

            // Brief "done" beat so the success animation reads before dismissing.
            _state.update { it.copy(aiStep = AiStep.Done) }
            delay(900)
            _state.update { it.copy(aiStep = AiStep.Idle, aiStartedAt = 0L) }
            aiJob = null
        }
    }

    /** Write an AI result into the form on the per-serving basis. */
    private fun applyResult(result: AiNutrition, fillBlanksOnly: Boolean = false) {
        _state.update {
            if (fillBlanksOnly) it.fillBlanksFrom(it.withResult(result)) else it.withResult(result)
        }
    }

    /** Pre-fill just the barcode field — the rest of the form starts blank for manual entry. */
    fun seedBarcode(barcode: String) {
        _state.update { it.copy(barcode = barcode, category = FoodCategory.Packaged) }
    }

    /**
     * Pre-fill the form from a resolved scan, then decide whether to offer the
     * AI the gaps.
     *
     * The packet's own numbers go in as the user will save them, on the basis
     * the source reports them in — this is the one screen in the app where the
     * figures and the basis are both visible and both editable, which is the
     * whole reason scans come here now instead of straight to the diary.
     *
     * No-op once the form holds anything: this runs from a `LaunchedEffect`,
     * and a rotation must not wipe what the user has typed since.
     */
    fun seedFromScan(scan: ScannedProduct) {
        if (_state.value.name.isNotBlank()) return
        val seeded = when {
            scan.product != null -> _state.value.withScannedProduct(scan.product, scan.basis)
            scan.cached != null -> _state.value.withCachedFood(scan.cached)
            else -> return
        }
        _state.value = seeded.copy(
            fromScan = true,
            scanSource = scan.source,
            // Asked, never assumed: an AI guess at a branded packet's
            // micronutrients is a guess, and it is about to be saved next to
            // numbers read off the label, where the two become
            // indistinguishable. The user opts in each time.
            offerAiCompletion = seeded.aiEnabled && seeded.hasMissingNutrients,
        )
    }

    /** Dismiss the completion prompt without running it. */
    fun declineAiCompletion() {
        _state.update { it.copy(offerAiCompletion = false) }
    }

    /**
     * Fill only the fields the packet left blank, keeping every value that came
     * off the label.
     *
     * **The label wins, always.** Calories, protein, carbs, fat, sugar and
     * sodium are printed on the pack by law; an AI's recollection of a branded
     * product is not in the same class of evidence, and overwriting the first
     * with the second would be a downgrade the user never asked for. So this
     * runs the ordinary lookup and then keeps only what lands in a gap.
     *
     * The known values ride along as context so the result is consistent with
     * them rather than describing some other biscuit — and so the model answers
     * on *this* form's basis. The AI's own serving size and basis are
     * discarded for the same reason: its micronutrients have to be comparable
     * with macros that are already sitting on the form, and a second serving
     * size in the middle of that is how a sheet ends up mixing two scales.
     */
    fun completeMissingFromAi() {
        val s = _state.value
        if (!s.fromScan || s.aiStep != AiStep.Idle) return
        _state.update { it.copy(offerAiCompletion = false) }
        autofillFromAi(instructions = s.knownValuesPrompt(), fillBlanksOnly = true)
    }

    fun save() {
        val s = _state.value
        if (s.name.isBlank() || s.saving || s.saved) return
        _state.update { it.copy(saving = true) }
        val servingGrams = s.servingGrams.toDoubleOrNull()?.takeIf { it > 0 } ?: 100.0
        val servingLabel = s.servingLabel.ifBlank { "1 serving (${servingGrams.toInt()} g)" }
        val entered = s.enteredNutrients()
        // Storage is always per-100g — scale up when the user typed in per-serving.
        val per100g = when (s.basis) {
            NutritionBasis.Per100g -> entered
            NutritionBasis.PerServing -> entered * (100.0 / servingGrams)
        }
        viewModelScope.launch {
            try {
                saveFood(s, servingGrams, servingLabel, per100g)
                _state.update { it.copy(saved = true) }
            } finally {
                _state.update { it.copy(saving = false) }
            }
        }
    }

    private suspend fun saveFood(s: AddFoodFormState, servingGrams: Double, servingLabel: String, per100g: Nutrients) {
        run {
            repository.saveCustomFood(
                FoodEntity.fromNutrientsPer100g(
                    name = s.name.trim(),
                    brand = s.brand.trim().takeIf { it.isNotBlank() },
                    barcode = s.barcode?.takeIf { it.isNotBlank() },
                    category = s.category.name,
                    isCustom = true,
                    servingGrams = servingGrams,
                    servingLabel = servingLabel,
                    // Re-sanitized against the serving the user may have edited
                    // since the AI filled it in; [] falls back to the defaults.
                    servingVariants = ServingVariant.sanitize(
                        s.servingVariants,
                        servingGrams,
                        servingLabel,
                    ),
                    n = per100g,
                )
            )
        }
    }
}

/** The form with an AI result written in, on the per-serving basis. */
internal fun AddFoodFormState.withResult(result: AiNutrition): AddFoodFormState {
    val n = result.nutrients
    return copy(
        aiError = null,
        // AI returns a typical serving + per-serving values; set the
        // serving and enter values on the PerServing basis so the save
        // path scales them to per-100 g for storage.
        category = result.category,
        servingGrams = result.servingGrams.formatGrams(),
        servingLabel = result.servingLabel,
        servingLabelIsAuto = false,
        servingVariants = result.servingVariants,
        basis = NutritionBasis.PerServing,
        calories = n.calories.formatField(),
        carbs = n.carbs.formatField(),
        sugar = n.sugar.formatField(),
        freeSugar = n.freeSugar.formatField(),
        fiber = n.fiber.formatField(),
        protein = n.protein.formatField(),
        fat = n.fat.formatField(),
        saturatedFat = n.saturatedFat.formatField(),
        omega3 = n.omega3.formatField(),
        sodium = n.sodium.formatField(),
        cholesterol = n.cholesterol.formatField(),
        calcium = n.calcium.formatField(),
        iron = n.iron.formatField(),
        magnesium = n.magnesium.formatField(),
        potassium = n.potassium.formatField(),
        zinc = n.zinc.formatField(),
        phosphorus = n.phosphorus.formatField(),
        selenium = n.selenium.formatField(),
        copper = n.copper.formatField(),
        manganese = n.manganese.formatField(),
        choline = n.choline.formatField(),
        vitaminA = n.vitaminA.formatField(),
        vitaminC = n.vitaminC.formatField(),
        vitaminD = n.vitaminD.formatField(),
        vitaminE = n.vitaminE.formatField(),
        vitaminK = n.vitaminK.formatField(),
        vitaminB12 = n.vitaminB12.formatField(),
        folate = n.folate.formatField(),
        vitaminB1 = n.vitaminB1.formatField(),
        vitaminB2 = n.vitaminB2.formatField(),
        vitaminB3 = n.vitaminB3.formatField(),
        vitaminB6 = n.vitaminB6.formatField(),
        solubleFiber = n.solubleFiber.formatField(),
        insolubleFiber = n.insolubleFiber.formatField(),
        essentialAminoAcids = n.essentialAminoAcids.formatField(),
        leucine = n.leucine.formatField(),
    )
}

/**
 * The verify pass's values, but only where the form still shows the first
 * pass's: [current] is the form now, [firstPass] what the first pass left,
 * [verified] what the verify pass would make of [firstPass]. A switched
 * basis means every number was re-entered, so nothing is replaced.
 */
internal fun mergeVerified(
    current: AddFoodFormState,
    firstPass: AddFoodFormState,
    verified: AddFoodFormState,
): AddFoodFormState {
    if (current.basis != firstPass.basis) return current
    fun <T> pick(cur: T, first: T, new: T): T = if (cur == first) new else cur
    return current.copy(
        category = pick(current.category, firstPass.category, verified.category),
        servingGrams = pick(current.servingGrams, firstPass.servingGrams, verified.servingGrams),
        servingLabel = pick(current.servingLabel, firstPass.servingLabel, verified.servingLabel),
        servingVariants = pick(current.servingVariants, firstPass.servingVariants, verified.servingVariants),
        calories = pick(current.calories, firstPass.calories, verified.calories),
        carbs = pick(current.carbs, firstPass.carbs, verified.carbs),
        sugar = pick(current.sugar, firstPass.sugar, verified.sugar),
        freeSugar = pick(current.freeSugar, firstPass.freeSugar, verified.freeSugar),
        fiber = pick(current.fiber, firstPass.fiber, verified.fiber),
        protein = pick(current.protein, firstPass.protein, verified.protein),
        fat = pick(current.fat, firstPass.fat, verified.fat),
        saturatedFat = pick(current.saturatedFat, firstPass.saturatedFat, verified.saturatedFat),
        omega3 = pick(current.omega3, firstPass.omega3, verified.omega3),
        sodium = pick(current.sodium, firstPass.sodium, verified.sodium),
        cholesterol = pick(current.cholesterol, firstPass.cholesterol, verified.cholesterol),
        calcium = pick(current.calcium, firstPass.calcium, verified.calcium),
        iron = pick(current.iron, firstPass.iron, verified.iron),
        magnesium = pick(current.magnesium, firstPass.magnesium, verified.magnesium),
        potassium = pick(current.potassium, firstPass.potassium, verified.potassium),
        zinc = pick(current.zinc, firstPass.zinc, verified.zinc),
        phosphorus = pick(current.phosphorus, firstPass.phosphorus, verified.phosphorus),
        selenium = pick(current.selenium, firstPass.selenium, verified.selenium),
        copper = pick(current.copper, firstPass.copper, verified.copper),
        manganese = pick(current.manganese, firstPass.manganese, verified.manganese),
        choline = pick(current.choline, firstPass.choline, verified.choline),
        vitaminA = pick(current.vitaminA, firstPass.vitaminA, verified.vitaminA),
        vitaminC = pick(current.vitaminC, firstPass.vitaminC, verified.vitaminC),
        vitaminD = pick(current.vitaminD, firstPass.vitaminD, verified.vitaminD),
        vitaminE = pick(current.vitaminE, firstPass.vitaminE, verified.vitaminE),
        vitaminK = pick(current.vitaminK, firstPass.vitaminK, verified.vitaminK),
        vitaminB12 = pick(current.vitaminB12, firstPass.vitaminB12, verified.vitaminB12),
        folate = pick(current.folate, firstPass.folate, verified.folate),
        vitaminB1 = pick(current.vitaminB1, firstPass.vitaminB1, verified.vitaminB1),
        vitaminB2 = pick(current.vitaminB2, firstPass.vitaminB2, verified.vitaminB2),
        vitaminB3 = pick(current.vitaminB3, firstPass.vitaminB3, verified.vitaminB3),
        vitaminB6 = pick(current.vitaminB6, firstPass.vitaminB6, verified.vitaminB6),
        solubleFiber = pick(current.solubleFiber, firstPass.solubleFiber, verified.solubleFiber),
        insolubleFiber = pick(current.insolubleFiber, firstPass.insolubleFiber, verified.insolubleFiber),
        essentialAminoAcids = pick(current.essentialAminoAcids, firstPass.essentialAminoAcids, verified.essentialAminoAcids),
        leucine = pick(current.leucine, firstPass.leucine, verified.leucine),
    )
}

/** "1 serving (30 g)" for grams text "30"; null while the grams don't parse. */
internal fun autoServingLabel(gramsText: String): String? =
    gramsText.toDoubleOrNull()?.takeIf { it > 0 }?.let { "1 serving (${it.formatGrams()} g)" }

/**
 * Keep an auto-generated serving label in step with the grams.
 *
 * The label used to be set once to "1 serving (100 g)" and then left, so
 * changing the grams to 30 saved a food whose serving said 100 g. A label the
 * user typed is theirs and is never rewritten.
 */
internal fun followServingLabel(old: AddFoodFormState, new: AddFoodFormState): AddFoodFormState {
    if (new.servingLabel != old.servingLabel) {
        // Typed over: still auto only if what's there now is the auto text.
        return new.copy(servingLabelIsAuto = new.servingLabel == autoServingLabel(new.servingGrams))
    }
    if (new.servingGrams != old.servingGrams && new.servingLabelIsAuto) {
        // Half-typed grams ("" on the way to "30") leave the label as it was.
        val label = autoServingLabel(new.servingGrams) ?: return new
        return new.copy(servingLabel = label)
    }
    return new
}

private fun String.toDoubleOrZero(): Double = this.toDoubleOrNull() ?: 0.0
private fun Double.formatGrams(): String =
    if (this % 1.0 == 0.0) toInt().toString() else "%.1f".format(Locale.US, this)
private fun Double.formatField(): String =
    if (this == 0.0) "" else if (this >= 100) this.toInt().toString() else "%.2f".format(Locale.US, this)


/**
 * True when the form is missing nutrients the AI could reasonably fill.
 *
 * Only the fields beyond the mandatory label panel count. A packet that lists
 * its energy and macros and nothing else is the ordinary case, not a defect —
 * it is exactly the gap this flow exists to close.
 */
internal val AddFoodFormState.hasMissingNutrients: Boolean
    get() = freeSugar.isBlank() ||
            omega3.isBlank() ||
            cholesterol.isBlank() ||
            calcium.isBlank() ||
            iron.isBlank() ||
            magnesium.isBlank() ||
            potassium.isBlank() ||
            zinc.isBlank() ||
            phosphorus.isBlank() ||
            selenium.isBlank() ||
            copper.isBlank() ||
            manganese.isBlank() ||
            choline.isBlank() ||
            vitaminA.isBlank() ||
            vitaminC.isBlank() ||
            vitaminD.isBlank() ||
            vitaminE.isBlank() ||
            vitaminK.isBlank() ||
            vitaminB12.isBlank() ||
            folate.isBlank() ||
            vitaminB1.isBlank() ||
            vitaminB2.isBlank() ||
            vitaminB3.isBlank() ||
            vitaminB6.isBlank() ||
            solubleFiber.isBlank() ||
            insolubleFiber.isBlank() ||
            essentialAminoAcids.isBlank() ||
            leucine.isBlank()

/**
 * The label's own figures, written out for the model as context.
 *
 * Two jobs: keep the answer consistent with the packet rather than with some
 * other product of the same name, and pin the basis. The AI's reply is read
 * for nutrients only, so if it answers on a different scale than the form is
 * holding, the numbers that land in the gaps are silently wrong by that
 * factor — which is precisely the kind of error nobody spots in a
 * micronutrient.
 */
internal fun AddFoodFormState.knownValuesPrompt(): String {
    val entered = enteredNutrients()
    val basisText = when (basis) {
        NutritionBasis.Per100g -> "per 100 g"
        NutritionBasis.PerServing -> "per serving"
    }
    val known = AllNutrientFields
        .filter { it.read(entered) > 0.0 }
        .joinToString(", ") { f ->
            "${f.label} ${f.read(entered).formatField()} ${f.unit.symbol}"
        }
    val missing = AllNutrientFields
        .filter { it.read(entered) <= 0.0 }
        .joinToString(", ") { it.label }

    // The serving goes in either way. On the per-serving basis it is the scale
    // the answer has to be on; on per-100 g it is still how the pack is sold,
    // which is often the only thing that distinguishes a 30 g biscuit sachet
    // from the 300 g pack of the same biscuit.
    val serving = buildString {
        append("Its pack serving is ")
        append(servingGrams.ifBlank { "100" })
        append(" g")
        if (servingLabel.isNotBlank()) append(" (\"").append(servingLabel).append("\")")
        append(".")
    }

    // The barcode goes in too. This prompt is only ever built for a scan, so
    // there is always one, and it is the one thing on the form that names the
    // exact pack rather than describing it: a GTIN pins the manufacturer and
    // the size where "Crunchy Biscuit, Parle" could be any of a dozen packs.
    // Its prefix also carries the issuing country (890 is India), which is the
    // context the estimate most often needs and the form cannot otherwise give.
    val code = barcode?.takeIf { it.isNotBlank() }

    return buildString {
        append("This is a packaged product")
        if (code != null) {
            append(", barcode ")
            append(code)
        }
        append(". ")
        append(serving)
        if (known.isNotEmpty()) {
            // "Its figures are", not "its label states": these come from the
            // scan, but nutrientsAs() derives them by scaling when the source
            // only reported the other basis, and the form's own basis switch
            // and fields are editable before this runs. They are what the form
            // holds, which is all we can honestly claim for them.
            append(" Its figures, ")
            append(basisText)
            append(", are: ")
            append(known)
            append(".")
        }
        append(" Answer ")
        append(basisText)
        append(", on that same scale")
        if (known.isNotEmpty()) append(", and keep the values above unchanged")
        append(".")
        if (missing.isNotEmpty()) {
            append(" These are not reported, so estimate them for this product: ")
            append(missing)
            append(".")
        }
    }
}

/**
 * [ai]'s values, but only where this form has nothing.
 *
 * Serving size, label and basis are this form's and are never taken from
 * [ai] — see [AddFoodViewModel.completeMissingFromAi] for why mixing two
 * serving scales in one set of figures is the failure to avoid.
 */
internal fun AddFoodFormState.fillBlanksFrom(ai: AddFoodFormState): AddFoodFormState {
    fun keep(current: String, filled: String): String =
        if (current.isBlank()) filled else current
    return copy(
        aiError = null,
        calories = keep(calories, ai.calories),
        carbs = keep(carbs, ai.carbs),
        sugar = keep(sugar, ai.sugar),
        freeSugar = keep(freeSugar, ai.freeSugar),
        fiber = keep(fiber, ai.fiber),
        protein = keep(protein, ai.protein),
        fat = keep(fat, ai.fat),
        saturatedFat = keep(saturatedFat, ai.saturatedFat),
        omega3 = keep(omega3, ai.omega3),
        sodium = keep(sodium, ai.sodium),
        cholesterol = keep(cholesterol, ai.cholesterol),
        calcium = keep(calcium, ai.calcium),
        iron = keep(iron, ai.iron),
        magnesium = keep(magnesium, ai.magnesium),
        potassium = keep(potassium, ai.potassium),
        zinc = keep(zinc, ai.zinc),
        phosphorus = keep(phosphorus, ai.phosphorus),
        selenium = keep(selenium, ai.selenium),
        copper = keep(copper, ai.copper),
        manganese = keep(manganese, ai.manganese),
        choline = keep(choline, ai.choline),
        vitaminA = keep(vitaminA, ai.vitaminA),
        vitaminC = keep(vitaminC, ai.vitaminC),
        vitaminD = keep(vitaminD, ai.vitaminD),
        vitaminE = keep(vitaminE, ai.vitaminE),
        vitaminK = keep(vitaminK, ai.vitaminK),
        vitaminB12 = keep(vitaminB12, ai.vitaminB12),
        folate = keep(folate, ai.folate),
        vitaminB1 = keep(vitaminB1, ai.vitaminB1),
        vitaminB2 = keep(vitaminB2, ai.vitaminB2),
        vitaminB3 = keep(vitaminB3, ai.vitaminB3),
        vitaminB6 = keep(vitaminB6, ai.vitaminB6),
        solubleFiber = keep(solubleFiber, ai.solubleFiber),
        insolubleFiber = keep(insolubleFiber, ai.insolubleFiber),
        essentialAminoAcids = keep(essentialAminoAcids, ai.essentialAminoAcids),
        leucine = keep(leucine, ai.leucine),
    )
}

/**
 * The form filled from a scanned product, on the basis the source reports.
 *
 * Values go in unscaled: the basis chip says which scale they are on and the
 * save path converts to per-100 g, which is the same contract the hand-entry
 * path has always had.
 */
internal fun AddFoodFormState.withScannedProduct(
    product: BarcodeProduct,
    basis: NutritionBasis,
): AddFoodFormState {
    val n = product.nutrientsAs(basis)
    return copy(
        name = product.name,
        brand = product.brand.orEmpty(),
        barcode = product.barcode,
        category = FoodCategory.entries.firstOrNull { it.name == product.category }
            ?: FoodCategory.Packaged,
        basis = basis,
        servingGrams = product.servingGrams.formatGrams(),
        servingLabel = product.servingLabel,
        servingLabelIsAuto = false,
        calories = n.calories.formatField(),
        carbs = n.carbs.formatField(),
        sugar = n.sugar.formatField(),
        freeSugar = n.freeSugar.formatField(),
        fiber = n.fiber.formatField(),
        protein = n.protein.formatField(),
        fat = n.fat.formatField(),
        saturatedFat = n.saturatedFat.formatField(),
        omega3 = n.omega3.formatField(),
        sodium = n.sodium.formatField(),
        cholesterol = n.cholesterol.formatField(),
        calcium = n.calcium.formatField(),
        iron = n.iron.formatField(),
        magnesium = n.magnesium.formatField(),
        potassium = n.potassium.formatField(),
        zinc = n.zinc.formatField(),
        phosphorus = n.phosphorus.formatField(),
        selenium = n.selenium.formatField(),
        copper = n.copper.formatField(),
        manganese = n.manganese.formatField(),
        choline = n.choline.formatField(),
        vitaminA = n.vitaminA.formatField(),
        vitaminC = n.vitaminC.formatField(),
        vitaminD = n.vitaminD.formatField(),
        vitaminE = n.vitaminE.formatField(),
        vitaminK = n.vitaminK.formatField(),
        vitaminB12 = n.vitaminB12.formatField(),
        folate = n.folate.formatField(),
        vitaminB1 = n.vitaminB1.formatField(),
        vitaminB2 = n.vitaminB2.formatField(),
        vitaminB3 = n.vitaminB3.formatField(),
        vitaminB6 = n.vitaminB6.formatField(),
        solubleFiber = n.solubleFiber.formatField(),
        insolubleFiber = n.insolubleFiber.formatField(),
        essentialAminoAcids = n.essentialAminoAcids.formatField(),
        leucine = n.leucine.formatField(),
    )
}

/**
 * The form filled from a row already in the database — a prior scan of this
 * barcode, surfaced when every online source missed.
 *
 * Stored rows are per-100 g by definition, so the basis is pinned there.
 */
internal fun AddFoodFormState.withCachedFood(food: com.example.foodtracker.data.db.FoodEntity): AddFoodFormState {
    val n = food.nutrientsPer100g(null, null, null)
    return copy(
        name = food.name,
        brand = food.brand.orEmpty(),
        barcode = food.barcode,
        category = FoodCategory.entries.firstOrNull { it.name == food.category }
            ?: FoodCategory.Packaged,
        basis = NutritionBasis.Per100g,
        servingGrams = food.servingGrams.formatGrams(),
        servingLabel = food.servingLabel,
        servingLabelIsAuto = false,
        calories = n.calories.formatField(),
        carbs = n.carbs.formatField(),
        sugar = n.sugar.formatField(),
        freeSugar = n.freeSugar.formatField(),
        fiber = n.fiber.formatField(),
        protein = n.protein.formatField(),
        fat = n.fat.formatField(),
        saturatedFat = n.saturatedFat.formatField(),
        omega3 = n.omega3.formatField(),
        sodium = n.sodium.formatField(),
        cholesterol = n.cholesterol.formatField(),
        calcium = n.calcium.formatField(),
        iron = n.iron.formatField(),
        magnesium = n.magnesium.formatField(),
        potassium = n.potassium.formatField(),
        zinc = n.zinc.formatField(),
        phosphorus = n.phosphorus.formatField(),
        selenium = n.selenium.formatField(),
        copper = n.copper.formatField(),
        manganese = n.manganese.formatField(),
        choline = n.choline.formatField(),
        vitaminA = n.vitaminA.formatField(),
        vitaminC = n.vitaminC.formatField(),
        vitaminD = n.vitaminD.formatField(),
        vitaminE = n.vitaminE.formatField(),
        vitaminK = n.vitaminK.formatField(),
        vitaminB12 = n.vitaminB12.formatField(),
        folate = n.folate.formatField(),
        vitaminB1 = n.vitaminB1.formatField(),
        vitaminB2 = n.vitaminB2.formatField(),
        vitaminB3 = n.vitaminB3.formatField(),
        vitaminB6 = n.vitaminB6.formatField(),
        solubleFiber = n.solubleFiber.formatField(),
        insolubleFiber = n.insolubleFiber.formatField(),
        essentialAminoAcids = n.essentialAminoAcids.formatField(),
        leucine = n.leucine.formatField(),
    )
}

/**
 * The figures currently on the form, as [Nutrients], on whatever basis the
 * form is set to.
 *
 * Shared by the save path and the AI context prompt so the numbers the model
 * is told about are exactly the numbers that would be stored — a second
 * transcription of thirty-six fields is a second place for them to drift.
 */
internal fun AddFoodFormState.enteredNutrients(): Nutrients = Nutrients(
    calories = calories.toDoubleOrZero(),
    carbs = carbs.toDoubleOrZero(),
    sugar = sugar.toDoubleOrZero(),
    freeSugar = freeSugar.toDoubleOrZero(),
    fiber = fiber.toDoubleOrZero(),
    protein = protein.toDoubleOrZero(),
    fat = fat.toDoubleOrZero(),
    saturatedFat = saturatedFat.toDoubleOrZero(),
    omega3 = omega3.toDoubleOrZero(),
    sodium = sodium.toDoubleOrZero(),
    cholesterol = cholesterol.toDoubleOrZero(),
    calcium = calcium.toDoubleOrZero(),
    iron = iron.toDoubleOrZero(),
    magnesium = magnesium.toDoubleOrZero(),
    potassium = potassium.toDoubleOrZero(),
    zinc = zinc.toDoubleOrZero(),
    phosphorus = phosphorus.toDoubleOrZero(),
    selenium = selenium.toDoubleOrZero(),
    copper = copper.toDoubleOrZero(),
    manganese = manganese.toDoubleOrZero(),
    choline = choline.toDoubleOrZero(),
    vitaminA = vitaminA.toDoubleOrZero(),
    vitaminC = vitaminC.toDoubleOrZero(),
    vitaminD = vitaminD.toDoubleOrZero(),
    vitaminE = vitaminE.toDoubleOrZero(),
    vitaminK = vitaminK.toDoubleOrZero(),
    vitaminB12 = vitaminB12.toDoubleOrZero(),
    folate = folate.toDoubleOrZero(),
    vitaminB1 = vitaminB1.toDoubleOrZero(),
    vitaminB2 = vitaminB2.toDoubleOrZero(),
    vitaminB3 = vitaminB3.toDoubleOrZero(),
    vitaminB6 = vitaminB6.toDoubleOrZero(),
    solubleFiber = solubleFiber.toDoubleOrZero(),
    insolubleFiber = insolubleFiber.toDoubleOrZero(),
    essentialAminoAcids = essentialAminoAcids.toDoubleOrZero(),
    leucine = leucine.toDoubleOrZero(),
)
