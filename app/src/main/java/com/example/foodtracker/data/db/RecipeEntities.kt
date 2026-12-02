package com.example.foodtracker.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query

/**
 * One ingredient line of a recipe: this much of that food went into it.
 *
 * The ingredient is held by its `client_uuid`, not its local id. Seeded uuids
 * are the same on every install and custom uuids travel with the food in a
 * backup, so a recipe restored on another phone still finds its ingredients.
 * It also means there is no foreign key to the ingredient. Deleting an
 * ingredient food leaves the recipe's stored totals intact, and the builder
 * shows the line as missing rather than quietly dropping it.
 *
 * The recipe side does cascade: delete the recipe food and its lines go too.
 */
@Entity(
    tableName = "recipe_components",
    foreignKeys = [
        ForeignKey(
            entity = FoodEntity::class,
            parentColumns = ["id"],
            childColumns = ["recipe_food_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["recipe_food_id"])],
)
data class RecipeComponentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "recipe_food_id") val recipeFoodId: Long,
    @ColumnInfo(name = "ingredient_uuid") val ingredientUuid: String,
    val grams: Double,
    /** How the amount was picked, e.g. "2 × Medium", or "" for plain grams. */
    @ColumnInfo(name = "amount_label") val amountLabel: String = "",
    @ColumnInfo(name = "sort_index") val sortIndex: Int = 0,
)

@Dao
interface RecipeDao {
    @Query("SELECT * FROM recipe_components WHERE recipe_food_id = :recipeId ORDER BY sort_index ASC")
    suspend fun componentsFor(recipeId: Long): List<RecipeComponentEntity>

    @Query("SELECT * FROM recipe_components ORDER BY recipe_food_id ASC, sort_index ASC")
    suspend fun getAll(): List<RecipeComponentEntity>

    @Insert
    suspend fun insertAll(components: List<RecipeComponentEntity>)

    @Query("DELETE FROM recipe_components WHERE recipe_food_id = :recipeId")
    suspend fun deleteFor(recipeId: Long)
}
