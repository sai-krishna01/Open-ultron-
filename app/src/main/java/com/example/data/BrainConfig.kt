package com.example.data

enum class BrainProvider(
    val displayName: String,
    val shortBadge: String,
    val defaultBaseUrl: String,
    val defaultModel: String,
    val suggestedModels: List<String>,
    val keyPrefixHint: String,
    val freeTierHint: String,
    val requiresApiKey: Boolean,
    val allowsLocalHttp: Boolean = false
) {
    FIREBASE_GEMINI(
        displayName = "Built-in Gemini",
        shortBadge = "GEMINI BUILT-IN",
        defaultBaseUrl = "",
        defaultModel = "gemini-4-hydrogen",
        suggestedModels = listOf("gemini-4-hydrogen", "gemini-3.5-flash-lite"),
        keyPrefixHint = "",
        freeTierHint = "Pre-configured via Firebase AI Logic — no API key needed.",
        requiresApiKey = false
    ),
    NVIDIA_NIM(
        displayName = "NVIDIA NIM (Free)",
        shortBadge = "NVIDIA NIM",
        defaultBaseUrl = "https://integrate.api.nvidia.com/v1",
        defaultModel = "meta/llama-3.3-70b-instruct",
        suggestedModels = listOf(
            "meta/llama-3.3-70b-instruct",
            "meta/llama-3.1-8b-instruct",
            "nvidia/llama-3.1-nemotron-70b-instruct",
            "qwen/qwen2.5-72b-instruct"
        ),
        keyPrefixHint = "nvapi-...",
        freeTierHint = "Get a free key at build.nvidia.com (starts with nvapi-).",
        requiresApiKey = true
    ),
    OPENROUTER(
        displayName = "OpenRouter (:free)",
        shortBadge = "OPENROUTER",
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        defaultModel = "openrouter/free",
        suggestedModels = listOf(
            "openrouter/free",
            "google/gemma-3-27b-it:free",
            "meta-llama/llama-3.2-3b-instruct:free",
            "qwen/qwen3-next-80b-a3b-instruct:free"
        ),
        keyPrefixHint = "sk-or-v1-...",
        freeTierHint = "Create a free key at openrouter.ai/keys (openrouter/free auto-picks active free models).",
        requiresApiKey = true
    ),
    GROQ(
        displayName = "Groq Cloud (Free)",
        shortBadge = "GROQ FREE",
        defaultBaseUrl = "https://api.groq.com/openai/v1",
        defaultModel = "llama-3.3-70b-versatile",
        suggestedModels = listOf(
            "llama-3.3-70b-versatile",
            "llama-3.1-8b-instant",
            "openai/gpt-oss-120b"
        ),
        keyPrefixHint = "gsk_...",
        freeTierHint = "Ultra-fast free tier key at console.groq.com/keys.",
        requiresApiKey = true
    ),
    CEREBRAS(
        displayName = "Cerebras (Free)",
        shortBadge = "CEREBRAS",
        defaultBaseUrl = "https://api.cerebras.ai/v1",
        defaultModel = "gpt-oss-120b",
        suggestedModels = listOf("gpt-oss-120b", "qwen-3.8-27b", "llama3.1-8b"),
        keyPrefixHint = "csk-...",
        freeTierHint = "Free inference key at cloud.cerebras.ai.",
        requiresApiKey = true
    ),
    GEMINI_API_KEY(
        displayName = "Gemini Custom Key",
        shortBadge = "GEMINI KEY",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
        defaultModel = "gemini-3.8-flash",
        suggestedModels = listOf(
            "gemini-3.8-flash",
            "gemini-3.1-flash-lite",
            "gemini-2.5-flash-lite",
            "gemini-2.5-flash"
        ),
        keyPrefixHint = "AIza...",
        freeTierHint = "Use your own Google AI Studio free key (aistudio.google.com).",
        requiresApiKey = true
    ),
    CUSTOM_OPENAI(
        displayName = "Custom / Ollama",
        shortBadge = "CUSTOM BRAIN",
        defaultBaseUrl = "http://192.168.1.100:11434/v1",
        defaultModel = "qwen2.5:7b",
        suggestedModels = listOf("qwen2.5:7b", "llama3.2:3b", "ultron-free"),
        keyPrefixHint = "Optional API key",
        freeTierHint = "Any OpenAI-compatible server, OmniRoute, or local LAN Ollama.",
        requiresApiKey = false,
        allowsLocalHttp = true
    );

    companion object {
        fun fromKey(key: String?): BrainProvider =
            entries.firstOrNull { it.name.equals(key, ignoreCase = true) } ?: FIREBASE_GEMINI
    }
}

data class CustomBrainProfile(
    val id: String,
    val name: String,
    val provider: BrainProvider,
    val baseUrl: String,
    val modelId: String,
    val systemPromptOverride: String,
    val temperature: Float,
    val hasSavedKey: Boolean
)

data class ActiveBrainConfig(
    val provider: BrainProvider = BrainProvider.FIREBASE_GEMINI,
    val activeProfileId: String = "default",
    val profileName: String = "Ultron Core",
    val baseUrl: String = "",
    val modelId: String = BrainProvider.FIREBASE_GEMINI.defaultModel,
    val customSystemPrompt: String = "",
    val temperature: Float = 0.65f,
    val fallbackToBuiltInGemini: Boolean = true,
    val maskedKeyPreview: String = "",
    val hasStoredKey: Boolean = false,
    val savedProfiles: List<CustomBrainProfile> = emptyList()
)
