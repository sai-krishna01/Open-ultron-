package com.example.ultron.ai

import android.graphics.Bitmap
import android.util.Base64
import com.example.data.ActiveBrainConfig
import com.example.data.BrainProvider
import com.example.data.ChatMessageEntity
import com.example.data.MemoryFactEntity
import com.example.data.ReplyStyle
import com.example.data.SecureBrainVault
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
    val latencyMs: Long,
    val resolvedModel: String? = null
)

/**
 * Multi-provider inference client supporting:
 * - Native Google Gemini REST API (`generativelanguage.googleapis.com/v1beta/models`)
 * - OpenAI-compatible Chat Completions (NVIDIA NIM, OpenRouter, Groq, Cerebras, Ollama/Custom)
 * Includes automatic live model discovery/failover when a preset model ID is retired,
 * strict user/assistant turn normalization, and SSE keep-alive + non-stream failover.
 */
class CustomBrainClient {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private fun isGoogleGeminiEndpoint(baseUrl: String, provider: BrainProvider): Boolean {
        if (provider != BrainProvider.GEMINI_API_KEY) return false
        val trimmed = baseUrl.trim().lowercase(Locale.US)
        return trimmed.isEmpty() || trimmed.contains("generativelanguage.googleapis.com")
    }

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

    private fun resolveModelsEndpoint(baseUrl: String, provider: BrainProvider): String {
        val effective = baseUrl.ifBlank { provider.defaultBaseUrl }.trim().trimEnd('/')
        val cleanBase = effective.removeSuffix("/chat/completions")
        val parsed = cleanBase.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Invalid endpoint URL. Example: ${provider.defaultBaseUrl}")
        if (parsed.scheme != "https" && !(provider.allowsLocalHttp && parsed.scheme == "http")) {
            throw IllegalArgumentException("HTTPS is required for ${provider.displayName}.")
        }
        return "$cleanBase/models"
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
        val cleanKey = SecureBrainVault.sanitizeApiKey(apiKey)
        if (config.provider.requiresApiKey && cleanKey.isBlank()) {
            throw IllegalStateException("Add a free API key for ${config.provider.displayName} in the Brain tab.")
        }
        val effectiveBase = config.baseUrl.ifBlank { config.provider.defaultBaseUrl }
        val initialModel = config.modelId.ifBlank { config.provider.defaultModel }
        val systemPrompt = buildCustomSystemPrompt(config, settings, memories)
        val turns = normalizeConversationTurns(historyMessages, sanitizedPrompt)

        if (isGoogleGeminiEndpoint(effectiveBase, config.provider)) {
            streamWithModelFailover(config, cleanKey, initialModel, effectiveBase, onTry = { modelToUse ->
                executeNativeGeminiStream(
                    modelId = modelToUse,
                    apiKey = cleanKey,
                    systemPrompt = systemPrompt,
                    turns = turns,
                    currentPrompt = sanitizedPrompt,
                    attachedBitmap = attachedBitmap,
                    temperature = config.temperature,
                    onDelta = onDelta
                )
            })
        } else {
            val endpoint = validateEndpoint(effectiveBase, config.provider)
            streamWithModelFailover(config, cleanKey, initialModel, effectiveBase, onTry = { modelToUse ->
                executeOpenAiStreamOrFallback(
                    provider = config.provider,
                    endpoint = endpoint,
                    modelId = modelToUse,
                    apiKey = cleanKey,
                    systemPrompt = systemPrompt,
                    turns = turns,
                    currentPrompt = sanitizedPrompt,
                    attachedBitmap = attachedBitmap,
                    temperature = config.temperature,
                    onDelta = onDelta
                )
            })
        }
    }

    private suspend fun streamWithModelFailover(
        config: ActiveBrainConfig,
        cleanKey: String,
        initialModel: String,
        effectiveBase: String,
        onTry: suspend (String) -> BrainStreamResult
    ): BrainStreamResult {
        try {
            return onTry(initialModel)
        } catch (firstErr: HttpStatusException) {
            if (!isModelResolutionError(firstErr.code, firstErr.message.orEmpty())) throw firstErr
            val liveModels = runCatching {
                fetchAvailableModelsInternal(config.provider, effectiveBase, cleanKey)
            }.getOrDefault(emptyList())
            val candidate = pickBestModel(config.provider, liveModels, exclude = initialModel)
                ?: throw firstErr
            val retried = onTry(candidate)
            return retried.copy(resolvedModelId = candidate)
        }
    }

    suspend fun testConnection(config: ActiveBrainConfig, apiKey: String): BrainTestResult =
        withContext(Dispatchers.IO) {
            val start = System.currentTimeMillis()
            val cleanKey = SecureBrainVault.sanitizeApiKey(apiKey)
            try {
                if (config.provider.requiresApiKey && cleanKey.isBlank()) {
                    return@withContext BrainTestResult(
                        success = false,
                        message = "Enter your API key first.",
                        latencyMs = 0L
                    )
                }

                val effectiveBase = config.baseUrl.ifBlank { config.provider.defaultBaseUrl }
                val initialModel = config.modelId.ifBlank { config.provider.defaultModel }
                val useGeminiNative = isGoogleGeminiEndpoint(effectiveBase, config.provider)

                val attempt = runCatching {
                    if (useGeminiNative) {
                        testNativeGemini(initialModel, cleanKey)
                    } else {
                        testOpenAiCompat(config.provider, validateEndpoint(effectiveBase, config.provider), initialModel, cleanKey)
                    }
                }

                attempt.fold(
                    onSuccess = { reply ->
                        val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                        BrainTestResult(
                            success = true,
                            message = "${config.provider.shortBadge} connected & active (${elapsed}ms): ${reply.take(64)}",
                            latencyMs = elapsed,
                            resolvedModel = initialModel
                        )
                    },
                    onFailure = { firstErr ->
                        val statusCode = (firstErr as? HttpStatusException)?.code ?: 0
                        val errMsg = firstErr.message.orEmpty()
                        if (isModelResolutionError(statusCode, errMsg)) {
                            val liveModels = runCatching {
                                fetchAvailableModelsInternal(config.provider, effectiveBase, cleanKey)
                            }.getOrDefault(emptyList())
                            val fallbackModel = pickBestModel(config.provider, liveModels, exclude = initialModel)
                            if (fallbackModel != null) {
                                val retryReply = if (useGeminiNative) {
                                    testNativeGemini(fallbackModel, cleanKey)
                                } else {
                                    testOpenAiCompat(
                                        config.provider,
                                        validateEndpoint(effectiveBase, config.provider),
                                        fallbackModel,
                                        cleanKey
                                    )
                                }
                                val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                                return@withContext BrainTestResult(
                                    success = true,
                                    message = "${config.provider.shortBadge} connected using $fallbackModel (${elapsed}ms): ${retryReply.take(56)}",
                                    latencyMs = elapsed,
                                    resolvedModel = fallbackModel
                                )
                            }
                        }
                        val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                        BrainTestResult(
                            success = false,
                            message = errMsg.ifBlank { "Connection failed." },
                            latencyMs = elapsed
                        )
                    }
                )
            } catch (e: Exception) {
                val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                BrainTestResult(
                    success = false,
                    message = e.localizedMessage ?: "Connection failed.",
                    latencyMs = elapsed
                )
            }
        }

    suspend fun fetchAvailableModels(
        provider: BrainProvider,
        baseUrl: String,
        apiKey: String
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanKey = SecureBrainVault.sanitizeApiKey(apiKey)
            if (provider.requiresApiKey && cleanKey.isBlank()) {
                throw IllegalArgumentException("Enter an API key first to detect live models.")
            }
            fetchAvailableModelsInternal(provider, baseUrl.ifBlank { provider.defaultBaseUrl }, cleanKey)
        }
    }

    private fun fetchAvailableModelsInternal(
        provider: BrainProvider,
        baseUrl: String,
        cleanKey: String
    ): List<String> {
        if (isGoogleGeminiEndpoint(baseUrl, provider)) {
            val req = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models?pageSize=100")
                .header("x-goog-api-key", cleanKey)
                .get()
                .build()
            httpClient.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    throw HttpStatusException(res.code, "HTTP ${res.code}: ${extractProviderError(body)}")
                }
                val modelsArr = JSONObject(body).optJSONArray("models") ?: return emptyList()
                val result = mutableListOf<String>()
                for (i in 0 until modelsArr.length()) {
                    val m = modelsArr.optJSONObject(i) ?: continue
                    val methods = m.optJSONArray("supportedGenerationMethods") ?: continue
                    val supportsGen = (0 until methods.length()).any {
                        methods.optString(it) == "generateContent"
                    }
                    if (!supportsGen) continue
                    val name = m.optString("name").removePrefix("models/").trim()
                    if (name.startsWith("gemini", ignoreCase = true) &&
                        !name.contains("embedding", ignoreCase = true) &&
                        !name.contains("tts", ignoreCase = true) &&
                        !name.contains("image", ignoreCase = true)
                    ) {
                        result.add(name)
                    }
                }
                return result.distinct()
            }
        } else {
            val url = resolveModelsEndpoint(baseUrl, provider)
            val reqBuilder = Request.Builder().url(url).get()
            if (cleanKey.isNotBlank()) {
                reqBuilder.header("Authorization", "Bearer $cleanKey")
            }
            if (provider == BrainProvider.OPENROUTER) {
                reqBuilder.header("X-Title", "OpenUltron Android")
            }
            httpClient.newCall(reqBuilder.build()).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    throw HttpStatusException(res.code, "HTTP ${res.code}: ${extractProviderError(body)}")
                }
                val arr = JSONObject(body).optJSONArray("data") ?: return emptyList()
                val ids = mutableListOf<String>()
                for (i in 0 until arr.length()) {
                    val id = arr.optJSONObject(i)?.optString("id")?.trim().orEmpty()
                    if (id.isNotEmpty()) ids.add(id)
                }
                val filtered = when (provider) {
                    BrainProvider.OPENROUTER -> {
                        val freeIds = ids.filter { it == "openrouter/free" || it.endsWith(":free") }
                        if (freeIds.isNotEmpty()) listOf("openrouter/free") + freeIds.filterNot { it == "openrouter/free" } else ids
                    }
                    BrainProvider.GROQ -> ids.filterNot {
                        it.contains("whisper", true) || it.contains("guard", true)
                    }
                    else -> ids
                }
                return filtered.distinct().take(24)
            }
        }
    }

    private fun testNativeGemini(modelId: String, cleanKey: String): String {
        val cleanModel = modelId.removePrefix("models/").trim().ifEmpty { BrainProvider.GEMINI_API_KEY.defaultModel }
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:generateContent"
        val payload = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put("parts", JSONArray().put(JSONObject().put("text", "Reply with only: Ultron online.")))
                    }
                )
            )
            put(
                "generationConfig",
                JSONObject().apply {
                    put("temperature", 0.2)
                    put("maxOutputTokens", 128)
                }
            )
        }
        val req = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
            .header("x-goog-api-key", cleanKey)
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(req).execute().use { res ->
            val bodyStr = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                throw HttpStatusException(res.code, "HTTP ${res.code}: ${extractProviderError(bodyStr)}")
            }
            return extractNativeGeminiText(bodyStr).ifBlank { "Connected." }
        }
    }

    private suspend fun executeNativeGeminiStream(
        modelId: String,
        apiKey: String,
        systemPrompt: String,
        turns: List<Pair<String, String>>,
        currentPrompt: String,
        attachedBitmap: Bitmap?,
        temperature: Float,
        onDelta: (String) -> Unit
    ): BrainStreamResult {
        val cleanModel = modelId.removePrefix("models/").trim().ifEmpty { BrainProvider.GEMINI_API_KEY.defaultModel }
        val contentsArray = JSONArray()

        if (attachedBitmap != null) {
            val base64Jpeg = encodeBitmapBase64(attachedBitmap)
            val parts = JSONArray().apply {
                put(JSONObject().put("text", currentPrompt.ifBlank { "Analyze what is shown in this image clearly and concisely." }))
                put(
                    JSONObject().put(
                        "inlineData",
                        JSONObject().apply {
                            put("mimeType", "image/jpeg")
                            put("data", base64Jpeg)
                        }
                    )
                )
            }
            contentsArray.put(
                JSONObject().apply {
                    put("role", "user")
                    put("parts", parts)
                }
            )
        } else {
            turns.forEach { (role, text) ->
                contentsArray.put(
                    JSONObject().apply {
                        put("role", if (role == "user") "user" else "model")
                        put("parts", JSONArray().put(JSONObject().put("text", text)))
                    }
                )
            }
        }

        val payload = JSONObject().apply {
            put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
            put("contents", contentsArray)
            put("generationConfig", JSONObject().put("temperature", temperature.toDouble()))
        }

        val streamUrl = "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:streamGenerateContent?alt=sse"
        val req = Request.Builder()
            .url(streamUrl)
            .header("Content-Type", "application/json")
            .header("Accept", "text/event-stream, application/json")
            .header("x-goog-api-key", apiKey)
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        val accumulated = StringBuilder()
        httpClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) {
                val errBody = res.body?.string().orEmpty()
                throw HttpStatusException(res.code, "Gemini API HTTP ${res.code}: ${extractProviderError(errBody)}")
            }
            val body = res.body ?: throw IOException("Empty response body from Gemini API.")
            val contentType = res.header("Content-Type").orEmpty().lowercase(Locale.US)
            if (contentType.contains("application/json")) {
                val text = extractNativeGeminiText(body.string())
                if (text.isNotEmpty()) {
                    accumulated.append(text)
                    onDelta(text)
                }
            } else {
                val reader = body.charStream().buffered()
                while (true) {
                    kotlin.coroutines.coroutineContext.ensureActive()
                    val line = reader.readLine() ?: break
                    val trimmed = line.trim()
                    if (!trimmed.startsWith("data:")) continue
                    val data = trimmed.removePrefix("data:").trim()
                    if (data == "[DONE]") break
                    if (data.isEmpty()) continue
                    checkSseErrorPayload(data, "Gemini API")
                    val delta = extractNativeGeminiText(data)
                    if (delta.isNotEmpty()) {
                        accumulated.append(delta)
                        onDelta(accumulated.toString())
                    }
                }
            }
        }

        if (accumulated.isBlank()) {
            // Non-streaming safety fallback
            val syncUrl = "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:generateContent"
            val syncReq = Request.Builder()
                .url(syncUrl)
                .header("Content-Type", "application/json")
                .header("x-goog-api-key", apiKey)
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()
            httpClient.newCall(syncReq).execute().use { res ->
                val bodyStr = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    throw HttpStatusException(res.code, "Gemini API HTTP ${res.code}: ${extractProviderError(bodyStr)}")
                }
                val text = extractNativeGeminiText(bodyStr)
                if (text.isNotEmpty()) {
                    accumulated.append(text)
                    onDelta(text)
                }
            }
        }

        val routeTag = buildString {
            append(BrainProvider.GEMINI_API_KEY.shortBadge)
            if (attachedBitmap != null) append(" · VISION")
        }
        return BrainStreamResult(accumulated.toString(), routeTag)
    }

    private fun testOpenAiCompat(
        provider: BrainProvider,
        endpoint: String,
        modelId: String,
        cleanKey: String
    ): String {
        val payload = JSONObject().apply {
            put("model", modelId)
            put("max_tokens", 128)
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
        if (cleanKey.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer $cleanKey")
        }
        if (provider == BrainProvider.OPENROUTER) {
            reqBuilder.header("X-Title", "OpenUltron Android")
        }

        httpClient.newCall(reqBuilder.build()).execute().use { res ->
            val bodyStr = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                throw HttpStatusException(res.code, "HTTP ${res.code}: ${extractProviderError(bodyStr)}")
            }
            return extractNonStreamReply(bodyStr).ifBlank { "Connected." }
        }
    }

    private suspend fun executeOpenAiStreamOrFallback(
        provider: BrainProvider,
        endpoint: String,
        modelId: String,
        apiKey: String,
        systemPrompt: String,
        turns: List<Pair<String, String>>,
        currentPrompt: String,
        attachedBitmap: Bitmap?,
        temperature: Float,
        onDelta: (String) -> Unit
    ): BrainStreamResult {
        val messagesArray = JSONArray().apply {
            put(
                JSONObject().apply {
                    put("role", "system")
                    put("content", systemPrompt)
                }
            )
        }

        if (attachedBitmap != null) {
            val base64Jpeg = encodeBitmapBase64(attachedBitmap)
            val contentParts = JSONArray().apply {
                put(
                    JSONObject().apply {
                        put("type", "text")
                        put("text", currentPrompt.ifBlank { "Analyze what is shown in this image clearly and concisely." })
                    }
                )
                put(
                    JSONObject().apply {
                        put("type", "image_url")
                        put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$base64Jpeg"))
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
            turns.forEach { (role, text) ->
                messagesArray.put(
                    JSONObject().apply {
                        put("role", role)
                        put("content", text)
                    }
                )
            }
        }

        val payload = JSONObject().apply {
            put("model", modelId)
            put("messages", messagesArray)
            put("temperature", temperature.toDouble())
            put("stream", true)
        }

        val accumulated = StringBuilder()
        httpClient.newCall(buildOpenAiRequest(provider, endpoint, apiKey, payload)).execute().use { res ->
            if (!res.isSuccessful) {
                val errBody = res.body?.string().orEmpty()
                throw HttpStatusException(res.code, "${provider.displayName} HTTP ${res.code}: ${extractProviderError(errBody)}")
            }
            val body = res.body ?: throw IOException("Empty response body from ${provider.displayName}.")
            val contentType = res.header("Content-Type").orEmpty().lowercase(Locale.US)

            if (contentType.contains("application/json")) {
                val text = extractNonStreamReply(body.string())
                if (text.isNotEmpty()) {
                    accumulated.append(text)
                    onDelta(text)
                }
            } else {
                val reader = body.charStream().buffered()
                while (true) {
                    kotlin.coroutines.coroutineContext.ensureActive()
                    val line = reader.readLine() ?: break
                    val trimmed = line.trim()
                    if (!trimmed.startsWith("data:")) continue
                    val data = trimmed.removePrefix("data:").trim()
                    if (data == "[DONE]") break
                    if (data.isEmpty()) continue
                    checkSseErrorPayload(data, provider.displayName)
                    val delta = extractStreamDelta(data)
                    if (delta.isNotEmpty()) {
                        accumulated.append(delta)
                        onDelta(accumulated.toString())
                    }
                }
            }
        }

        // If SSE stream produced zero tokens, retry once with stream = false
        if (accumulated.isBlank()) {
            val nonStreamPayload = JSONObject(payload.toString()).apply { put("stream", false) }
            httpClient.newCall(buildOpenAiRequest(provider, endpoint, apiKey, nonStreamPayload)).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    throw HttpStatusException(res.code, "${provider.displayName} HTTP ${res.code}: ${extractProviderError(raw)}")
                }
                val text = extractNonStreamReply(raw)
                if (text.isNotEmpty()) {
                    accumulated.append(text)
                    onDelta(text)
                }
            }
        }

        val routeTag = buildString {
            append(provider.shortBadge)
            if (attachedBitmap != null) append(" · VISION")
        }
        return BrainStreamResult(accumulated.toString(), routeTag)
    }

    private fun buildOpenAiRequest(
        provider: BrainProvider,
        endpoint: String,
        apiKey: String,
        payload: JSONObject
    ): Request {
        val builder = Request.Builder()
            .url(endpoint)
            .header("Content-Type", "application/json")
            .header("Accept", "text/event-stream, application/json")
            .post(payload.toString().toRequestBody(jsonMediaType))
        if (apiKey.isNotBlank()) {
            builder.header("Authorization", "Bearer $apiKey")
        }
        if (provider == BrainProvider.OPENROUTER) {
            builder.header("X-Title", "OpenUltron Android")
        }
        return builder.build()
    }

    /**
     * Normalizes conversation history into clean alternating ("user" / "assistant") turns
     * ending with [currentPrompt] as "user", avoiding duplicate trailing messages or consecutive
     * user messages that some providers reject with HTTP 400.
     */
    private fun normalizeConversationTurns(
        historyMessages: List<ChatMessageEntity>,
        currentPrompt: String
    ): List<Pair<String, String>> {
        val merged = mutableListOf<Pair<String, String>>()
        val trimmedHistory = historyMessages.takeLast(10).filter { it.content.isNotBlank() }
        val withoutDuplicateTail = if (
            trimmedHistory.isNotEmpty() &&
            trimmedHistory.last().role == "user" &&
            trimmedHistory.last().content.trim() == currentPrompt.trim()
        ) {
            trimmedHistory.dropLast(1)
        } else {
            trimmedHistory
        }

        withoutDuplicateTail.forEach { msg ->
            val role = if (msg.role == "user") "user" else "assistant"
            val text = msg.content.trim()
            if (merged.isEmpty()) {
                if (role == "user") merged.add(role to text)
            } else if (merged.last().first == role) {
                merged[merged.lastIndex] = role to "${merged.last().second}\n$text"
            } else {
                merged.add(role to text)
            }
        }

        val prompt = currentPrompt.trim()
        if (merged.isNotEmpty() && merged.last().first == "user") {
            // Prior user message failed before assistant responded; replace/merge cleanly
            merged[merged.lastIndex] = "user" to prompt
        } else {
            merged.add("user" to prompt)
        }
        return merged
    }

    private fun pickBestModel(provider: BrainProvider, liveModels: List<String>, exclude: String): String? {
        val candidates = liveModels.filter { !it.equals(exclude, ignoreCase = true) }
        if (candidates.isEmpty()) return null
        val preferredOrder = when (provider) {
            BrainProvider.GEMINI_API_KEY -> listOf(
                "gemini-3.8-flash",
                "gemini-3.1-flash-lite",
                "gemini-3.5-flash-lite",
                "gemini-2.5-flash-lite",
                "gemini-2.5-flash",
                "gemini-2.0-flash"
            )
            BrainProvider.OPENROUTER -> listOf("openrouter/free")
            BrainProvider.GROQ -> listOf("llama-3.3-70b-versatile", "llama-3.1-8b-instant", "openai/gpt-oss-120b")
            BrainProvider.CEREBRAS -> listOf("gpt-oss-120b", "qwen-3.8-27b", "llama3.1-8b")
            BrainProvider.NVIDIA_NIM -> listOf("meta/llama-3.3-70b-instruct", "meta/llama-3.1-8b-instruct")
            else -> emptyList()
        }
        for (pref in preferredOrder) {
            candidates.firstOrNull { it.equals(pref, ignoreCase = true) }?.let { return it }
        }
        if (provider == BrainProvider.GEMINI_API_KEY) {
            candidates.firstOrNull { it.contains("flash", ignoreCase = true) }?.let { return it }
        }
        return candidates.first()
    }

    private fun isModelResolutionError(httpCode: Int, message: String): Boolean {
        if (httpCode == 404) return true
        val lower = message.lowercase(Locale.US)
        return (httpCode == 400 || httpCode == 422) && (
            "model" in lower && ("not found" in lower || "does not exist" in lower || "invalid" in lower || "decommission" in lower || "deprecated" in lower)
            )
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

    private fun extractNativeGeminiText(jsonStr: String): String {
        return try {
            val obj = JSONObject(jsonStr)
            val candidates = obj.optJSONArray("candidates") ?: return ""
            if (candidates.length() == 0) return ""
            val parts = candidates.getJSONObject(0).optJSONObject("content")?.optJSONArray("parts") ?: return ""
            val sb = StringBuilder()
            for (i in 0 until parts.length()) {
                val part = parts.optJSONObject(i) ?: continue
                if (part.optBoolean("thought", false)) continue
                val t = part.optString("text")
                if (t.isNotEmpty()) sb.append(t)
            }
            sb.toString()
        } catch (_: Exception) {
            ""
        }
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
            val message = choices.getJSONObject(0).optJSONObject("message") ?: return ""
            val content = message.optString("content").orEmpty()
            content.ifBlank { message.optString("reasoning_content").orEmpty() }
        } catch (_: Exception) {
            ""
        }
    }

    private fun checkSseErrorPayload(data: String, providerLabel: String) {
        if (!data.startsWith("{")) return
        try {
            val obj = JSONObject(data)
            if (obj.has("error")) {
                throw IOException("$providerLabel: ${extractProviderError(data)}")
            }
        } catch (e: IOException) {
            throw e
        } catch (_: Exception) {
            // Not an error JSON
        }
    }

    private fun extractProviderError(errBody: String): String {
        val trimmed = errBody.trim()
        if (trimmed.isEmpty()) return "Request rejected by provider."
        return try {
            val obj = if (trimmed.startsWith("[")) {
                JSONArray(trimmed).optJSONObject(0)
            } else {
                JSONObject(trimmed)
            }
            val errObj = obj?.optJSONObject("error")
            val metaRaw = errObj?.optJSONObject("metadata")?.optString("raw")?.takeIf { it.isNotBlank() }
            val errMsg = errObj?.optString("message")?.takeIf { it.isNotBlank() }
            val topMsg = obj?.optString("message")?.takeIf { it.isNotBlank() }
            val detail = obj?.optString("detail")?.takeIf { it.isNotBlank() }
            listOfNotNull(errMsg, metaRaw, topMsg, detail).firstOrNull()
                ?: trimmed.take(180)
        } catch (_: Exception) {
            trimmed.take(180)
        }
    }

    private fun encodeBitmapBase64(bitmap: Bitmap): String {
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 82, stream)
        return Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
    }

    private class HttpStatusException(val code: Int, message: String) : IOException(message)
}
