package com.pottyfi.desktop.ui

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import java.util.concurrent.atomic.AtomicInteger

/**
 * Whether a text field has focus, so the window knows if Space means "type a space"
 * or "play/pause".
 *
 * Space is taken by the window before any control sees it, because a clicked button
 * keeps keyboard focus and Space then "clicks" it again - press previous, press Space,
 * and you got the track before that instead of a pause. Text fields are the one place
 * Space has to get through, and they say so by wearing [TypingTarget].
 */
object Typing {
    private val focused = AtomicInteger(0)
    val active: Boolean get() = focused.get() > 0
    internal fun changed(nowFocused: Boolean) {
        if (nowFocused) focused.incrementAndGet() else focused.updateAndGet { (it - 1).coerceAtLeast(0) }
    }
}

/** Put on every text field's modifier. */
val TypingTarget: Modifier = Modifier.composed {
    val state = remember { booleanArrayOf(false) }
    DisposableEffect(Unit) {
        onDispose {
            if (state[0]) {
                state[0] = false
                Typing.changed(false)
            }
        }
    }
    Modifier.onFocusChanged { focus ->
        if (focus.hasFocus != state[0]) {
            state[0] = focus.hasFocus
            Typing.changed(focus.hasFocus)
        }
    }
}
