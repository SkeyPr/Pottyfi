package com.pottyfi.desktop.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput

/**
 * Calls [onChange] as the pointer enters and leaves.
 *
 * Hover carries most of the affordance on a desktop - there is no long-press and no
 * swipe, so a row has to reveal what it can do by lighting up when you point at it.
 *
 * The lambda is captured once, on purpose: every caller writes into a remembered
 * MutableState whose setter is stable, so re-arming the pointer handler on each
 * recomposition would cost something and buy nothing.
 */
fun Modifier.onHover(onChange: (Boolean) -> Unit): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            when (awaitPointerEvent().type) {
                PointerEventType.Enter -> onChange(true)
                PointerEventType.Exit -> onChange(false)
            }
        }
    }
}
