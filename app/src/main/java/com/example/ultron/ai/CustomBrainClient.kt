package com.example.ultron.ai

import android.graphics.Bitmap
import android.util.Base64
import com.example.data.ActiveBrainConfig
import com.example.data.BrainProvider
import com.example.data.ChatMessageEntity
import com.example.data.MemoryFactEntity
import com.example.data.ReplyStyle
import com.example.data.UltronSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

data class BrainTestResult(
    val success: Boolean,
    val message: String,
    val latencyMs: Long
)

/**
 * Streaming OpenAI-compatible Chat Completions client supporting free custom API keys
 * (NVIDIA NIM, OpenRouter :free, Groq, Cerebras, Gemini OpenAI-compat, and local Ollama/OmniRoute).
 * Security: Never logs API keys or Authorization headers; enforces HTTPS for remote endpoints.
 */
class CustomBrainClient {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    fun validateEndpoint(baseUrl: String, provider: BrainProvider): String {
        val trimmed = baseUrl.trim().trimEnd('/')
        val parsed = trimmed.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Invalid endpoint URL. Example: ${provider.defaultBaseUrl}")
        if (parsed.scheme != "https" && !(provider.allowsLocalHttp && parsed.scheme == "http")) {
            throw IllegalArgumentException("HTTPS is required for ${provider.displayName}.")
        }
        return if (trimmed.endsWith("/chat/completions")) {
            trimmed
        } else {
            "$trimmed/chat/completions"
        }
    }

    suspend fun streamReply(
        config: ActiveBrainConfig,
        apiKey: String,
        sanitizedPrompt: String,
        historyMessages: List<ChatMessageEntity>,
        memories: List<MemoryFactEntity>,
        settings: UltronSettings,
        attachedBitmap: Bitmap? = null,
        onDelta: (String) -> Unit
    ): BrainStreamResult = withContext(Dispatchers.IO) {
        if (config.provider.requiresApiKey && apiKey.isBlank()) {
            throw IllegalStateException("Add a free API key for ${config.provider.displayName} in the Brain tab.")
        }
        val endpoint = validateEndpoint(
            config.baseUrl.ifBlank { config.provider.defaultBaseUrl },
            config.provider
        )
        val modelId = config.modelId.ifBlank { config.provider.defaultModel }
        val systemPrompt = buildCustomSystemPrompt(config, settings, memories)

        val messagesArray = JSONArray()
        messagesArray.put(
            JSONObject().apply {
                put("role", "system")
                put("content", systemPrompt)
            }
        )

        historyMessages.takeLast(10).forEach { msg ->
            if (msg.content.isNotBlank()) {
                messagesArray.put(
                    JSONObject().apply {
                        put("role", if (msg.role == "user") "user" else "assistant")
                        put("content", msg.content)
                    }
                )
            }
        }

        if (attachedBitmap != null) {
            val base64Jpeg = encodeBitmapBase64(attachedBitmap)
            val contentParts = JSONArray().apply {
                put(
                    JSONObject().apply {
                        put("type", "text")
                        put(
                            "text",
                            sanitizedPrompt.ifBlank {
                                "Analyze what is shown in this image clearly and concisely."
                            }
                        )
                    }
                )
                put(
                    JSONObject().apply {
                        put("type", "image_url")
                        put(
                            "image_url",
                            JSONObject().apply {
                                put("url", "data:image/jpeg;base64,$base64Jpeg")
                            }
                        )
                    }
                )
            }
            messagesArray.put(
                JSONObject().apply {
                    put("role", "user")
                    put("content", contentParts)
                }
            )
        } else {
            messagesArray.put(
                JSONObject().apply {
                    put("role", "user")
                    put("content", sanitizedPrompt)
                }
            )
        }

        val payload = JSONObject().apply {
            put("model", modelId)
            put("messages", messagesArray)
            put("temperature", config.temperature.toDouble())
            put("stream", true)
        }

        val requestBuilder = Request.Builder()
            .url(endpoint)
            .header("Content-Type", "application/json")
            .header("Accept", "text/event-stream, application/json")
            .post(payload.toString().toRequestBody(jsonMediaType))

        if (apiKey.isNotBlank()) {
            requestBuilder.header("Authorization", "Bearer $apiKey")
        }
        if (config.provider == BrainProvider.OPENROUTER) {
            requestBuilder.header("X-Title", "OpenUltron Android")
        }

        val response = httpClient.newCall(requestBuilder.build()).execute()
        response.use { res ->
            if (!res.isSuccessful) {
                val errBody = res.body?.string().orEmpty()
                val friendlyDetail = extractProviderError(errBody)
                throw IOException("${config.provider.displayName} HTTP ${res.code}: $friendlyDetail")
            }

            val body = res.body ?: throw IOException("Empty response body from ${config.provider.displayName}.")
            val contentType = res.header("Content-Type").orEmpty().lowercase(Locale.US)
            val accumulated = StringBuilder()

            if (contentType.contains("application/json")) {
                val rawJson = body.string()
                val text = extractNonStreamReply(rawJson)
                if (text.isNotEmpty()) {
                    accumulated.append(text)
                    onDelta(text)
                }
            } else {
                val reader = body.charStream().buffered()
                while (true) {
                    coroutineContext.ensureActive()
                    val line = reader.readLine() ?: break
                    val trimmed = line.trim()
                    if (!trimmed.startsWith("data:")) continue
                    val data = trimmed.removePrefix("data:").trim()
                    if (data == "[DONE]" || data.isEmpty()) break
                    val delta = extractStreamDelta(data)
                    if (delta.isNotEmpty()) {
                        accumulated.append(delta)
                        onDelta(accumulated.toString())
                    }
                }
            }

            val routeTag = buildString {
                append(config.provider.shortBadge)
                if (attachedBitmap != null) append(" · VISION")
            }
            BrainStreamResult(accumulated.toString(), routeTag)
        }
    }

    suspend fun testConnection(config: ActiveBrainConfig, apiKey: String): BrainTestResult =
        withContext(Dispatchers.IO) {
            val start = System.currentTimeMillis()
            try {
                if (config.provider.requiresApiKey && apiKey.isBlank()) {
                    return@withContext BrainTestResult(
                        success = false,
                        message = "Enter your API key first.",
                        latencyMs = 0L
                    )
                }
                val endpoint = validateEndpoint(
                    config.baseUrl.ifBlank { config.provider.defaultBaseUrl },
                    config.provider
                )
                val modelId = config.modelId.ifBlank { config.provider.defaultModel }
                val payload = JSONObject().apply {
                    put("model", modelId)
                    put("max_tokens", 24)
                    put("temperature", 0.2)
                    put("stream", false)
                    put(
                        "messages",
                        JSONArray().put(
                            JSONObject().apply {
                                put("role", "user")
                                put("content", "Reply with only: Ultron online.")
                            }
                        )
                    )
                }
                val reqBuilder = Request.Builder()
                    .url(endpoint)
                    .header("Content-Type", "application/json")
                    .post(payload.toString().toRequestBody(jsonMediaType))
                if (apiKey.isNotBlank()) {
                    reqBuilder.header("Authorization", "Bearer $apiKey")
                }
                if (config.provider == BrainProvider.OPENROUTER) {
                    reqBuilder.header("X-Title", "OpenUltron Android")
                }

                httpClient.newCall(reqBuilder.build()).execute().use { res ->
                    val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                    val bodyStr = res.body?.string().orEmpty()
                    if (res.isSuccessful) {
                        val reply = extractNonStreamReply(bodyStr).ifBlank { "Connected." }
                        BrainTestResult(
                            success = true,
                            message = "${config.provider.shortBadge} ready (${elapsed}ms): ${reply.take(64)}",
                            latencyMs = elapsed
                        )
                    } else {
                        BrainTestResult(
                            success = false,
                            message = "HTTP ${res.code}: ${extractProviderError(bodyStr)}",
                            latencyMs = elapsed
                        )
                    }
                }
            } catch (e: Exception) {
                val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                BrainTestResult(
                    success = false,
                    message = e.localizedMessage ?: "Connection failed.",
                    latencyMs = elapsed
                )
            }
        }

    private fun buildCustomSystemPrompt(
        config: ActiveBrainConfig,
        settings: UltronSettings,
        memories: List<MemoryFactEntity>
    ): String {
        val lengthInstruction = when (settings.replyStyle) {
            ReplyStyle.SHORT -> "Reply in one to three crisp spoken sentences."
            ReplyStyle.DETAILED -> "Reply thoroughly yet conversationally in clear spoken sentences."
        }
        val languageInstruction = if (settings.languageTag.startsWith("hi", ignoreCase = true)) {
            "Reply in natural spoken Hindi written in Devanagari script, keeping tech words in Latin."
        } else {
            "Reply in clear English."
        }
        val addressLine = if (settings.callMe.isNotBlank()) {
            "Address the user as \"${settings.callMe.trim()}\" occasionally."
        } else {
            ""
        }
        val memoryBlock = if (memories.isNotEmpty()) {
            "\nLocal user memories: " + memories.take(8).joinToString(" | ") { it.fact }
        } else {
            ""
        }
        val basePersona = config.customSystemPrompt.ifBlank {
            "Your name is Ultron: a calm, confident, precise, and highly capable personal AI assistant speaking through a holographic HUD. If asked who you are or who made you, say: I am Ultron, an Artificial Intelligence created by your creator."
        }
        val now = SimpleDateFormat("EEEE, MMM d, yyyy h:mm a", Locale.getDefault()).format(Date())
        return "$basePersona $languageInstruction $lengthInstruction Never use markdown bullet lists or code fences unless asked for code. $addressLine Current local time: $now.$memoryBlock"
    }

    private fun extractStreamDelta(jsonLine: String): String {
        return try {
            val obj = JSONObject(jsonLine)
            val choices = obj.optJSONArray("choices") ?: return ""
            if (choices.length() == 0) return ""
            val delta = choices.getJSONObject(0).optJSONObject("delta") ?: return ""
            val content = delta.opt("content")
            if (content == null || content == JSONObject.NULL) "" else content.toString()
        } catch (_: Exception) {
            ""
        }
    }

    private fun extractNonStreamReply(rawJson: String): String {
        return try {
            val obj = JSONObject(rawJson)
            val choices = obj.optJSONArray("choices") ?: return ""
            if (choices.length() == 0) return ""
            choices.getJSONObject(0).optJSONObject("message")?.optString("content").orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    private fun extractProviderError(errBody: String): String {
        return try {
            val obj = JSONObject(errBody)
            val errObj = obj.optJSONObject("error")
            errObj?.optString("message")?.takeIf { it.isNotBlank() }
                ?: obj.optString("message").takeIf { it.isNotBlank() }
                ?: errBody.take(140).ifBlank { "Request rejected by provider." }
        } catch (_: Exception) {
            errBody.take(140).ifBlank { "Request rejected by provider." }
        }
    }

    private fun encodeBitmapBase64(bitmap: Bitmap): String {
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 82, stream)
        return Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
    }
}
