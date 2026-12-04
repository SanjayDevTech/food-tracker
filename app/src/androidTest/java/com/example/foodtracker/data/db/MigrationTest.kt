package com.example.foodtracker.data.db

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Every migration we can replay, run against a database with a user's row in it.
 *
 * The point is not that the ALTERs are syntactically valid — Room's own schema
 * check catches that on open. It is that **the user's data is still there
 * afterwards**, which is the failure that actually happened here once
 * (`e4fb1e4`, "Stop a forgotten migration from wiping the user's logs").
 *
 * Only 13 and up can be tested: `exportSchema` was turned on at v13, and
 * [MigrationTestHelper] needs the starting version's JSON to create the old
 * database. Older migrations stay untested, which is the cost of having turned
 * export on late; everything from here forward is covered the moment its
 * schema is exported.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java,
    )

    /** A food and a log row pointing at it, in v13 shape. */
    private fun seedV13(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        val nutrientCols = listOf(
            "calories", "carbs", "sugar", "fiber", "protein", "fat", "saturated_fat",
            "omega3", "cholesterol", "sodium", "calcium", "iron", "magnesium", "potassium",
            "zinc", "phosphorus", "selenium", "copper", "manganese", "vitamin_a", "vitamin_c",
            "vitamin_d", "vitamin_e", "vitamin_k", "vitamin_b12", "folate", "vitamin_b1",
            "vitamin_b2", "vitamin_b3", "vitamin_b6", "soluble_fiber", "insoluble_fiber",
            "essential_amino_acids", "leucine", "oil_grams",
        )
        val cols = listOf(
            "id", "client_uuid", "name", "category", "serving_grams", "serving_label",
            "serving_variants", "is_custom",
        ) + nutrientCols + listOf("oil_default", "style_options")
        val values = listOf(
            "1", "'uuid-idli'", "'Idli'", "'Breakfast'", "35.0", "'1 idli (35 g)'", "'[]'", "0",
        ) + nutrientCols.mapIndexed { i, _ -> if (i == 0) "46.0" else "1.0" } +
            listOf("''", "'[]'")
        db.execSQL("INSERT INTO foods (${cols.joinToString()}) VALUES (${values.joinToString()})")
        db.execSQL(
            "INSERT INTO food_log (id, food_id, date_epoch_day, meal_type, servings, grams, logged_at_millis) " +
                "VALUES (1, 1, 20000, 'Breakfast', 1.0, 35.0, 1700000000000)"
        )
    }

    @Test
    fun migrate13To14_keepsTheUsersRows() {
        helper.createDatabase(DB, 13).use { seedV13(it) }
        helper.runMigrationsAndValidate(DB, 14, true, AppDatabase.MIGRATION_13_14).use { db ->
            db.query("SELECT name, choline FROM foods WHERE id = 1").use { c ->
                assertTrue("the food row is gone", c.moveToFirst())
                assertEquals("Idli", c.getString(0))
                assertEquals("choline should default to 0", 0.0, c.getDouble(1), 0.0001)
            }
        }
    }

    @Test
    fun migrate14To15_keepsTheUsersRows() {
        helper.createDatabase(DB, 13).use { seedV13(it) }
        helper.runMigrationsAndValidate(
            DB, 15, true, AppDatabase.MIGRATION_13_14, AppDatabase.MIGRATION_14_15,
        ).use { db ->
            db.query("SELECT sugar, freeSugar FROM foods WHERE id = 1").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("total sugar must survive", 1.0, c.getDouble(0), 0.0001)
                assertEquals("free sugar starts at 0", 0.0, c.getDouble(1), 0.0001)
            }
        }
    }

    /**
     * The whole exported chain at once, which is what a user actually runs.
     *
     * v15 -> v16 writes the `recipe_components` DDL by hand, so this also
     * proves that hand-written table matches what Room generates — the
     * `validateDroppedTableColumns = true` argument makes the helper compare
     * the migrated schema against the exported one and fail on any difference,
     * index names included.
     */
    @Test
    fun migrateAllExported_keepsFoodAndLog() {
        helper.createDatabase(DB, 13).use { seedV13(it) }
        helper.runMigrationsAndValidate(
            DB, 16, true,
            AppDatabase.MIGRATION_13_14,
            AppDatabase.MIGRATION_14_15,
            AppDatabase.MIGRATION_15_16,
        ).use { db ->
            db.query("SELECT COUNT(*) FROM food_log WHERE food_id = 1").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("the log entry must survive every migration", 1, c.getInt(0))
            }
            db.query("SELECT recipe_servings, recipe_cooked_grams FROM foods WHERE id = 1").use { c ->
                assertTrue(c.moveToFirst())
                assertTrue("a plain food is not a recipe", c.isNull(0) && c.isNull(1))
            }
            // The new table exists and is empty, rather than existing only in the DDL.
            db.query("SELECT COUNT(*) FROM recipe_components").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(0, c.getInt(0))
            }
        }
    }

    private companion object {
        const val DB = "migration-test.db"
    }
}
