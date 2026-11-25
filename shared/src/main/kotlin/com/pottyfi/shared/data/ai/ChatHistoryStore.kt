package com.pottyfi.shared.data.ai

import com.pottyfi.shared.subsonic.SharedLog
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/** One line of the transcript, in a form that survives a restart. */
@Serializable
data class StoredChatEntry(
    val kind: String,
    val text: String = "",
    val callId: String = "",
    val name: String = "",
    val arguments: String = "",
    val result: String? = null,
    val ok: Boolean = true,
)

@Serializable
data class StoredChat(
    val entries: List<StoredChatEntry> = emptyList(),
    /** Plain-text turns replayed as model context. Never tool traffic — see Agent. */
    val history: List<StoredChatEntry> = emptyList(),
)

/**
 * Keeps the conversation across app restarts. Trimmed on write so the file cannot grow
 * without bound.
 */
class ChatHistoryStore(dataDir: File) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val file = File(dataDir, "chat-history.json")

    fun save(chat: StoredChat) {
        runCatching {
            file.writeText(
                json.encodeToString(
                    StoredChat.serializer(),
                    chat.copy(
                        entries = chat.entries.takeLast(MAX_ENTRIES),
                        history = chat.history.takeLast(MAX_HISTORY),
                    ),
                )
            )
        }.onFailure { SharedLog.w(TAG, "Couldn't save chat: ${it.message}") }
    }

    fun load(): StoredChat? {
        if (!file.exists()) return null
        return runCatching { json.decodeFromString(StoredChat.serializer(), file.readText()) }.getOrNull()
    }

    fun clear() {
        runCatching { file.delete() }
    }

    private companion object {
        const val TAG = "ChatHistoryStore"
        const val MAX_ENTRIES = 200
        /** Must be >= Agent.MAX_HISTORY, or restarting the app silently shrinks memory. */
        const val MAX_HISTORY = 60
    }
}
