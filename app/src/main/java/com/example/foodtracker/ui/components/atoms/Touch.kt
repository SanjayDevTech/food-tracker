package com.example.foodtracker.ui.components.atoms

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput

/**
 * Swallows every touch landing on this element, so nothing behind it reacts.
 *
 * A bar drawn over scrolling content only *looks* solid. `background()` paints
 * pixels; it does not claim touches. Compose hit-tests the topmost sibling
 * first, but a subtree with no pointer-input node is not a hit at all, so the
 * tap falls through to the card scrolled underneath — the bar is a window, not
 * a wall.
 *
 * Material3 used to supply this for free, because its app bars were built on
 * `Surface`, which carries an empty `pointerInput` for exactly this purpose.
 * As of 1.5.0-alpha28 they are a plain `Box` instead, and the only pointer
 * handler they install is the drag-to-collapse one, which exists only when a
 * `scrollBehavior` is attached. Nothing here attaches one, so every bar in the
 * app needs this modifier.
 *
 * Nothing is consumed. Being hit is enough to keep the siblings below out of
 * the hit path, and consuming would break the bar's own buttons, which are
 * children of the node this sits on.
 */
fun Modifier.swallowTouches(): Modifier =
    pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
