package com.example.foodtracker.ui.screens.recipe

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.Lock
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Plus
import com.example.foodtracker.data.RecipeLine
import com.example.foodtracker.data.RecipeMath
import com.example.foodtracker.data.ServingVariant
import com.example.foodtracker.data.db.FoodEntity
import com.example.foodtracker.ui.appViewModel
import com.example.foodtracker.ui.components.FoodRow
import com.example.foodtracker.ui.components.HapticFilterChip
import com.example.foodtracker.ui.components.NumberStepper
import com.example.foodtracker.ui.components.atoms.AppButton
import com.example.foodtracker.ui.components.atoms.AppCard
import com.example.foodtracker.ui.components.atoms.AppDivider
import com.example.foodtracker.ui.components.atoms.AppModalSheet
import com.example.foodtracker.ui.components.atoms.AppOutlinedButton
import com.example.foodtracker.ui.components.atoms.AppSearchField
import com.example.foodtracker.ui.components.atoms.AppSwitch
import com.example.foodtracker.ui.components.atoms.AppTextButton
import com.example.foodtracker.ui.components.atoms.AppTextField
import com.example.foodtracker.ui.components.atoms.AppTopBar
import com.example.foodtracker.ui.components.atoms.IconCircle
import com.example.foodtracker.ui.components.atoms.Metric
import com.example.foodtracker.ui.components.atoms.NumberField
import com.example.foodtracker.ui.components.atoms.Section
import com.example.foodtracker.ui.components.atoms.grouped
import com.example.foodtracker.ui.components.atoms.swallowTouches
import com.example.foodtracker.ui.rememberAppHaptics
import com.example.foodtracker.ui.theme.AppText
import com.example.foodtracker.ui.theme.Spacing
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Build a food from ingredients: pick each one from the seed, catalogue or
 * your custom foods, say how much went in, and say how many servings it made.
 * The result saves as an ordinary custom food, so logging, Trends and backup
 * treat it like any other.
 *
 * Servings lead. The optional cooked weight only changes what "100 g" of the
 * dish means; the totals are the same either way.
 */
@Composable
fun RecipeScreen(
    editId: Long?,
    duplicateOf: Long?,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    /** Open the builder again as a duplicate of [editId] (from the locked state). */
    onDuplicate: (Long) -> Unit,
) {
    val vm: RecipeViewModel = appViewModel { RecipeViewModel(it.recipes, editId, duplicateOf) }
    val state by vm.state.collectAsStateWithLifecycle()
    val haptics = rememberAppHaptics()
    var picking by remember { mutableStateOf(false) }
    // The ingredient whose amount is being chosen, and the line it replaces.
    var amountFor by remember { mutableStateOf<Pair<FoodEntity, Int?>?>(null) }
    LaunchedEffect(state.saved) { if (state.saved) onSaved() }

    val title = when (state.mode) {
        RecipeMode.New -> "Build from ingredients"
        RecipeMode.Edit -> if (state.locked) "Recipe" else "Edit recipe"
        RecipeMode.Duplicate -> "Duplicate recipe"
    }

    Scaffold(
        topBar = { AppTopBar(title = title, onBack = onBack) },
        bottomBar = {
            // imePadding, like the serving sheet's footer: with
            // enableEdgeToEdge() the window does not resize for the keyboard,
            // and Scaffold's contentWindowInsets covers the system bars only.
            // Lifting the bar also shortens the list above it -- the list is
            // sized by this padding rather than padded inside it -- so the
            // focused field has somewhere to scroll to.
            Column(Modifier.swallowTouches().navigationBarsPadding().imePadding()) {
                AppDivider()
                if (state.locked && editId != null) {
                    AppButton(
                        text = "Duplicate recipe",
                        onClick = { haptics.light(); onDuplicate(editId) },
                        modifier = Modifier.fillMaxWidth().padding(Spacing.gutter),
                    )
                } else {
                    AppButton(
                        text = "Save recipe",
                        onClick = { haptics.confirm(); vm.save() },
                        enabled = state.canSave,
                        modifier = Modifier.fillMaxWidth().padding(Spacing.gutter),
                    )
                }
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = Spacing.screenContent,
            verticalArrangement = Arrangement.spacedBy(Spacing.xxl),
        ) {
            // Notices ride in the first row rather than getting rows of their
            // own. The recipe loads after the first frame, and a LazyColumn
            // keeps its scroll anchored to the first item it showed — so a
            // row inserted above "name" would land scrolled off the top.
            item("name") { Column {
                if (state.locked) {
                    LockedNote()
                    Spacer(Modifier.height(Spacing.xxl))
                } else {
                    state.error?.let { err ->
                        Text(err, style = AppText.bodyS, color = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.height(Spacing.l))
                    }
                }
                Section("Name") {
                    AppTextField(
                        value = state.name,
                        onValueChange = vm::setName,
                        placeholder = { Text("e.g. Egg omelette", style = AppText.body) },
                        singleLine = true,
                        enabled = !state.locked,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } }

            item("ingredients") {
                Section(
                    "Ingredients",
                    trailing = {
                        if (state.lines.isNotEmpty()) {
                            Text(
                                "${state.lines.size} · ${RecipeMath.formatGrams(round1(state.rawGrams))} g raw",
                                style = AppText.bodyS,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                ) {
                    state.lines.forEachIndexed { i, line ->
                        IngredientRow(
                            line = line,
                            enabled = !state.locked,
                            onClick = { amountFor = line.food to i },
                        )
                        AppDivider()
                    }
                    if (state.missing > 0) {
                        Text(
                            if (state.missing == 1) "1 ingredient no longer exists and was left out."
                            else "${state.missing} ingredients no longer exist and were left out.",
                            style = AppText.bodyS,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(vertical = Spacing.s),
                        )
                    }
                    if (!state.locked) {
                        AddIngredientRow(onClick = { haptics.light(); picking = true })
                    }
                }
            }

            item("servings") {
                Section("Makes") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Servings", style = AppText.titleM)
                            Text(
                                "How many portions this makes",
                                style = AppText.bodyS,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        NumberStepper(
                            value = formatCount(state.servings),
                            onDecrement = { vm.setServings(state.servings - 1.0) },
                            onIncrement = { vm.setServings(state.servings + 1.0) },
                            decrementEnabled = !state.locked && state.servings > RecipeViewModel.MIN_SERVINGS,
                            incrementEnabled = !state.locked && state.servings < RecipeViewModel.MAX_SERVINGS,
                        )
                    }
                    Spacer(Modifier.height(Spacing.l))
                    NumberField(
                        label = "Cooked weight (optional)",
                        value = state.cookedGrams,
                        onValueChange = vm::setCookedGrams,
                        unit = "g",
                        enabled = !state.locked,
                    )
                    Spacer(Modifier.height(Spacing.xs))
                    Text(
                        "Weigh the finished dish if you want to log it by grams. " +
                            "Left blank, a serving is the raw ingredients split evenly.",
                        style = AppText.bodyS,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (state.lines.isNotEmpty()) {
                item("per-serving") {
                    val n = state.perServing
                    Section(
                        "Per serving",
                        trailing = {
                            Text(
                                "${RecipeMath.formatGrams(round1(state.servingGrams))} g",
                                style = AppText.bodyS,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.l)) {
                            Metric("Calories", grouped(n.calories), Modifier.weight(1f), unit = "kcal")
                            Metric("Protein", oneDecimal(n.protein), Modifier.weight(1f), unit = "g")
                        }
                        Spacer(Modifier.height(Spacing.l))
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.l)) {
                            Metric("Carbs", oneDecimal(n.carbs), Modifier.weight(1f), unit = "g")
                            Metric("Fat", oneDecimal(n.fat), Modifier.weight(1f), unit = "g")
                        }
                    }
                }
            }

            if (state.mode == RecipeMode.Duplicate) {
                item("hide-original") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Hide the original", style = AppText.titleM)
                            Text(
                                "Its past entries keep their numbers. You can unhide it from Custom → Show hidden.",
                                style = AppText.bodyS,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(Spacing.m))
                        AppSwitch(checked = state.hideOriginal, onCheckedChange = vm::setHideOriginal)
                    }
                }
            }
        }
    }

    if (picking) {
        IngredientPickerSheet(
            vm = vm,
            onPick = { food ->
                picking = false
                vm.setQuery("")
                amountFor = food to null
            },
            onDismiss = { picking = false },
        )
    }

    amountFor?.let { (food, index) ->
        AmountSheet(
            food = food,
            existing = index?.let { state.lines.getOrNull(it) },
            onConfirm = { line ->
                haptics.confirm()
                vm.putLine(line, index)
                amountFor = null
            },
            onRemove = index?.let { i -> { vm.removeLine(i); amountFor = null } },
            onDismiss = { amountFor = null },
        )
    }
}

@Composable
private fun LockedNote() {
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconCircle(icon = Lucide.Lock)
            Spacer(Modifier.width(Spacing.m))
            Text(
                "This recipe has entries from before today, so it can't change: " +
                    "editing it would rewrite those days. Duplicate it to make a new version.",
                style = AppText.bodyS,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun IngredientRow(line: RecipeLine, enabled: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = Spacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(line.food.name, style = AppText.titleM, maxLines = 1)
            Text(
                amountText(line),
                style = AppText.bodyS,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(Spacing.m))
        Text("${grouped(line.nutrients.calories)} kcal", style = AppText.bodyS)
    }
}

@Composable
private fun AddIngredientRow(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = Spacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconCircle(icon = Lucide.Plus)
        Spacer(Modifier.width(Spacing.m))
        Text("Add ingredient", style = AppText.titleM)
    }
}

/** Search seed, catalogue and custom foods (never other recipes). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IngredientPickerSheet(
    vm: RecipeViewModel,
    onPick: (FoodEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    val query by vm.queryText.collectAsStateWithLifecycle()
    val results by vm.results.collectAsStateWithLifecycle()
    AppModalSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxHeight(0.9f)) {
            Text(
                "Add ingredient",
                style = AppText.titleL,
                modifier = Modifier.padding(horizontal = Spacing.gutter),
            )
            Spacer(Modifier.height(Spacing.m))
            AppSearchField(
                query = query,
                onQueryChange = vm::setQuery,
                placeholder = "Search foods…",
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.gutter),
            )
            Text(
                if (query.isBlank()) "COMMON INGREDIENTS" else "RESULTS",
                style = AppText.eyebrow,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Spacing.gutter, vertical = Spacing.m),
            )
            LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                items(results, key = { it.id }) { food ->
                    FoodRow(food = food, onClick = { onPick(food) })
                }
                if (results.isEmpty() && query.isNotBlank()) {
                    item("empty") {
                        Text(
                            "No foods match. Add it as a custom food first, then use it here.",
                            style = AppText.bodyS,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(Spacing.gutter),
                        )
                    }
                }
            }
        }
    }
}

/**
 * How much of one ingredient went in: a count of one of the food's named sizes
 * ("2 × Medium", "1 × 1 tsp"), or plain grams.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun AmountSheet(
    food: FoodEntity,
    existing: RecipeLine?,
    onConfirm: (RecipeLine) -> Unit,
    onRemove: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val variants = remember(food.id) { food.variantsOrDefault() }
    val initial = remember(food.id, existing) { parseAmount(existing, variants) }
    // Null variant = grams mode.
    var variant by remember(food.id) { mutableStateOf(initial.variant) }
    var count by remember(food.id) { mutableStateOf(initial.count) }
    var gramsText by remember(food.id) { mutableStateOf(initial.grams) }

    val grams = variant?.let { it.grams * count } ?: (gramsText.toDoubleOrNull() ?: 0.0)
    val kcal = food.calories * grams / 100.0

    AppModalSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = Spacing.gutter)
                .padding(bottom = Spacing.xxl),
        ) {
            Text(food.name, style = AppText.titleL)
            Spacer(Modifier.height(Spacing.xs))
            Text(
                "${RecipeMath.formatGrams(round1(grams))} g · ${grouped(kcal)} kcal",
                style = AppText.bodyS,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(Spacing.l))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                verticalArrangement = Arrangement.spacedBy(Spacing.s),
            ) {
                variants.forEach { v ->
                    HapticFilterChip(
                        selected = variant == v,
                        onClick = { variant = v },
                        label = { Text(v.label) },
                    )
                }
                HapticFilterChip(
                    selected = variant == null,
                    onClick = {
                        if (variant != null) gramsText = RecipeMath.formatGrams(round1(grams))
                        variant = null
                    },
                    label = { Text("Grams") },
                )
            }
            Spacer(Modifier.height(Spacing.l))
            if (variant != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("How many", style = AppText.titleM, modifier = Modifier.weight(1f))
                    NumberStepper(
                        value = formatCount(count),
                        onDecrement = { count = (count - 0.5).coerceAtLeast(0.5) },
                        onIncrement = { count = (count + 0.5).coerceAtMost(50.0) },
                        decrementEnabled = count > 0.5,
                    )
                }
            } else {
                NumberField(
                    label = "Amount",
                    value = gramsText,
                    onValueChange = { gramsText = it },
                    unit = "g",
                )
            }
            if (food.fat >= 99.0) {
                Spacer(Modifier.height(Spacing.s))
                Text(
                    "1 tsp of oil is about 5 ml, or 4.5 g.",
                    style = AppText.bodyS,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(Spacing.xl))
            AppButton(
                text = if (existing == null) "Add" else "Update",
                enabled = grams > 0.0,
                onClick = {
                    // "5 onions" rather than "1 × 5 onions"; the count only when it adds something.
                    val label = variant?.let { if (count == 1.0) it.label else "${formatCount(count)} × ${it.label}" }.orEmpty()
                    onConfirm(RecipeLine(food, round1(grams), label))
                },
                modifier = Modifier.fillMaxWidth(),
            )
            if (onRemove != null) {
                Spacer(Modifier.height(Spacing.s))
                AppOutlinedButton(text = "Remove", onClick = onRemove, modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(Spacing.s))
            AppTextButton(text = "Cancel", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
        }
    }
}

private data class InitialAmount(val variant: ServingVariant?, val count: Double, val grams: String)

/** Reopen a line on the size it was picked with, when that size still exists. */
private fun parseAmount(line: RecipeLine?, variants: List<ServingVariant>): InitialAmount {
    if (line == null) return InitialAmount(variants.firstOrNull(), 1.0, "")
    variants.firstOrNull { it.label == line.amountLabel && kotlin.math.abs(it.grams - line.grams) < 0.5 }
        ?.let { return InitialAmount(it, 1.0, "") }
    val parts = line.amountLabel.split(" × ", limit = 2)
    if (parts.size == 2) {
        val count = parts[0].toDoubleOrNull()
        val v = variants.firstOrNull { it.label == parts[1] }
        if (count != null && v != null && kotlin.math.abs(v.grams * count - line.grams) < 0.5) {
            return InitialAmount(v, count, "")
        }
    }
    return InitialAmount(null, 1.0, RecipeMath.formatGrams(line.grams))
}

private fun amountText(line: RecipeLine): String {
    val g = "${RecipeMath.formatGrams(line.grams)} g"
    return if (line.amountLabel.isBlank()) g else "${line.amountLabel} · $g"
}

private fun round1(v: Double): Double = (v * 10.0).roundToInt() / 10.0

private fun oneDecimal(v: Double): String = String.format(Locale.US, "%.1f", v)

private fun formatCount(v: Double): String = RecipeMath.formatGrams(v)

