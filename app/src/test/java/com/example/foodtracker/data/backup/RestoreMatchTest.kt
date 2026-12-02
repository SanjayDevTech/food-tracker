package com.example.foodtracker.data.backup

import com.example.foodtracker.data.db.FoodEntity
import com.example.foodtracker.data.db.IndianFoodSeed
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RestoreMatchTest {

    private val base = IndianFoodSeed.ALL.first()

    private fun local(id: Long, uuid: String, name: String, barcode: String? = null) =
        base.copy(id = id, clientUuid = uuid, name = name, brand = null, barcode = barcode, isCustom = true)

    private fun snap(uuid: String?, name: String, barcode: String? = null) =
        FoodSnapshot(id = 99, clientUuid = uuid, name = name, category = "Other",
            servingGrams = 100.0, servingLabel = "100 g", barcode = barcode, isCustom = true)

    private fun match(food: FoodSnapshot, locals: List<FoodEntity>) = runBlocking {
        findExistingCustom(
            food,
            byUuid = { u -> locals.firstOrNull { it.clientUuid == u } },
            byBarcode = { b -> locals.firstOrNull { it.barcode == b } },
            allCustoms = { locals },
        )
    }

    @Test fun sameNameDifferentUuidIsInsertedNotMerged() {
        // A recipe and its duplicate: one restored already, the other must not land on it.
        val locals = listOf(local(1, "uuid-a", "Egg Omelette"))
        assertNull(match(snap("uuid-b", "Egg Omelette"), locals))
    }

    @Test fun uuidMatchWins() {
        val locals = listOf(local(1, "uuid-a", "Renamed"), local(2, "uuid-x", "Egg Omelette"))
        assertEquals(1L, match(snap("uuid-a", "Egg Omelette"), locals)?.id)
    }

    @Test fun barcodeMatchesEvenWithANewUuid() {
        val locals = listOf(local(3, "uuid-a", "Biscuits", barcode = "890123"))
        assertEquals(3L, match(snap("uuid-new", "Biscuits", "890123"), locals)?.id)
    }

    @Test fun preUuidBackupsStillMatchByName() {
        val locals = listOf(local(4, "uuid-a", "egg omelette"))
        assertEquals(4L, match(snap(null, "Egg Omelette"), locals)?.id)
    }
}
