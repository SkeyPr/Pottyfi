package com.pottyfi.shared.data.ai

import com.pottyfi.shared.data.groq.ChatMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface ChatEntry {
    val id: Long

    data class User(override val id: Long, val text: String) : ChatEntry
    data class Assistant(override val id: Long, val text: String) : ChatEntry
    data class Error(override val id: Long, val text: String) : ChatEntry

    /** A tool call, shown live so a claimed action without a real call is visible. */
    data class Tool(
        override val id: Long,
        val callId: String,
        val name: String,
        val arguments: String,
        val running: Boolean = true,
        val result: String? = null,
        val ok: Boolean = true,
    ) : ChatEntry
}

data class ChatUiState(
    val entries: List<ChatEntry> = emptyList(),
    val input: String = "",
    val thinking: Boolean = false,
    val hasKey: Boolean = true,
    /**
     * Messages typed while a turn was still running, in the order they will be sent.
     * A download turn can hold the assistant for minutes, and losing the thought you
     * had in the meantime is worse than waiting for the answer.
     */
    val queued: List<String> = emptyList(),
) {
    // Deliberately not gated on `thinking`: sending mid-turn enqueues instead of
    // being refused, so there is no reason to grey the button out.
    val canSend: Boolean get() = input.isNotBlank()
}

/**
 * The conversation, owned by the application rather than by a screen.
 *
 * This used to live in ChatViewModel and run on viewModelScope, which meant a turn in
 * flight was tied to the chat screen being on screen: leaving the tab or backing out of
 * the app cancelled the Groq call mid-request and surfaced as a failed turn. A reply can
 * take twenty seconds and several tool calls, which is exactly long enough to want to go
 * look at something else. The scope here is never cancelled, so the turn finishes and the
 * answer is waiting whenever the screen comes back.
 */
class ChatSession(
    private val agent: Agent,
    private val store: ChatHistoryStore,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(ChatUiState(hasKey = agent.hasKey))
    val state: StateFlow<ChatUiState> = _state.asStateFlow()

    /** Plain-text turns only; tool traffic never crosses a turn boundary. */
    private val history = mutableListOf<ChatMessage>()
    private var nextId = 0L
    private var running: Job? = null

    /** Messages typed while a turn was in flight, sent one at a time as it drains. */
    private val pending = mutableListOf<String>()

    init {
        restore()
    }

    private fun restore() {
        val saved = store.load() ?: return
        val entries = saved.entries.mapNotNull { stored ->
            when (stored.kind) {
                "user" -> ChatEntry.User(nextId++, stored.text)
                "assistant" -> ChatEntry.Assistant(nextId++, stored.text)
                "error" -> ChatEntry.Error(nextId++, stored.text)
                "tool" -> ChatEntry.Tool(
                    id = nextId++,
                    callId = stored.callId,
                    name = stored.name,
                    arguments = stored.arguments,
                    // Anything still "running" when the app died is finished as far as
                    // this session is concerned.
                    running = false,
                    result = stored.result,
                    ok = stored.ok,
                )
                else -> null
            }
        }
        history += saved.history.map { ChatMessage(role = it.kind, content = it.text) }
        _state.update { it.copy(entries = entries) }
    }

    private fun persist() {
        store.save(
            StoredChat(
                entries = _state.value.entries.map { entry ->
                    when (entry) {
                        is ChatEntry.User -> StoredChatEntry(kind = "user", text = entry.text)
                        is ChatEntry.Assistant -> StoredChatEntry(kind = "assistant", text = entry.text)
                        is ChatEntry.Error -> StoredChatEntry(kind = "error", text = entry.text)
                        is ChatEntry.Tool -> StoredChatEntry(
                            kind = "tool",
                            callId = entry.callId,
                            name = entry.name,
                            arguments = entry.arguments,
                            result = entry.result,
                            ok = entry.ok,
                        )
                    }
                },
                history = history.map { StoredChatEntry(kind = it.role, text = it.content.orEmpty()) },
            )
        )
    }

    fun onInputChange(text: String) = _state.update { it.copy(input = text) }

    /**
     * Send now, or line the message up behind the turn already running.
     *
     * Typing used to be blocked outright while the assistant worked, which is the worst
     * possible moment to be locked out: a turn that downloads an album holds the input
     * for minutes.
     */
    fun send(preset: String? = null) {
        val text = (preset ?: _state.value.input).trim()
        if (text.isEmpty()) return

        if (_state.value.thinking) {
            pending += text
            _state.update { it.copy(input = "", queued = pending.toList()) }
            return
        }
        dispatch(text)
    }

    /** Drop a queued message that has not been sent yet. */
    fun unqueue(index: Int) {
        if (index !in pending.indices) return
        pending.removeAt(index)
        _state.update { it.copy(queued = pending.toList()) }
    }

    private fun dispatch(text: String) {
        add(ChatEntry.User(nextId++, text))
        _state.update { it.copy(input = "", thinking = true) }

        running = scope.launch {
            var replyText: String? = null
            agent.run(text, history.toList()) { event ->
                if (event is AgentEvent.Reply) replyText = event.text
                handle(event)
            }
            // Only a turn that actually finished gets remembered. A failed turn (rate
            // limit, network drop) must not leave an unanswered request sitting in the
            // model's memory — otherwise the next unrelated message makes it try to
            // retroactively finish every stale request it's ever seen, which is exactly
            // what burns through the rate limit in a cascade.
            if (replyText != null) {
                history += ChatMessage(role = "user", content = text)
                history += ChatMessage(role = "assistant", content = replyText)
            }
            _state.update { it.copy(thinking = false) }
            persist()

            // Then take whatever was typed while this turn was busy. One at a time, in
            // order, so each reply still has the previous exchange in its history.
            val next = if (pending.isNotEmpty()) pending.removeAt(0) else null
            _state.update { it.copy(queued = pending.toList()) }
            if (next != null) dispatch(next)
        }
    }

    fun clear() {
        running?.cancel()
        running = null
        history.clear()
        pending.clear()
        _state.update { it.copy(entries = emptyList(), thinking = false, queued = emptyList()) }
        store.clear()
    }

    private fun handle(event: AgentEvent) {
        when (event) {
            is AgentEvent.ToolStarted ->
                add(ChatEntry.Tool(nextId++, event.callId, event.name, event.arguments))

            is AgentEvent.ToolFinished -> _state.update { state ->
                state.copy(
                    entries = state.entries.map { entry ->
                        if (entry is ChatEntry.Tool && entry.callId == event.callId) {
                            entry.copy(running = false, result = event.result, ok = event.ok)
                        } else {
                            entry
                        }
                    }
                )
            }

            is AgentEvent.Reply -> {
                // The history append happens in send(), after this whole turn is known to
                // have succeeded — see the comment there for why.
                add(ChatEntry.Assistant(nextId++, event.text))
            }

            is AgentEvent.Failed -> add(ChatEntry.Error(nextId++, event.message))
        }
    }

    private fun add(entry: ChatEntry) =
        _state.update { it.copy(entries = it.entries + entry) }
}
