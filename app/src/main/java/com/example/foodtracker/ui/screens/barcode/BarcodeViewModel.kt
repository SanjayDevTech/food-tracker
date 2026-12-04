package com.example.foodtracker.ui.screens.barcode

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.foodtracker.data.BarcodeProduct
import com.example.foodtracker.data.BarcodeSource
import com.example.foodtracker.data.FoodRepository
import com.example.foodtracker.data.NutritionBasis
import com.example.foodtracker.data.ScannedProduct
import com.example.foodtracker.data.db.FoodEntity
import com.example.foodtracker.util.DateUtil
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class BarcodeUiState(
    val scanning: Boolean = true,
    val lastBarcode: String? = null,
    /** Fresh hit from OFF/USDA — both bases available, user picks via [basis]. */
    val product: BarcodeProduct? = null,
    /** Stale cached row from the local DB; shown only when every online source missed. */
    val cached: FoodEntity? = null,
    val resolvedSource: BarcodeSource? = null,
    val notFound: Boolean = false,
    val error: String? = null,
    val isLoading: Boolean = false,
) {
    /** True once a scan has produced something to log. */
    val resolved: Boolean get() = product != null || cached != null
}

class BarcodeViewModel(
    private val repository: FoodRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(BarcodeUiState())
    val state: StateFlow<BarcodeUiState> = _state.asStateFlow()

    /**
     * The code just dismissed, ignored while it stays in front of the camera.
     * Dismissing a result with the packet still in frame used to read it
     * again at once and reopen the sheet you had just closed.
     */
    private var suppressCode: String? = null
    private var suppressSeenAtNanos = 0L

    /**
     * A code read by the camera, or typed in ([manual]). A typed code is
     * always looked up; a camera read of the code just dismissed is ignored
     * until the camera has gone [SUPPRESS_NANOS] without seeing it.
     */
    fun onBarcode(barcode: String, manual: Boolean = false) {
        if (!_state.value.scanning) return
        if (!manual && barcode == suppressCode) {
            val now = System.nanoTime()
            val stillInFrame = now - suppressSeenAtNanos < SUPPRESS_NANOS
            suppressSeenAtNanos = now
            if (stillInFrame) return
        }
        suppressCode = null
        _state.update {
            it.copy(
                scanning = false,
                lastBarcode = barcode,
                isLoading = true,
                error = null,
                notFound = false,
            )
        }
        viewModelScope.launch {
            try {
                val lookup = repository.fetchByBarcode(barcode)
                when {
                    lookup.product != null -> _state.update {
                        it.copy(
                            isLoading = false,
                            product = lookup.product,
                            cached = null,
                            resolvedSource = lookup.source,
                        )
                    }
                    lookup.cached != null -> _state.update {
                        it.copy(
                            isLoading = false,
                            product = null,
                            cached = lookup.cached,
                            resolvedSource = lookup.source,
                        )
                    }
                    else -> _state.update { it.copy(isLoading = false, notFound = true) }
                }
            } catch (e: Exception) {
                _state.update { it.copy(isLoading = false, error = e.message ?: "Lookup failed") }
            }
        }
    }

    /** Back to scanning, ignoring the code just dismissed while it stays in view. */
    fun retry() {
        suppressCode = _state.value.lastBarcode
        suppressSeenAtNanos = System.nanoTime()
        _state.update { BarcodeUiState() }
    }

    /** Look the same code up again: the Retry after a failed lookup. */
    fun retryLookup() {
        val code = _state.value.lastBarcode ?: return retry()
        _state.update { BarcodeUiState() }
        onBarcode(code, manual = true)
    }

    private companion object {
        const val SUPPRESS_NANOS = 1_500_000_000L
    }

    /**
     * The resolved scan, ready to hand to the Add Food form.
     *
     * The basis is the source's own best guess rather than a user choice: the
     * picking happens on the form now, next to the figures it reprices, which
     * is the only place both are visible at once.
     */
    fun resolvedScan(): ScannedProduct? {
        val s = _state.value
        if (!s.resolved) return null
        return ScannedProduct(
            product = s.product,
            cached = s.cached,
            source = s.resolvedSource,
            basis = s.product?.defaultBasis ?: NutritionBasis.Per100g,
        )
    }
}
