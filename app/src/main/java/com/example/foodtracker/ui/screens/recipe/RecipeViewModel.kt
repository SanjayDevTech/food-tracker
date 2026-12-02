package com.example.foodtracker.ui.screens.recipe

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.foodtracker.data.Nutrients
import com.example.foodtracker.data.RecipeLine
import com.example.foodtracker.data.RecipeMath
import com.example.foodtracker.data.RecipeRepository
import com.example.foodtracker.data.db.FoodEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the builder was opened to do. */
enum class RecipeMode { New, Edit, Duplicate }

data class RecipeFormState(
    val mode: RecipeMode = RecipeMode.New,
    val loading: Boolean = false,
    val name: String = "",
    val lines: List<RecipeLine> = emptyList(),
    val servings: Double = 1.0,
    /** Optional weight of the finished dish, as typed. Blank = not weighed. */
    val cookedGrams: String = "",
    /** Lines of the saved recipe whose ingredient no longer exists here. */
    val missing: Int = 0,
    /** Editing a recipe that has entries before today: read-only. */
    val locked: Boolean = false,
    /** Duplicate only: hide the recipe this was copied from on save. */
    val hideOriginal: Boolean = true,
    val saved: Boolean = false,
    /** A save is in flight: a second tap must not save twice. */
    val saving: Boolean = false,
    val error: String? = null,
) {
    val cooked: Double? get() = cookedGrams.toDoubleOrNull()?.takeIf { it > 0.0 }
    val total: Nutrients get() = RecipeMath.total(lines)
    val perServing: Nutrients get() = RecipeMath.perServing(lines, servings)
    val servingGrams: Double get() = RecipeMath.servingGrams(lines, servings, cooked)
    val rawGrams: Double get() = RecipeMath.rawGrams(lines)
    val canSave: Boolean get() = !locked && !loading && !saving && !saved && name.isNotBlank() && lines.isNotEmpty() && servings > 0.0
}

class RecipeViewModel(
    private val recipes: RecipeRepository,
    /** The recipe to edit in place, or null. */
    private val editId: Long?,
    /** The recipe to copy from, or null. Ignored when [editId] is set. */
    private val duplicateOf: Long?,
) : ViewModel() {

    private val _state = MutableStateFlow(
        RecipeFormState(
            mode = when {
                editId != null -> RecipeMode.Edit
                duplicateOf != null -> RecipeMode.Duplicate
                else -> RecipeMode.New
            },
            loading = editId != null || duplicateOf != null,
        )
    )
    val state: StateFlow<RecipeFormState> = _state.asStateFlow()

    private val query = MutableStateFlow("")
    val queryText: StateFlow<String> = query.asStateFlow()

    /** Picker results: the everyday ingredients until something is typed. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val results: StateFlow<List<FoodEntity>> = query
        .flatMapLatest { q ->
            if (q.isBlank()) flow { emit(recipes.commonIngredients()) } else recipes.searchIngredients(q)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        val sourceId = editId ?: duplicateOf
        if (sourceId != null) viewModelScope.launch {
            val draft = recipes.load(sourceId)
            if (draft == null) {
                _state.update { it.copy(loading = false, error = "That recipe could not be found.") }
                return@launch
            }
            val food = draft.food
            _state.update {
                it.copy(
                    loading = false,
                    name = if (editId != null) food.name else "${food.name} (2)",
                    lines = draft.lines,
                    servings = food.recipeServings ?: 1.0,
                    cookedGrams = food.recipeCookedGrams?.let(RecipeMath::formatGrams).orEmpty(),
                    missing = draft.missing,
                    locked = editId != null && draft.locked,
                    // Nothing to hide if the original is already hidden.
                    hideOriginal = !food.isHidden,
                )
            }
        }
    }

    fun setQuery(q: String) { query.value = q }

    fun setName(v: String) = _state.update { it.copy(name = v) }

    fun setServings(v: Double) = _state.update { it.copy(servings = v.coerceIn(MIN_SERVINGS, MAX_SERVINGS)) }

    fun setCookedGrams(v: String) = _state.update { it.copy(cookedGrams = v) }

    fun setHideOriginal(v: Boolean) = _state.update { it.copy(hideOriginal = v) }

    /** Add a line, or replace line [index] when editing one. */
    fun putLine(line: RecipeLine, index: Int?) = _state.update { s ->
        val lines = if (index != null && index in s.lines.indices) {
            s.lines.toMutableList().also { it[index] = line }
        } else {
            s.lines + line
        }
        s.copy(lines = lines)
    }

    fun removeLine(index: Int) = _state.update { s ->
        s.copy(lines = s.lines.filterIndexed { i, _ -> i != index })
    }

    fun save() {
        val s = _state.value
        if (!s.canSave) return
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val id = try {
                recipes.save(
                    name = s.name.trim(),
                    lines = s.lines,
                    servings = s.servings,
                    cookedGrams = s.cooked,
                    editId = editId,
                    hideId = if (s.mode == RecipeMode.Duplicate && s.hideOriginal) duplicateOf else null,
                )
            } finally {
                _state.update { it.copy(saving = false) }
            }
            if (id == null) {
                // Locked between opening the screen and saving: an entry from
                // before today appeared (a day rolled over, or a restore ran).
                _state.update {
                    it.copy(
                        locked = true,
                        error = "This recipe now has entries from before today, so it can't be changed. Duplicate it instead.",
                    )
                }
            } else {
                _state.update { it.copy(saved = true) }
            }
        }
    }

    companion object {
        const val MIN_SERVINGS = 1.0
        const val MAX_SERVINGS = 50.0
    }
}
