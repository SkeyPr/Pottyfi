package com.pottyfi.shared.data.groq

import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import com.pottyfi.shared.Secrets
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import java.util.concurrent.TimeUnit

interface GroqService {
    @POST("chat/completions")
    suspend fun chat(
        @Header("Authorization") authorization: String,
        @Body request: ChatRequest,
    ): ChatResponse
}

class GroqClient(okHttpClient: OkHttpClient) {

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
        isLenient = true
    }

    private val service: GroqService = Retrofit.Builder()
        .baseUrl(BASE_URL)
        .client(
            okHttpClient.newBuilder()
                .connectTimeout(20, TimeUnit.SECONDS)
                // Tool-calling rounds against a 120B model are not fast.
                .readTimeout(90, TimeUnit.SECONDS)
                .build()
        )
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(GroqService::class.java)

    val hasKey: Boolean get() = Secrets.groqApiKey.isNotBlank()

    /**
     * Tries [MODEL] first. Groq's free-tier rate limits are per model, not per account, so
     * a 30/min hit on the primary model still leaves the fallback's bucket untouched — that
     * clears the problem in one request instead of waiting out a window that may still be
     * empty when the wait is over.
     */
    suspend fun chat(
        messages: List<ChatMessage>,
        tools: List<ToolDefinition>,
    ): Result<ChatMessage> {
        var current = messages

        repeat(MAX_SHRINKS) {
            val primary = chatOnce(current, tools, MODEL)
            if (primary.isSuccess) return primary
            val primaryError = primary.exceptionOrNull()

            // The fallback has a smaller per-minute budget than the primary, so a payload
            // the primary already rejected as too large cannot fit there either. Shrink
            // instead of burning a request proving it.
            if (primaryError is TooLarge) {
                val trimmed = trimOldest(current) ?: return tooLargeFailure()
                current = trimmed
                return@repeat
            }
            if (primaryError !is RateLimited && primaryError !is ModelMissing) return primary

            val fallback = chatOnce(current, tools, FALLBACK_MODEL)
            if (fallback.isSuccess) return fallback
            val fallbackError = fallback.exceptionOrNull()

            if (fallbackError is TooLarge) {
                val trimmed = trimOldest(current) ?: return tooLargeFailure()
                current = trimmed
                return@repeat
            }
            if (fallbackError is RateLimited) {
                // The limit that bites here is tokens-per-minute, not requests, and every
                // round re-sends the whole conversation plus all tool definitions. A
                // shorter payload can still fit the remaining budget, so shrink and try
                // once more before telling the user to wait.
                val trimmed = trimOldest(current)
                if (trimmed != null) {
                    delay(RETRY_DELAY_MS)
                    current = trimmed
                    return@repeat
                }
                return Result.failure(
                    IllegalStateException("Both Groq models are rate-limited right now. Give it about a minute and try again.")
                )
            }
            // Both ids dead is a configuration problem, not something waiting fixes, so
            // say exactly that instead of a raw 404 the user cannot act on.
            if (fallbackError is ModelMissing) {
                if (primaryError is ModelMissing) {
                    return Result.failure(
                        IllegalStateException(
                            "Groq no longer serves either model this app is built with " +
                                "($MODEL, $FALLBACK_MODEL). The app needs a new model id."
                        )
                    )
                }
                // Only the fallback is gone: wait out the primary's window and use it.
                delay(RETRY_DELAY_MS)
                return@repeat
            }
            return fallback
        }
        return tooLargeFailure()
    }

    private fun tooLargeFailure(): Result<ChatMessage> = Result.failure(
        IllegalStateException(
            "This chat has grown past Groq's per-minute token limit. Tap Clear to start a fresh conversation."
        )
    )

    /**
     * Drop the oldest turns so an over-budget request can be retried smaller.
     *
     * Returns null when there is nothing left worth dropping. The system prompt always
     * survives, and the window never begins on a `tool` message — a tool result is only
     * valid directly after the assistant message that asked for it, so an orphaned one
     * makes the whole request invalid.
     */
    private fun trimOldest(messages: List<ChatMessage>): List<ChatMessage>? {
        if (messages.size <= 3) return null
        val system = messages.first()
        var rest = messages.drop(1).drop(maxOf(2, (messages.size - 1) / 3))
        while (rest.isNotEmpty() && rest.first().role == "tool") rest = rest.drop(1)
        if (rest.isEmpty()) return null
        return listOf(system) + rest
    }

    /** Internal-only: lets [chat] tell "still rate limited, try the other model" apart from a hard error. */
    private class RateLimited(message: String) : Exception(message)

    /** Internal-only: HTTP 413 — over the model's tokens-per-minute budget, so retry smaller. */
    private class TooLarge(message: String) : Exception(message)

    /** Internal-only: the model id no longer exists on Groq, so try the other one. */
    private class ModelMissing(message: String) : Exception(message)

    /**
     * How long Groq says to wait. The `retry-after` header is seconds; some responses only
     * carry the delay in the error text ("try again in 8.5s"), so both are read. Capped so
     * a long window never hangs the UI - the caller falls through to the other model.
     */
    private fun retryAfterMs(e: HttpException): Long {
        val header = e.response()?.headers()?.get("retry-after")?.trim()
        header?.toDoubleOrNull()?.let { secs ->
            if (secs > 0) return (secs * 1000).toLong().coerceAtMost(MAX_RETRY_WAIT_MS)
        }
        val body = runCatching { e.response()?.errorBody()?.string() }.getOrNull().orEmpty()
        Regex("""try again in ([0-9.]+)s""").find(body)?.groupValues?.get(1)
            ?.toDoubleOrNull()?.let { secs ->
                if (secs > 0) return (secs * 1000).toLong().coerceAtMost(MAX_RETRY_WAIT_MS)
            }
        return RETRY_DELAY_MS
    }

    private suspend fun chatOnce(
        messages: List<ChatMessage>,
        tools: List<ToolDefinition>,
        model: String,
    ): Result<ChatMessage> {
        if (!hasKey) {
            return Result.failure(IllegalStateException("No Groq API key — add GROQ_API_KEY to local.properties and rebuild."))
        }

        // A single question can cost several requests here — one per tool-call round —
        // so even normal use can graze a model's limits. One retry catches the case where
        // the window is about to reset; anything past that falls through to the caller,
        // which tries the other model's separate bucket. The wait itself happens in the
        // 429 branch, which knows how long Groq actually asked for.
        for (attempt in 0..1) {
            try {
                val response = service.chat(
                    authorization = "Bearer ${Secrets.groqApiKey}",
                    request = ChatRequest(
                        model = model,
                        messages = messages,
                        tools = tools.takeIf { it.isNotEmpty() },
                        toolChoice = "auto".takeIf { tools.isNotEmpty() },
                    ),
                )
                response.error?.let { return Result.failure(IllegalStateException(it.message)) }
                val message = response.choices.firstOrNull()?.message
                    ?: return Result.failure(IllegalStateException("Groq returned no choices"))
                return Result.success(message)
            } catch (e: HttpException) {
                if (e.code() == 429) {
                    if (attempt == 0) {
                        // Groq states how long the window has left. Guessing shorter just
                        // burns another request against the same limit.
                        delay(retryAfterMs(e))
                        continue
                    }
                    return Result.failure(RateLimited("$model rate limit"))
                }
                // 413 is Groq's tokens-per-minute ceiling, not a malformed request.
                // Retrying identically always fails; the caller shrinks and comes back.
                if (e.code() == 413) return Result.failure(TooLarge("$model request too large"))
                val detail = runCatching { e.response()?.errorBody()?.string() }.getOrNull().orEmpty()
                // Groq retires and renames models without notice. A dead model id must not
                // be able to end a turn — the caller falls back to one that still exists.
                if (e.code() == 404 || detail.contains("model_not_found")) {
                    return Result.failure(ModelMissing("Groq no longer serves $model"))
                }
                return Result.failure(
                    IllegalStateException(
                        when (e.code()) {
                            401 -> "Groq rejected the API key."
                            else -> "Groq error ${e.code()}${if (detail.isNotBlank()) ": ${detail.take(200)}" else ""}"
                        }
                    )
                )
            } catch (e: Exception) {
                return Result.failure(e)
            }
        }
        return Result.failure(RateLimited("$model rate limit"))
    }

    companion object {
        const val BASE_URL = "https://api.groq.com/openai/v1/"
        const val MODEL = "openai/gpt-oss-120b"
        /**
         * Separate rate-limit bucket from the primary, which is the whole point of the
         * fallback. Was llama-3.3-70b-versatile until Groq decommissioned it on 2026-08-16,
         * then qwen/qwen3.6-27b until that was replaced by qwen3.8-27b — a rename nobody
         * noticed, so every fallback 404'd with model_not_found and killed the whole turn.
         * gpt-oss-20b is the same family as the primary, so tool calling behaves the same,
         * and its 131k context does not repeat qwen's 8000 tokens/min squeeze.
         */
        const val FALLBACK_MODEL = "openai/gpt-oss-20b"

        private const val RETRY_DELAY_MS = 2_500L

        /**
         * How many times a 413 may shrink the history and retry. The fallback model's
         * ceiling is 8000 tokens/min, which a long chat plus 21 tool definitions can
         * exceed on its own, so give it room to get back under.
         */
        private const val MAX_SHRINKS = 3

        /** Longest we will sit on a 429 before trying the other model instead. */
        private const val MAX_RETRY_WAIT_MS = 15_000L
    }
}
