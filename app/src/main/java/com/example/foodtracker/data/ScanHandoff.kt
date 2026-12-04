package com.example.foodtracker.data

import com.example.foodtracker.data.db.FoodEntity

/**
 * What a barcode scan resolved to, on its way to the Add Food form.
 *
 * Exactly one of [product] / [cached] is set, mirroring [BarcodeLookup]:
 * a fresh hit still carries both nutrition bases, a cached row is already
 * normalised to per-100 g.
 *
 * @param basis the basis the form should open on — the source's own best
 *        guess ([BarcodeProduct.defaultBasis]), still the user's to change.
 */
data class ScannedProduct(
    val product: BarcodeProduct? = null,
    val cached: FoodEntity? = null,
    val source: BarcodeSource? = null,
    val basis: NutritionBasis = NutritionBasis.Per100g,
)

/**
 * Carries a resolved scan from the scanner to the Add Food form.
 *
 * **Why not the route.** A scan is not navigation state: it is a sizeable
 * object with two nutrition bases and a serving, it is meaningless on the
 * second read, and putting it in a [androidx.navigation.NavBackStackEntry]
 * would serialise it into the back stack where a process restart would
 * faithfully restore a product the user has long since dealt with. The route
 * carries the barcode — the one part that is genuinely an identifier — and the
 * form falls back to an empty form keyed by that barcode if this is gone.
 *
 * Deliberately *not* a database write. [FoodRepository.commitBarcodeProduct]
 * still happens when the user saves, so backing out of the form leaves no row
 * behind, which is the rule the barcode flow has always kept.
 *
 * Single producer, single consumer, main thread only: the scanner puts one
 * down as it navigates, the form takes it as it opens.
 */
class ScanHandoff {
    private var pending: ScannedProduct? = null

    fun put(scan: ScannedProduct) {
        pending = scan
    }

    /** The pending scan, cleared. Null when there is none, or it was already taken. */
    fun take(): ScannedProduct? = pending.also { pending = null }
}
