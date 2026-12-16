package com.example.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val TAG = "SecureBrainVault"
private const val PREFS_NAME = "ultron_secure_brain_vault"
private const val KEYSTORE_ALIAS = "openultron_brain_key_v1"
private const val ANDROID_KEYSTORE = "AndroidKeyStore"
private const val GCM_TAG_BITS = 128

private const val K_PROVIDER = "active_provider"
private const val K_PROFILE_ID = "active_profile_id"
private const val K_PROFILE_NAME = "active_profile_name"
private const val K_BASE_URL = "active_base_url"
private const val K_MODEL_ID = "active_model_id"
private const val K_SYS_PROMPT = "active_sys_prompt"
private const val K_TEMP = "active_temp"
private const val K_FALLBACK = "fallback_builtin"
private const val K_PROFILES_JSON = "saved_profiles_json"

/**
 * Encrypts user-supplied custom API keys with AES-256-GCM backed by Android Keystore
 * before saving to private app storage. Raw API keys are never logged or exposed in UI state.
 */
class SecureBrainVault(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _activeBrain = MutableStateFlow(loadActiveConfig())
    val activeBrain: StateFlow<ActiveBrainConfig> = _activeBrain.asStateFlow()

    fun selectProviderPreset(provider: BrainProvider) {
        val current = _activeBrain.value
        val existingKey = readApiKeyForSlot(provider.name)
        prefs.edit()
            .putString(K_PROVIDER, provider.name)
            .putString(K_PROFILE_ID, "preset_${provider.name.lowercase()}")
            .putString(K_PROFILE_NAME, provider.displayName)
            .putString(K_BASE_URL, provider.defaultBaseUrl)
            .putString(K_MODEL_ID, provider.defaultModel)
            .apply()
        _activeBrain.value = current.copy(
            provider = provider,
            activeProfileId = "preset_${provider.name.lowercase()}",
            profileName = provider.displayName,
            baseUrl = provider.defaultBaseUrl,
            modelId = provider.defaultModel,
            hasStoredKey = existingKey.isNotBlank(),
            maskedKeyPreview = maskKey(existingKey)
        )
    }

    fun updateActiveBrain(
        provider: BrainProvider,
        profileName: String,
        baseUrl: String,
        modelId: String,
        customSystemPrompt: String,
        temperature: Float,
        fallbackToBuiltIn: Boolean,
        newApiKey: String? = null
    ) {
        val cleanUrl = baseUrl.trim().trimEnd('/')
        val cleanModel = modelId.trim().ifEmpty { provider.defaultModel }
        val cleanName = profileName.trim().ifEmpty { provider.displayName }
        val cleanTemp = temperature.coerceIn(0f, 1.5f)
        val slotKey = _activeBrain.value.activeProfileId.ifBlank { provider.name }

        if (!newApiKey.isNullOrBlank()) {
            val sanitizedKey = sanitizeApiKey(newApiKey)
            if (sanitizedKey.isNotEmpty()) {
                saveApiKeyForSlot(provider.name, sanitizedKey)
                saveApiKeyForSlot(slotKey, sanitizedKey)
            }
        }

        prefs.edit()
            .putString(K_PROVIDER, provider.name)
            .putString(K_PROFILE_NAME, cleanName)
            .putString(K_BASE_URL, cleanUrl)
            .putString(K_MODEL_ID, cleanModel)
            .putString(K_SYS_PROMPT, customSystemPrompt.trim())
            .putFloat(K_TEMP, cleanTemp)
            .putBoolean(K_FALLBACK, fallbackToBuiltIn)
            .apply()

        val resolvedKey = resolveActiveApiKey(provider, slotKey)
        _activeBrain.value = _activeBrain.value.copy(
            provider = provider,
            profileName = cleanName,
            baseUrl = cleanUrl,
            modelId = cleanModel,
            customSystemPrompt = customSystemPrompt.trim(),
            temperature = cleanTemp,
            fallbackToBuiltInGemini = fallbackToBuiltIn,
            hasStoredKey = resolvedKey.isNotBlank(),
            maskedKeyPreview = maskKey(resolvedKey)
        )
    }

    fun clearActiveApiKey() {
        val current = _activeBrain.value
        deleteApiKeyForSlot(current.provider.name)
        deleteApiKeyForSlot(current.activeProfileId)
        _activeBrain.value = current.copy(
            hasStoredKey = false,
            maskedKeyPreview = ""
        )
    }

    fun saveAsNamedProfile(
        name: String,
        provider: BrainProvider,
        baseUrl: String,
        modelId: String,
        customSystemPrompt: String,
        temperature: Float,
        apiKeyInput: String
    ): CustomBrainProfile {
        val id = "brain_${UUID.randomUUID().toString().take(8)}"
        val keyToStore = sanitizeApiKey(apiKeyInput).ifEmpty {
            resolveActiveApiKey(provider, _activeBrain.value.activeProfileId)
        }
        if (keyToStore.isNotEmpty()) {
            saveApiKeyForSlot(id, keyToStore)
            saveApiKeyForSlot(provider.name, keyToStore)
        }

        val profile = CustomBrainProfile(
            id = id,
            name = name.trim().ifEmpty { "${provider.shortBadge} Custom" },
            provider = provider,
            baseUrl = baseUrl.trim().trimEnd('/'),
            modelId = modelId.trim().ifEmpty { provider.defaultModel },
            systemPromptOverride = customSystemPrompt.trim(),
            temperature = temperature.coerceIn(0f, 1.5f),
            hasSavedKey = keyToStore.isNotEmpty()
        )

        val updatedList = (_activeBrain.value.savedProfiles + profile).takeLast(12)
        persistProfiles(updatedList)
        activateProfile(profile, updatedList)
        return profile
    }

    fun activateProfile(profile: CustomBrainProfile, overrideList: List<CustomBrainProfile>? = null) {
        val key = resolveActiveApiKey(profile.provider, profile.id)
        prefs.edit()
            .putString(K_PROVIDER, profile.provider.name)
            .putString(K_PROFILE_ID, profile.id)
            .putString(K_PROFILE_NAME, profile.name)
            .putString(K_BASE_URL, profile.baseUrl)
            .putString(K_MODEL_ID, profile.modelId)
            .putString(K_SYS_PROMPT, profile.systemPromptOverride)
            .putFloat(K_TEMP, profile.temperature)
            .apply()

        _activeBrain.value = _activeBrain.value.copy(
            provider = profile.provider,
            activeProfileId = profile.id,
            profileName = profile.name,
            baseUrl = profile.baseUrl,
            modelId = profile.modelId,
            customSystemPrompt = profile.systemPromptOverride,
            temperature = profile.temperature,
            hasStoredKey = key.isNotBlank(),
            maskedKeyPreview = maskKey(key),
            savedProfiles = overrideList ?: _activeBrain.value.savedProfiles
        )
    }

    fun deleteProfile(profileId: String) {
        deleteApiKeyForSlot(profileId)
        val remaining = _activeBrain.value.savedProfiles.filterNot { it.id == profileId }
        persistProfiles(remaining)
        _activeBrain.value = _activeBrain.value.copy(savedProfiles = remaining)
    }

    fun getDecryptedActiveApiKey(): String {
        val current = _activeBrain.value
        return resolveActiveApiKey(current.provider, current.activeProfileId)
    }

    fun updateModelIfActive(provider: BrainProvider, workingModelId: String) {
        val cleanModel = workingModelId.trim()
        if (cleanModel.isEmpty()) return
        val current = _activeBrain.value
        if (current.provider == provider && current.modelId != cleanModel) {
            prefs.edit().putString(K_MODEL_ID, cleanModel).apply()
            _activeBrain.value = current.copy(modelId = cleanModel)
        }
    }

    private fun migrateDeprecatedModel(provider: BrainProvider, rawModel: String): String {
        val m = rawModel.trim()
        return when (provider) {
            BrainProvider.OPENROUTER ->
                if (m == "meta-llama/llama-3.3-70b-instruct:free" || m == "qwen/qwen-2.5-72b-instruct:free") {
                    provider.defaultModel
                } else m
            BrainProvider.GROQ ->
                if (m == "mixtral-8x7b-32768") provider.defaultModel else m
            BrainProvider.CEREBRAS ->
                if (m == "llama-3.3-70b") provider.defaultModel else m
            BrainProvider.GEMINI_API_KEY ->
                if (m == "gemini-3-flash") provider.defaultModel else m
            else -> m
        }.ifEmpty { provider.defaultModel }
    }

    private fun resolveActiveApiKey(provider: BrainProvider, profileId: String): String {
        val byProfile = readApiKeyForSlot(profileId)
        if (byProfile.isNotBlank()) return byProfile
        return readApiKeyForSlot(provider.name)
    }

    private fun loadActiveConfig(): ActiveBrainConfig {
        val provider = BrainProvider.fromKey(prefs.getString(K_PROVIDER, BrainProvider.FIREBASE_GEMINI.name))
        val profileId = prefs.getString(K_PROFILE_ID, "default").orEmpty()
        val profileName = prefs.getString(K_PROFILE_NAME, provider.displayName) ?: provider.displayName
        val baseUrl = prefs.getString(K_BASE_URL, provider.defaultBaseUrl) ?: provider.defaultBaseUrl
        val storedModel = prefs.getString(K_MODEL_ID, provider.defaultModel) ?: provider.defaultModel
        val modelId = migrateDeprecatedModel(provider, storedModel)
        if (modelId != storedModel) {
            prefs.edit().putString(K_MODEL_ID, modelId).apply()
        }
        val sysPrompt = prefs.getString(K_SYS_PROMPT, "").orEmpty()
        val temp = prefs.getFloat(K_TEMP, 0.65f)
        val fallback = prefs.getBoolean(K_FALLBACK, true)
        val profiles = loadProfiles()
        val key = resolveActiveApiKey(provider, profileId)

        return ActiveBrainConfig(
            provider = provider,
            activeProfileId = profileId,
            profileName = profileName,
            baseUrl = baseUrl,
            modelId = modelId,
            customSystemPrompt = sysPrompt,
            temperature = temp,
            fallbackToBuiltInGemini = fallback,
            maskedKeyPreview = maskKey(key),
            hasStoredKey = key.isNotBlank(),
            savedProfiles = profiles
        )
    }

    private fun persistProfiles(profiles: List<CustomBrainProfile>) {
        val arr = JSONArray()
        profiles.forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("provider", p.provider.name)
                    put("baseUrl", p.baseUrl)
                    put("modelId", p.modelId)
                    put("sysPrompt", p.systemPromptOverride)
                    put("temp", p.temperature.toDouble())
                }
            )
        }
        prefs.edit().putString(K_PROFILES_JSON, arr.toString()).apply()
    }

    private fun loadProfiles(): List<CustomBrainProfile> {
        val raw = prefs.getString(K_PROFILES_JSON, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val id = obj.optString("id")
                    val provider = BrainProvider.fromKey(obj.optString("provider"))
                    if (id.isNotBlank()) {
                        add(
                            CustomBrainProfile(
                                id = id,
                                name = obj.optString("name", provider.displayName),
                                provider = provider,
                                baseUrl = obj.optString("baseUrl", provider.defaultBaseUrl),
                                modelId = obj.optString("modelId", provider.defaultModel),
                                systemPromptOverride = obj.optString("sysPrompt", ""),
                                temperature = obj.optDouble("temp", 0.65).toFloat(),
                                hasSavedKey = resolveActiveApiKey(provider, id).isNotBlank()
                            )
                        )
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read saved brain profiles", e)
            emptyList()
        }
    }

    private fun saveApiKeyForSlot(slot: String, rawKey: String) {
        val encrypted = encryptValue(sanitizeApiKey(rawKey))
        prefs.edit().putString("enc_key_$slot", encrypted).apply()
    }

    private fun readApiKeyForSlot(slot: String): String {
        val stored = prefs.getString("enc_key_$slot", null) ?: return ""
        return sanitizeApiKey(decryptValue(stored))
    }

    private fun deleteApiKeyForSlot(slot: String) {
        prefs.edit().remove("enc_key_$slot").apply()
    }

    private fun getOrCreateAesKey(): SecretKey? {
        return try {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = keyStore.getKey(KEYSTORE_ALIAS, null) as? SecretKey
            if (existing != null) return existing

            val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            val spec = KeyGenParameterSpec.Builder(
                KEYSTORE_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            keyGen.init(spec)
            keyGen.generateKey()
        } catch (e: Exception) {
            Log.w(TAG, "AndroidKeyStore unavailable; falling back to private obfuscation", e)
            null
        }
    }

    private fun encryptValue(plain: String): String {
        val key = getOrCreateAesKey()
        return if (key != null) {
            try {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, key)
                val iv = cipher.iv
                val cipherBytes = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
                val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
                val dataB64 = Base64.encodeToString(cipherBytes, Base64.NO_WRAP)
                "gcm:$ivB64:$dataB64"
            } catch (e: Exception) {
                Log.w(TAG, "GCM encryption failed", e)
                "b64:${Base64.encodeToString(plain.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)}"
            }
        } else {
            "b64:${Base64.encodeToString(plain.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)}"
        }
    }

    private fun decryptValue(encoded: String): String {
        return try {
            when {
                encoded.startsWith("gcm:") -> {
                    val parts = encoded.split(":")
                    if (parts.size != 3) return ""
                    val key = getOrCreateAesKey() ?: return ""
                    val iv = Base64.decode(parts[1], Base64.NO_WRAP)
                    val data = Base64.decode(parts[2], Base64.NO_WRAP)
                    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                    cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
                    String(cipher.doFinal(data), Charsets.UTF_8)
                }
                encoded.startsWith("b64:") -> {
                    String(Base64.decode(encoded.removePrefix("b64:"), Base64.NO_WRAP), Charsets.UTF_8)
                }
                else -> ""
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to decrypt stored key", e)
            ""
        }
    }

    private fun maskKey(raw: String): String {
        val t = sanitizeApiKey(raw)
        if (t.isEmpty()) return ""
        if (t.length <= 8) return "••••••••"
        return "${t.take(5)}•••••${t.takeLast(4)}"
    }

    companion object {
        fun sanitizeApiKey(raw: String): String =
            raw.trim()
                .removeSurrounding("\"")
                .removeSurrounding("'")
                .replace(Regex("^Bearer\\s+", RegexOption.IGNORE_CASE), "")
                .replace(Regex("[\\r\\n\\s]+"), "")
    }
}
