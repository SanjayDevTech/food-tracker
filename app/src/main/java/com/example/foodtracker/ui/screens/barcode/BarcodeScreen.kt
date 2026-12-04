package com.example.foodtracker.ui.screens.barcode

import com.example.foodtracker.ui.components.rememberPastDayGuard
import com.example.foodtracker.ui.components.ExclusiveButtonGroup
import com.example.foodtracker.ui.components.atoms.AppTextField
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.ScanBarcode
import com.composables.icons.lucide.SearchX
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import com.example.foodtracker.ui.components.atoms.AppModalSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.foodtracker.data.BarcodeProduct
import com.example.foodtracker.data.BarcodeSource
import com.example.foodtracker.data.MealType
import com.example.foodtracker.data.NutritionBasis
import com.example.foodtracker.data.ServingVariant
import com.example.foodtracker.ui.LocalAppContainer
import com.example.foodtracker.ui.appViewModel
import com.example.foodtracker.ui.components.EmptyState
import com.example.foodtracker.ui.components.atoms.AppButton
import com.example.foodtracker.ui.components.atoms.AppOutlinedButton
import com.example.foodtracker.ui.components.atoms.AppTextButton
import com.example.foodtracker.ui.components.atoms.AppTopBar
import com.example.foodtracker.ui.components.atoms.Spinner
import com.example.foodtracker.ui.components.serving.ServingSheet
import com.example.foodtracker.ui.components.serving.isCustomGrams
import com.example.foodtracker.ui.rememberAppHaptics
import com.example.foodtracker.ui.components.atoms.Section
import com.example.foodtracker.ui.theme.AppText
import com.example.foodtracker.ui.theme.Elevation
import com.example.foodtracker.ui.theme.Radius
import com.example.foodtracker.ui.theme.Spacing
import java.time.LocalTime

/**
 * Barcode scanning.
 *
 * **What changed is everything above the camera, and nothing below it.** The
 * CameraX + ML Kit pipeline and `BarcodeScannerView` are out of scope and
 * untouched. What went is the ~200 lines of bespoke panel that sat on top: a
 * serving editor with its own stepper, slider and "will log" line, a 4-way
 * "Add to:" meal row, and an `Add 180 g to Lunch` button — a second dialect for
 * a question the app already has one answer to. A scanned packet now goes into
 * the same serving sheet a dosa does, so logging it is the same three
 * gestures.
 *
 * The one thing the sheet cannot know is which published basis to trust, so
 * that control survives as the sheet's `extraBlock`: OFF and USDA disagree with
 * the printed pack often enough — especially on Indian supplements, where
 * contributors paste the only number they can see into the per-100 g slot —
 * that the user, who is holding the pack, has to be able to say.
 *
 * The camera keeps running through the lookup: the
 * progress line is a small bar at the bottom rather than a spinner over the
 * whole preview, so a mis-scan does not mean waiting for a dead screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BarcodeScreen(
    onBack: () -> Unit,
    /** A packet was identified: hand it to the form. */
    onResolved: (barcode: String) -> Unit,
    /** Nothing matched the code: open the form on the barcode alone. */
    onAddManually: (barcode: String) -> Unit,
) {
    val vm: BarcodeViewModel = appViewModel { BarcodeViewModel(it.repository) }
    val handoff = LocalAppContainer.current.scanHandoff
    val state by vm.state.collectAsStateWithLifecycle()
    val haptics = rememberAppHaptics()
    val context = LocalContext.current

    // A resolved scan leaves immediately for the Add Food form: a packet's
    // figures are contributor-entered and usually macros-only, and this is the
    // one screen where they can be read and corrected before they become a
    // food. The product travels out of band because it is not navigation
    // state — see ScanHandoff.
    LaunchedEffect(state.resolved) {
        if (!state.resolved) return@LaunchedEffect
        haptics.light()
        handoff.put(vm.resolvedScan() ?: return@LaunchedEffect)
        onResolved(state.lastBarcode.orEmpty())
    }

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA)
                    == PackageManager.PERMISSION_GRANTED
        )
    }
    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted -> hasPermission = granted }

    LaunchedEffect(Unit) {
        if (!hasPermission) permLauncher.launch(Manifest.permission.CAMERA)
    }

    var showManualEntry by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = { AppTopBar(title = "Scan barcode", onBack = onBack) },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (!hasPermission) {
                PermissionPrompt(onGrant = { permLauncher.launch(Manifest.permission.CAMERA) })
            } else {
                // Kept mounted through the lookup so the preview never freezes
                // mid-scan, but it only analyses frames while scanning: a
                // decode per frame behind an open sheet was steady CPU drain.
                BarcodeScannerView(
                    onBarcode = { vm.onBarcode(it) },
                    active = state.scanning,
                    modifier = Modifier.fillMaxSize(),
                )
                ScannerOverlay()
            }

            if (hasPermission) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(Spacing.gutter),
                ) {
                    if (state.isLoading) {
                        LookupBar(barcode = state.lastBarcode)
                    } else if (!state.resolved) {
                        // Small, and at the bottom: it is the fallback for a
                        // torn or unreadable label, not the main event. The
                        // keyboard glyph that used to lead the label is gone —
                        // house rule 4 keeps emoji to the food picker's
                        // category discs, and a button is not that.
                        AppOutlinedButton(
                            text = "Enter code manually",
                            onClick = { showManualEntry = true },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }

    if (state.notFound || state.error != null) {
        NotFoundSheet(
            barcode = state.lastBarcode,
            message = state.error,
            onDismiss = vm::retry,
            onRetry = vm::retryLookup,
            onAddManually = { state.lastBarcode?.let(onAddManually) },
        )
    }

    if (showManualEntry) {
        ManualCodeDialog(
            onDismiss = { showManualEntry = false },
            onSubmit = { code ->
                showManualEntry = false
                vm.onBarcode(code, manual = true)
            },
        )
    }
}

@Composable
private fun ScannerOverlay() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .height(220.dp)
                    .fillMaxWidth(0.7f)
                    .clip(RoundedCornerShape(Radius.lg))
                    .background(Color(0x33000000)),
            )
            Spacer(Modifier.height(Spacing.xxl))
            Surface(
                color = Color(0xAA000000),
                shape = RoundedCornerShape(Radius.pill),
            ) {
                Text(
                    "Point at a barcode",
                    color = Color.White,
                    style = AppText.body,
                    modifier = Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s),
                )
            }
        }
    }
}

/**
 * Two lines in a bar, not a spinner over the preview.
 *
 * It was a `surfaceContainerHigh` slab. A panel floating over camera output
 * does need to be opaque — that is the one thing the viewfinder scrims and this
 * bar have in common — but it does not need to be the lightest surface in the
 * app to manage it. Black fill plus the app's hairline gives the same contrast
 * against an arbitrary kitchen counter while framing the panel the way every
 * other panel in the app is framed, so arriving here from the picker does not
 * feel like arriving in a different app.
 */
@Composable
private fun LookupBar(barcode: String?) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(Radius.md),
        border = BorderStroke(Elevation.hairline, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.l, vertical = Spacing.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spinner(size = 18.dp)
            Spacer(Modifier.width(Spacing.m))
            Column {
                Text(
                    "Looking it up…",
                    style = AppText.body,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (barcode != null) {
                    Text(
                        barcode,
                        style = AppText.bodyS,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NotFoundSheet(
    barcode: String?,
    message: String?,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onAddManually: () -> Unit,
) {
    AppModalSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(topStart = Radius.sheet, topEnd = Radius.sheet),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = Spacing.gutter)
                .padding(bottom = Spacing.xxl),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            EmptyState(
                icon = Lucide.SearchX,
                title = if (message == null && barcode.isIndianBarcode()) {
                    "Not in the databases"
                } else {
                    "Product not found"
                },
                message = message ?: notFoundMessage(barcode),
            )
            AppButton(
                text = if (barcode.isIndianBarcode()) "Name it yourself" else "Add manually with this barcode",
                onClick = onAddManually,
                enabled = barcode != null,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(Spacing.s))
            AppOutlinedButton(
                text = "Scan another",
                onClick = onRetry,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * Typing the code is the fallback for a label the camera cannot read — a torn
 * wrapper, a curved tin, a dark kitchen. It is a dialog rather than a screen
 * because it is twelve digits and a button.
 */
@Composable
private fun ManualCodeDialog(onDismiss: () -> Unit, onSubmit: (String) -> Unit) {
    var code by remember { mutableStateOf("") }
    val trimmed = code.trim()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        title = { Text("Enter barcode", style = AppText.titleL) },
        text = {
            AppTextField(
                value = code,
                onValueChange = { entered -> code = entered.filter { it.isDigit() }.take(14) },
                placeholder = { Text("8901234567890") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done,
                ),
                shape = RoundedCornerShape(Radius.md),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            AppButton(
                text = "Look it up",
                onClick = { onSubmit(trimmed) },
                // EAN-8 is the shortest code any of the sources index.
                enabled = trimmed.length >= 8,
            )
        },
        dismissButton = { AppTextButton(text = "Cancel", onClick = onDismiss) },
    )
}

@Composable
private fun PermissionPrompt(onGrant: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(Spacing.gutter),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        EmptyState(
            icon = Lucide.ScanBarcode,
            title = "Camera access needed",
            message = "Scanning reads the barcode on the device. Nothing is recorded, and only the code itself is ever sent to look the product up.",
            action = { AppButton(text = "Allow camera", onClick = onGrant) },
        )
    }
}

/**
 * True for a GS1 India prefix.
 *
 * `890` is the block GS1 assigns to India, so it is on the barcode of nearly
 * every packet bought there. It is a property of where the *number* was
 * issued, not of where the user is, which is exactly what makes it useful
 * here: the two sources this app queries are a European crowd-sourced database
 * and a US government one, and neither has much to say about a `890` code.
 *
 * It does not change what is attempted — both sources are still asked, and
 * sometimes they answer. It changes what a miss is *called*, because
 * "Product not found" reads as a failure the user should retry, and for these
 * codes it is usually a permanent gap in a database on the other side of the
 * world. Naming the packet and letting AI fill it in is the route that works,
 * so the sheet leads with it instead of burying it under a retry.
 */
internal fun String?.isIndianBarcode(): Boolean =
    this != null && length >= 3 && startsWith("890")

/** What a miss means, said differently for a code our sources were never likely to hold. */
internal fun notFoundMessage(barcode: String?): String =
    if (barcode.isIndianBarcode()) {
        "Indian packaged foods are thin in OpenFoodFacts and USDA, so this is a gap in " +
            "their data rather than a bad scan. Name the packet and AI can fill in the " +
            "nutrition from there."
    } else {
        "OpenFoodFacts and USDA both came back empty for ${barcode ?: "this code"}."
    }
