package com.pottyfi.app.ui.chat

import androidx.lifecycle.ViewModel
import com.pottyfi.app.core.ServiceLocator

/**
 * A window onto [com.pottyfi.shared.data.ai.ChatSession], which is where the conversation and the
 * running turn actually live.
 *
 * Nothing stateful belongs here: this screen leaves composition whenever another tab is
 * selected, and a ViewModel dies with the Activity. A reply takes up to twenty seconds
 * and several tool calls, so tying it to either one cancelled the request the moment the
 * user looked away.
 */
class ChatViewModel : ViewModel() {

    private val session = ServiceLocator.chatSession

    val state = session.state

    fun onInputChange(text: String) = session.onInputChange(text)

    fun send(preset: String? = null) = session.send(preset)

    /** Drop a message that was queued behind the turn in flight. */
    fun unqueue(index: Int) = session.unqueue(index)

    fun clear() = session.clear()
}
