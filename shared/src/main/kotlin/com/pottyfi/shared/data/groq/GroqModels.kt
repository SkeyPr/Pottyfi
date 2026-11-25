package com.pottyfi.shared.data.groq

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/**
 * Groq speaks the OpenAI chat-completions shape, so if Groq ever changes only the base
 * URL and model string need to move — none of this does.
 */
@Serializable
data class ChatMessage(
    val role: String,
    val content: String? = null,
    @SerialName("tool_calls") val toolCalls: List<ToolCall>? = null,
    @SerialName("tool_call_id") val toolCallId: String? = null,
    val name: String? = null,
)

@Serializable
data class ToolCall(
    val id: String = "",
    val type: String = "function",
    val function: FunctionCall,
)

@Serializable
data class FunctionCall(
    val name: String = "",
    /** Raw JSON, as a string — the model can and does emit malformed args. */
    val arguments: String = "{}",
)

@Serializable
data class ToolDefinition(
    val type: String = "function",
    val function: FunctionSpec,
)

@Serializable
data class FunctionSpec(
    val name: String,
    val description: String,
    val parameters: JsonObject,
)

@Serializable
data class ChatRequest(
    val model: String,
    val messages: List<ChatMessage>,
    val tools: List<ToolDefinition>? = null,
    @SerialName("tool_choice") val toolChoice: String? = null,
    val temperature: Double = 0.6,
    // gpt-oss-120b is a reasoning model: its private reasoning is billed against this same
    // budget, so too low a cap can consume it all and return empty content.
    @SerialName("max_tokens") val maxTokens: Int = 2500,
)

@Serializable
data class ChatResponse(
    val choices: List<Choice> = emptyList(),
    val error: GroqError? = null,
)

@Serializable
data class Choice(
    val message: ChatMessage,
    @SerialName("finish_reason") val finishReason: String? = null,
)

@Serializable
data class GroqError(
    val message: String = "",
    val type: String? = null,
    val code: String? = null,
)
