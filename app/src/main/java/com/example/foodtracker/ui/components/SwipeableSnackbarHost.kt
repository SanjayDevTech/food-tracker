package com.example.foodtracker.ui.components

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import com.example.foodtracker.ui.theme.Radius

/**
 * A [SnackbarHost] whose snackbars can be swiped away, either direction.
 *
 * A swipe dismisses the snackbar the same way its timeout would, so the
 * caller's `showSnackbar` returns `Dismissed`: for an undo snackbar that makes
 * the delete final, exactly as letting it time out does.
 */
@Composable
fun SwipeableSnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    SnackbarHost(hostState, modifier) { data ->
        // Fresh state per snackbar, so a swiped one doesn't leave the next
        // one already off-screen.
        val dismissState = key(data) { rememberSwipeToDismissBoxState() }
        LaunchedEffect(dismissState.currentValue) {
            if (dismissState.currentValue != SwipeToDismissBoxValue.Settled) data.dismiss()
        }
        SwipeToDismissBox(
            state = dismissState,
            backgroundContent = {},
        ) {
            Snackbar(
                snackbarData = data,
                shape = RoundedCornerShape(Radius.md),
                containerColor = scheme.inverseSurface,
                contentColor = scheme.inverseOnSurface,
                actionColor = scheme.tertiary,
            )
        }
    }
}
