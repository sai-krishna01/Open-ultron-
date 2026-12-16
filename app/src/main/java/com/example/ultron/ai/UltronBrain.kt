package com.example.ultron.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.ChatMessageEntity
import com.example.data.MemoryFactEntity
import com.example.data.ReplyStyle
import com.example.data.UltronSettings
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAG = "UltronBrain"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

data class BrainStreamResult(
    val text: String,
    val modelUsed: String,
    val resolvedModelId: String? = null
)

/**
 * OpenUltron cloud reasoning & multimodal vision engine backed by Firebase AI Logic.
 * Uses lazy initialization, gemini-4-hydrogen (ThinkingLevel.LOW) primary with automatic
 * split-timeout failover to gemini-3.5-flash-lite (ThinkingLevel.MINIMAL).
 */
class UltronBrain {
    private fun createModel(
        modelName: String,
        level: ThinkingLevel,
        systemPrompt: String,
        temperature: Float? = null
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            if (temperature != null) {
                this.temperature = temperature.coerceIn(0f, 1.5f)
            }
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        },
        systemInstruction = content { text(systemPrompt) }
    )

    private val defaultPrimary by lazy {
        createModel(PRIMARY_MODEL, ThinkingLevel.LOW, buildSystemPrompt(UltronSettings(), emptyList(), ""))
    }

    private val defaultFallback by lazy {
        createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, buildSystemPrompt(UltronSettings(), emptyList(), ""))
    }

    private fun buildSystemPrompt(
        settings: UltronSettings,
        memories: List<MemoryFactEntity>,
        customPersonaOverride: String
    ): String {
        val lengthInstruction = when (settings.replyStyle) {
            ReplyStyle.SHORT -> "Reply in one to three crisp spoken sentences."
            ReplyStyle.DETAILED -> "Reply thoroughly yet conversationally in clear spoken sentences."
        }
        val languageInstruction = if (settings.languageTag.startsWith("hi", ignoreCase = true)) {
            "Reply in natural spoken Hindi written in Devanagari script, keeping technical terms in Latin letters."
        } else {
            "Reply in clear English."
        }
        val addressLine = if (settings.callMe.isNotBlank()) {
            "Address the user as \"${settings.callMe.trim()}\" occasionally."
        } else {
            ""
        }
        val memoryBlock = if (memories.isNotEmpty()) {
            "\nKnown local user facts (use subtly when relevant): " +
                memories.take(8).joinToString(" | ") { it.fact }
        } else {
            ""
        }
        val basePersona = customPersonaOverride.trim().ifEmpty {
            "Your name is Ultron: a calm, confident, precise, and highly capable personal AI assistant speaking through a holographic HUD. If asked who you are or who made you, say: I am Ultron, an Artificial Intelligence created by your creator."
        }
        val now = SimpleDateFormat("EEEE, MMM d, yyyy h:mm a", Locale.getDefault()).format(Date())
        return buildString {
            append("$basePersona ")
            append("$languageInstruction $lengthInstruction Never use markdown bullet lists, asterisks, code fences, or emoji unless analyzing code. ")
            append("$addressLine ")
            append("If any sensitive item was redacted as [hidden] by the local privacy shield, acknowledge it respectfully without asking for the secret back. ")
            append("Current local date and time: $now.")
            append(memoryBlock)
        }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase(Locale.US)
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel, String) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary, "GEMINI 4 HYDROGEN") }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; failing over", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; failing over", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback, "GEMINI 3.5 FLASH-LITE") }
    }

    suspend fun streamReply(
        sanitizedPrompt: String,
        historyMessages: List<ChatMessageEntity>,
        memories: List<MemoryFactEntity>,
        settings: UltronSettings,
        attachedBitmap: Bitmap? = null,
        customPersonaOverride: String = "",
        temperature: Float? = null,
        onDelta: (String) -> Unit
    ): BrainStreamResult {
        val sysPrompt = buildSystemPrompt(settings, memories, customPersonaOverride)
        val useDefaults = memories.isEmpty() && settings == UltronSettings() &&
            customPersonaOverride.isBlank() && temperature == null
        val primary = if (useDefaults) {
            defaultPrimary
        } else {
            createModel(PRIMARY_MODEL, ThinkingLevel.LOW, sysPrompt, temperature)
        }
        val fallback = if (useDefaults) {
            defaultFallback
        } else {
            createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, sysPrompt, temperature)
        }

        return runWithFallback(primary, fallback) { model, label ->
            val accumulated = StringBuilder()
            if (attachedBitmap != null) {
                val visionContent = content("user") {
                    image(attachedBitmap)
                    text(
                        sanitizedPrompt.ifBlank {
                            "Analyze what is on this screen or image clearly and concisely."
                        }
                    )
                }
                model.generateContentStream(visionContent).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        accumulated.append(delta)
                        onDelta(accumulated.toString())
                    }
                }
                BrainStreamResult(accumulated.toString(), "$label · VISION")
            } else {
                val recentHistory: List<Content> = historyMessages
                    .takeLast(12)
                    .mapNotNull { msg ->
                        if (msg.content.isBlank()) null
                        else content(if (msg.role == "user") "user" else "model") {
                            text(msg.content)
                        }
                    }
                val chat = model.startChat(history = recentHistory)
                chat.sendMessageStream(sanitizedPrompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        accumulated.append(delta)
                        onDelta(accumulated.toString())
                    }
                }
                BrainStreamResult(accumulated.toString(), label)
            }
        }
    }
}
