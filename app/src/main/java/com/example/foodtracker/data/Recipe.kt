package com.example.foodtracker.data

import androidx.room.withTransaction
import com.example.foodtracker.data.db.AppDatabase
import com.example.foodtracker.data.db.FoodEntity
import com.example.foodtracker.data.db.RecipeComponentEntity
import com.example.foodtracker.util.DateUtil
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.Locale

/** One ingredient line in the builder: this food, this many grams. */
data class RecipeLine(
    val food: FoodEntity,
    val grams: Double,
    /** How the amount was picked ("2 × Medium"), or "" for plain grams. */
    val amountLabel: String = "",
) {
    val nutrients: Nutrients get() = food.nutrientsPer100g() * (grams / 100.0)
}

/**
 * The arithmetic of a recipe, kept free of Android so it can be unit tested.
 *
 * A recipe is stored like any other food: per 100 g plus a serving weight.
 * The weight that "100 g" refers to is the finished dish. When the user
 * weighed the pot, that is [cookedGrams]; otherwise it is the raw ingredients
 * added up. Cooking changes the water, not the nutrients, so the totals are
 * the same either way and only the grams-per-serving differs.
 */
object RecipeMath {

    /** Everything the ingredients bring, added up. */
    fun total(lines: List<RecipeLine>): Nutrients {
        if (lines.isEmpty()) return Nutrients()
        val sum = lines.map { it.nutrients }.reduce { a, b -> a + b }
        // The fiber split and the amino-acid breakdown are 0 for "unknown" on
        // most foods. Adding a known 2 g to an unknown would report a part
        // smaller than it really is, so the recipe only carries a breakdown
        // when every ingredient that has the parent nutrient also has the parts.
        val fiberKnown = lines.all { it.food.fiber <= 0.0 || it.food.nutrientsPer100g().hasFiberSplit() }
        val aminoKnown = lines.all { it.food.protein <= 0.0 || it.food.nutrientsPer100g().hasAminoAcids() }
        return sum.copy(
            solubleFiber = if (fiberKnown) sum.solubleFiber else 0.0,
            insolubleFiber = if (fiberKnown) sum.insolubleFiber else 0.0,
            essentialAminoAcids = if (aminoKnown) sum.essentialAminoAcids else 0.0,
            leucine = if (aminoKnown) sum.leucine else 0.0,
        )
    }

    fun rawGrams(lines: List<RecipeLine>): Double = lines.sumOf { it.grams }

    /** Weight of the whole finished dish. */
    fun dishGrams(lines: List<RecipeLine>, cookedGrams: Double?): Double =
        cookedGrams?.takeIf { it > 0.0 } ?: rawGrams(lines)

    fun per100g(lines: List<RecipeLine>, cookedGrams: Double?): Nutrients {
        val dish = dishGrams(lines, cookedGrams)
        return if (dish <= 0.0) Nutrients() else total(lines) * (100.0 / dish)
    }

    fun perServing(lines: List<RecipeLine>, servings: Double): Nutrients =
        if (servings <= 0.0) Nutrients() else total(lines) * (1.0 / servings)

    fun servingGrams(lines: List<RecipeLine>, servings: Double, cookedGrams: Double?): Double =
        if (servings <= 0.0) 0.0 else dishGrams(lines, cookedGrams) / servings

    /**
     * The food row a recipe saves as. [existing] carries over everything the
     * user owns about the row (id, uuid, favourite) when editing in place.
     */
    fun toFood(
        name: String,
        lines: List<RecipeLine>,
        servings: Double,
        cookedGrams: Double?,
        existing: FoodEntity? = null,
    ): FoodEntity {
        val serving = roundGrams(servingGrams(lines, servings, cookedGrams))
        val label = "1 serving (${formatGrams(serving)} g)"
        val fresh = FoodEntity.fromNutrientsPer100g(
            name = name,
            category = FoodCategory.Custom.name,
            n = per100g(lines, cookedGrams),
            servingGrams = serving,
            servingLabel = label,
            isCustom = true,
        ).copy(
            recipeServings = servings,
            recipeCookedGrams = cookedGrams?.takeIf { it > 0.0 },
        )
        return if (existing == null) fresh else fresh.copy(
            id = existing.id,
            clientUuid = existing.clientUuid,
            isFavourite = existing.isFavourite,
            isHidden = existing.isHidden,
        )
    }

    private fun roundGrams(g: Double): Double = Math.round(g * 10.0) / 10.0

    fun formatGrams(g: Double): String =
        if (g % 1.0 == 0.0) g.toLong().toString() else String.format(Locale.US, "%.1f", g)
}

/** A saved recipe opened for editing or duplicating. */
data class RecipeDraft(
    val food: FoodEntity,
    val lines: List<RecipeLine>,
    /** Ingredient lines whose food no longer exists on this install. */
    val missing: Int,
    /** True once any entry dated before today uses it: it can only be duplicated. */
    val locked: Boolean,
)

/**
 * Builds, loads and saves recipes.
 *
 * The edit rule: a recipe can be edited in place while every log entry that
 * uses it is from today. Today's entries then follow the edit. Once an entry
 * from an earlier day exists, editing would silently change a past day's
 * totals, so the recipe is locked and the user duplicates it instead.
 */
class RecipeRepository(
    private val db: AppDatabase,
    /** Today's entries may use the recipe just saved; the widget shows them. */
    private val onWidgetDataChanged: suspend () -> Unit = {},
) {
    private val foodDao = db.foodDao()
    private val recipeDao = db.recipeDao()
    private val foodLogDao = db.foodLogDao()

    /** Ingredient search: every visible food except other recipes. */
    fun searchIngredients(query: String): Flow<List<FoodEntity>> =
        foodDao.search(query.trim()).map { list -> list.filterNot { it.isRecipe } }

    /** What the picker shows before anything is typed. */
    suspend fun commonIngredients(): List<FoodEntity> {
        val byUuid = foodDao.findByClientUuids(COMMON_INGREDIENTS).associateBy { it.clientUuid }
        return COMMON_INGREDIENTS.mapNotNull { byUuid[it] }.filterNot { it.isHidden }
    }

    suspend fun isLocked(recipeId: Long): Boolean =
        foodLogDao.countForFoodBefore(recipeId, DateUtil.todayEpochDay()) > 0

    suspend fun load(recipeId: Long): RecipeDraft? {
        val food = foodDao.getById(recipeId)?.takeIf { it.isRecipe } ?: return null
        val components = recipeDao.componentsFor(recipeId)
        val foods = foodDao.findByClientUuids(components.map { it.ingredientUuid }.distinct())
            .associateBy { it.clientUuid }
        val lines = components.mapNotNull { c ->
            foods[c.ingredientUuid]?.let { RecipeLine(it, c.grams, c.amountLabel) }
        }
        return RecipeDraft(
            food = food,
            lines = lines,
            missing = components.size - lines.size,
            locked = isLocked(recipeId),
        )
    }

    /**
     * Save a recipe. With [editId] it is updated in place (refused if it has
     * become locked since the screen opened); without, a new food is created.
     * [hideId] hides another food in the same transaction: the original, when
     * this save is a duplicate the user asked to replace it.
     *
     * Returns the saved food's id, or null if the edit was refused.
     */
    suspend fun save(
        name: String,
        lines: List<RecipeLine>,
        servings: Double,
        cookedGrams: Double?,
        editId: Long? = null,
        hideId: Long? = null,
    ): Long? = saveInTransaction(name, lines, servings, cookedGrams, editId, hideId)
        .also { if (it != null && editId != null) onWidgetDataChanged() }

    private suspend fun saveInTransaction(
        name: String,
        lines: List<RecipeLine>,
        servings: Double,
        cookedGrams: Double?,
        editId: Long?,
        hideId: Long?,
    ): Long? = db.withTransaction {
        val existing = editId?.let { foodDao.getById(it) }
        if (existing != null && isLocked(existing.id)) return@withTransaction null
        val food = RecipeMath.toFood(name, lines, servings, cookedGrams, existing)
        val id = if (existing != null) {
            foodDao.update(food)
            existing.id
        } else {
            foodDao.upsert(food)
        }
        recipeDao.deleteFor(id)
        recipeDao.insertAll(
            lines.mapIndexed { i, line ->
                RecipeComponentEntity(
                    recipeFoodId = id,
                    ingredientUuid = line.food.clientUuid,
                    grams = line.grams,
                    amountLabel = line.amountLabel,
                    sortIndex = i,
                )
            }
        )
        if (hideId != null && hideId != id) {
            // Same as "Delete, keep history": out of the picker and the plan,
            // but every past entry still resolves to it.
            db.planDao().deleteForFood(hideId)
            foodDao.hide(hideId)
        }
        id
    }

    companion object {
        /**
         * The everyday ingredients, in the order the picker lists them before
         * a search: oils first, then what goes in the pan most often.
         */
        val COMMON_INGREDIENTS = listOf(
            "1362fbab-d4ee-4714-8f53-75b2cca276e1", // Groundnut Oil
            "afc0721a-0ad7-4a2f-88c6-b9554dcad963", // Gingelly Oil
            "eb8a0b2a-2d2b-4b3a-865e-335de85b0e06", // Coconut Oil
            "a99f3a4a-a676-4efa-bdef-6d3e1228934b", // Sunflower Oil
            "4d73961c-5235-41cd-8baf-40a38f99e1d5", // Palmolein Oil
            "c722a6c5-fb42-4a6f-b27b-8cf98cca74bd", // Mustard Oil
            "ac8fb3b1-8e5b-4d91-8512-c1933b8428d4", // Ghee
            "03da4efa-ea6e-42d3-94cf-d15ec363ca13", // Butter
            "1ac20373-b4a4-44c8-a87b-984c165dd9d9", // Onion (raw)
            "b0015a92-af87-4c5b-ae4c-ca6d3acda839", // Small Onion
            "85a2750f-a23c-405b-9514-bf5ad15c1a05", // Tomato (raw)
            "f81ad5fa-49aa-416b-9a3b-edf50e4d873c", // Egg (raw)
            "ed37cb34-c56b-41a4-a4b6-c851df0e297d", // Garlic
            "ef3f5f1a-207e-4800-be96-56dca549ec55", // Ginger
            "1ce616b0-c0e5-46da-a909-f68a16a01160", // Green Chilli
            "15995faa-08ab-4492-9873-b5159dcce68b", // Potato (raw)
            "a11b19ff-10d4-4744-9152-469945fd5f0b", // Rice (raw)
            "80307a2b-1dbc-4ba4-8275-f7a275b40dc9", // Toor Dal (dry)
            "ce7c195b-af88-48f2-b8c1-7cf0f55c231a", // Atta
            "6505d761-c4fc-597f-8b80-de0e5e8c6da9", // Besan
            "75d96eac-c145-470f-9971-5eb5358fa334", // Paneer
            "cba6999a-133d-4b7f-a289-b38d889a60ec", // Curd
            "148127ff-c21d-412b-8293-d826d291d507", // Milk
            "e97f7b90-c9e7-55f5-b857-1a55e6c40274", // Coconut (fresh)
            "019cf4a2-a7b0-4a03-8369-b61ac0582197", // Tamarind
            "2e71a6b8-d3c3-5364-b35c-a74a59c7bdfb", // Jaggery
            "95cea744-8b28-4097-b437-9600789e9373", // Sugar
            "63399649-2820-417c-b0ef-3ed886761234", // Spinach (raw)
            "e52a842b-2af4-4fc2-852f-408dc177c32e", // Carrot (raw)
        )
    }
}
