package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.isFirebaseInitialized
import com.example.data.ActiveBrainConfig
import com.example.data.ApprovalActionType
import com.example.data.AuditLogEntity
import com.example.data.BrainProvider
import com.example.data.ChatMessageEntity
import com.example.data.CustomBrainProfile
import com.example.data.MemoryFactEntity
import com.example.data.OrbState
import com.example.data.OrbStyle
import com.example.data.PendingApprovalAction
import com.example.data.ReminderEntity
import com.example.data.ReplyStyle
import com.example.data.SecureBrainVault
import com.example.data.UltronDatabase
import com.example.data.UltronRepository
import com.example.data.UltronSettings
import com.example.ui.theme.UltronAccent
import com.example.ultron.ai.BrainTestResult
import com.example.ultron.ai.CustomBrainClient
import com.example.ultron.ai.UltronBrain
import com.example.ultron.engine.FastPathEngine
import com.example.ultron.engine.FastPathResult
import com.example.ultron.safety.UltronSafetyGuard
import com.example.ultron.voice.UltronVoiceController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "UltronViewModel"

data class UltronUiState(
    val orbState: OrbState = OrbState.IDLE,
    val rmsLevel: Float = 0f,
    val liveCaption: String = "",
    val streamingReply: String = "",
    val activeToolLabel: String = "",
    val statusBanner: String? = null,
    val errorMessage: String? = null,
    val pendingApproval: PendingApprovalAction? = null,
    val attachedImageUri: Uri? = null,
    val isDemoRunning: Boolean = false,
    val totalRedactedSession: Int = 0,
    val lastLatencyMs: Long = 0L,
    val lastRouteLabel: String = "STANDBY",
    val messages: List<ChatMessageEntity> = emptyList(),
    val memories: List<MemoryFactEntity> = emptyList(),
    val reminders: List<ReminderEntity> = emptyList(),
    val auditLogs: List<AuditLogEntity> = emptyList(),
    val settings: UltronSettings = UltronSettings(),
    val brainConfig: ActiveBrainConfig = ActiveBrainConfig(),
    val isTestingBrain: Boolean = false,
    val brainTestResult: BrainTestResult? = null,
    val showVoicePopupFallback: Boolean = false,
    val isBuiltInFirebaseAvailable: Boolean = true,
    val suggestBrainSetup: Boolean = false,
    val isFetchingModels: Boolean = false,
    val discoveredModels: List<String> = emptyList()
)

class UltronViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val database = UltronDatabase.getInstance(appContext)
    private val repository = UltronRepository(appContext, database.ultronDao())
    private val brainVault = SecureBrainVault(appContext)
    private val fastPath = FastPathEngine(appContext, repository)
    private val brain = UltronBrain()
    private val customBrainClient = CustomBrainClient()

    private val _orbState = MutableStateFlow(OrbState.IDLE)
    private val _rmsLevel = MutableStateFlow(0f)
    private val _liveCaption = MutableStateFlow("")
    private val _streamingReply = MutableStateFlow("")
    private val _activeToolLabel = MutableStateFlow("")
    private val _statusBanner = MutableStateFlow<String?>(null)
    private val _errorMessage = MutableStateFlow<String?>(null)
    private val _pendingApproval = MutableStateFlow<PendingApprovalAction?>(null)
    private val _attachedImageUri = MutableStateFlow<Uri?>(null)
    private val _isDemoRunning = MutableStateFlow(false)
    private val _totalRedacted = MutableStateFlow(0)
    private val _lastLatencyMs = MutableStateFlow(0L)
    private val _lastRouteLabel = MutableStateFlow("STANDBY")
    private val _isTestingBrain = MutableStateFlow(false)
    private val _brainTestResult = MutableStateFlow<BrainTestResult?>(null)
    private val _showVoicePopupFallback = MutableStateFlow(false)
    private val _isBuiltInFirebaseAvailable = MutableStateFlow(isFirebaseInitialized(appContext))
    private val _suggestBrainSetup = MutableStateFlow(false)
    private val _isFetchingModels = MutableStateFlow(false)
    private val _discoveredModels = MutableStateFlow<List<String>>(emptyList())

    private var activeCommandJob: Job? = null
    private var orbDemoJob: Job? = null

    init {
        if (!_isBuiltInFirebaseAvailable.value && brainVault.activeBrain.value.provider == BrainProvider.FIREBASE_GEMINI) {
            _suggestBrainSetup.value = true
            _statusBanner.value = "Built-in Gemini isn't bundled in this APK build. Local commands work now, or tap Setup Free Brain Key to connect Groq, OpenRouter, NVIDIA NIM, or a Gemini API key."
        }
    }

    private val voiceController = UltronVoiceController(
        context = appContext,
        onListeningChanged = { listening ->
            if (listening) {
                cancelOrbDemo()
                _errorMessage.value = null
                _showVoicePopupFallback.value = false
                _orbState.value = OrbState.LISTENING
                _liveCaption.value = "Listening…"
            } else if (_orbState.value == OrbState.LISTENING) {
                _orbState.value = if (_pendingApproval.value != null) OrbState.APPROVAL_PENDING else OrbState.IDLE
            }
        },
        onRmsChanged = { rms ->
            _rmsLevel.value = rms
        },
        onPartialResult = { partial ->
            _liveCaption.value = partial
        },
        onFinalResult = { spoken ->
            _showVoicePopupFallback.value = false
            _liveCaption.value = spoken
            submitCommand(spoken, fromVoice = true)
        },
        onSpeechError = { err, suggestPopup ->
            _statusBanner.value = err
            _showVoicePopupFallback.value = suggestPopup
            if (_orbState.value == OrbState.LISTENING) {
                _orbState.value = if (_pendingApproval.value != null) OrbState.APPROVAL_PENDING else OrbState.IDLE
            }
        },
        onSpeakingChanged = { speaking ->
            if (speaking) {
                _orbState.value = OrbState.SPEAKING
            } else if (_orbState.value == OrbState.SPEAKING) {
                _orbState.value = if (_pendingApproval.value != null) OrbState.APPROVAL_PENDING else OrbState.IDLE
            }
        }
    )

    private data class CoreHudSignals(
        val orbState: OrbState,
        val rmsLevel: Float,
        val liveCaption: String,
        val streamingReply: String,
        val activeToolLabel: String
    )

    private data class MetaHudSignals(
        val statusBanner: String?,
        val errorMessage: String?,
        val pendingApproval: PendingApprovalAction?,
        val attachedImageUri: Uri?,
        val isDemoRunning: Boolean,
        val totalRedacted: Int,
        val lastLatencyMs: Long,
        val lastRouteLabel: String
    )

    private val coreSignalsFlow = combine(
        _orbState,
        _rmsLevel,
        _liveCaption,
        _streamingReply,
        _activeToolLabel
    ) { orb, rms, caption, streaming, tool ->
        CoreHudSignals(orb, rms, caption, streaming, tool)
    }

    private val metaSignalsFlow = combine(
        combine(_statusBanner, _errorMessage, _pendingApproval, _attachedImageUri) { a, b, c, d ->
            listOf(a, b, c, d)
        },
        combine(_isDemoRunning, _totalRedacted, _lastLatencyMs, _lastRouteLabel) { a, b, c, d ->
            listOf(a, b, c, d)
        }
    ) { first, second ->
        MetaHudSignals(
            statusBanner = first[0] as String?,
            errorMessage = first[1] as String?,
            pendingApproval = first[2] as PendingApprovalAction?,
            attachedImageUri = first[3] as Uri?,
            isDemoRunning = second[0] as Boolean,
            totalRedacted = second[1] as Int,
            lastLatencyMs = second[2] as Long,
            lastRouteLabel = second[3] as String
        )
    }

    private val persistedFlow = combine(
        repository.messages,
        repository.memories,
        repository.reminders,
        repository.auditLogs,
        repository.settings
    ) { messages, memories, reminders, logs, settings ->
        PersistedData(messages, memories, reminders, logs, settings)
    }

    private data class PersistedData(
        val messages: List<ChatMessageEntity>,
        val memories: List<MemoryFactEntity>,
        val reminders: List<ReminderEntity>,
        val auditLogs: List<AuditLogEntity>,
        val settings: UltronSettings
    )

    private data class BrainSignals(
        val config: ActiveBrainConfig,
        val isTesting: Boolean,
        val testResult: BrainTestResult?,
        val showVoicePopupFallback: Boolean,
        val isBuiltInFirebaseAvailable: Boolean,
        val suggestBrainSetup: Boolean,
        val isFetchingModels: Boolean,
        val discoveredModels: List<String>
    )

    private val brainSignalsFlow = combine(
        combine(brainVault.activeBrain, _isTestingBrain, _brainTestResult, _isFetchingModels) { a, b, c, d ->
            listOf(a, b, c, d)
        },
        combine(_showVoicePopupFallback, _isBuiltInFirebaseAvailable, _suggestBrainSetup, _discoveredModels) { a, b, c, d ->
            listOf(a, b, c, d)
        }
    ) { first, second ->
        @Suppress("UNCHECKED_CAST")
        BrainSignals(
            config = first[0] as ActiveBrainConfig,
            isTesting = first[1] as Boolean,
            testResult = first[2] as BrainTestResult?,
            isFetchingModels = first[3] as Boolean,
            showVoicePopupFallback = second[0] as Boolean,
            isBuiltInFirebaseAvailable = second[1] as Boolean,
            suggestBrainSetup = second[2] as Boolean,
            discoveredModels = second[3] as List<String>
        )
    }

    val uiState: StateFlow<UltronUiState> = combine(
        coreSignalsFlow,
        metaSignalsFlow,
        persistedFlow,
        brainSignalsFlow
    ) { core, meta, persisted, brainSignals ->
        UltronUiState(
            orbState = core.orbState,
            rmsLevel = core.rmsLevel,
            liveCaption = core.liveCaption,
            streamingReply = core.streamingReply,
            activeToolLabel = core.activeToolLabel,
            statusBanner = meta.statusBanner,
            errorMessage = meta.errorMessage,
            pendingApproval = meta.pendingApproval,
            attachedImageUri = meta.attachedImageUri,
            isDemoRunning = meta.isDemoRunning,
            totalRedactedSession = meta.totalRedacted,
            lastLatencyMs = meta.lastLatencyMs,
            lastRouteLabel = meta.lastRouteLabel,
            messages = persisted.messages,
            memories = persisted.memories,
            reminders = persisted.reminders,
            auditLogs = persisted.auditLogs,
            settings = persisted.settings,
            brainConfig = brainSignals.config,
            isTestingBrain = brainSignals.isTesting,
            brainTestResult = brainSignals.testResult,
            showVoicePopupFallback = brainSignals.showVoicePopupFallback,
            isBuiltInFirebaseAvailable = brainSignals.isBuiltInFirebaseAvailable,
            suggestBrainSetup = brainSignals.suggestBrainSetup,
            isFetchingModels = brainSignals.isFetchingModels,
            discoveredModels = brainSignals.discoveredModels
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = UltronUiState(isBuiltInFirebaseAvailable = isFirebaseInitialized(appContext))
    )

    fun onOrbPrimaryTap(hasAudioPermission: Boolean, requestAudioPermission: () -> Unit) {
        cancelOrbDemo()
        when (_orbState.value) {
            OrbState.SPEAKING -> {
                voiceController.stopSpeaking()
                _statusBanner.value = "Voice playback stopped."
            }
            OrbState.LISTENING -> {
                voiceController.stopListening()
            }
            OrbState.THINKING, OrbState.TOOL_CALL -> {
                activeCommandJob?.cancel()
                _streamingReply.value = ""
                _orbState.value = OrbState.IDLE
                _statusBanner.value = "Current operation halted."
            }
            else -> {
                if (hasAudioPermission) {
                    voiceController.startListening(uiState.value.settings.languageTag)
                } else {
                    requestAudioPermission()
                }
            }
        }
    }

    fun startVoiceListening() {
        cancelOrbDemo()
        _showVoicePopupFallback.value = false
        voiceController.startListening(uiState.value.settings.languageTag)
    }

    fun buildSystemVoicePopupIntent() =
        voiceController.buildSystemVoiceDialogIntent(uiState.value.settings.languageTag)

    fun releaseMicOnPause() {
        voiceController.stopListening()
    }

    fun stopVoiceOutput() {
        voiceController.stopSpeaking()
    }

    fun attachImage(uri: Uri?) {
        _attachedImageUri.value = uri
        if (uri != null) {
            _statusBanner.value = "Photo attached for Ultron Vision analysis."
        }
    }

    fun dismissBanner() {
        _statusBanner.value = null
        _errorMessage.value = null
        _showVoicePopupFallback.value = false
        _suggestBrainSetup.value = false
    }

    fun showStatusBanner(message: String) {
        _statusBanner.value = message
    }

    fun speakMessage(text: String) {
        val settings = uiState.value.settings
        val spoken = UltronSafetyGuard.cleanForSpeech(text, settings.creatorName)
        voiceController.speak(spoken, settings)
    }

    fun toggleOrbDemoTour() {
        if (_isDemoRunning.value) {
            cancelOrbDemo()
            return
        }
        voiceController.stopListening()
        voiceController.stopSpeaking()
        _isDemoRunning.value = true
        _statusBanner.value = "Orb Tour active — cycling all OpenUltron neural states."
        orbDemoJob = viewModelScope.launch {
            val sequence = listOf(
                OrbState.IDLE to 0.0f,
                OrbState.LISTENING to 0.72f,
                OrbState.THINKING to 0.4f,
                OrbState.TOOL_CALL to 0.5f,
                OrbState.APPROVAL_PENDING to 0.3f,
                OrbState.SPEAKING to 0.85f,
                OrbState.ERROR to 0.2f
            )
            for ((state, simRms) in sequence) {
                _orbState.value = state
                _rmsLevel.value = simRms
                _liveCaption.value = "${state.label} · ${state.detail}"
                delay(1_900L)
            }
            _isDemoRunning.value = false
            _rmsLevel.value = 0f
            _liveCaption.value = ""
            _orbState.value = if (_pendingApproval.value != null) OrbState.APPROVAL_PENDING else OrbState.IDLE
            _statusBanner.value = "Orb Tour complete."
        }
    }

    private fun cancelOrbDemo() {
        orbDemoJob?.cancel()
        orbDemoJob = null
        if (_isDemoRunning.value) {
            _isDemoRunning.value = false
            _rmsLevel.value = 0f
            _orbState.value = if (_pendingApproval.value != null) OrbState.APPROVAL_PENDING else OrbState.IDLE
        }
    }

    fun submitCommand(rawInput: String, fromVoice: Boolean = false) {
        val trimmed = rawInput.trim()
        val imageUri = _attachedImageUri.value
        if (trimmed.isEmpty() && imageUri == null) return

        cancelOrbDemo()
        _errorMessage.value = null
        _statusBanner.value = null
        _suggestBrainSetup.value = false

        val settings = uiState.value.settings
        val channel = when {
            imageUri != null -> "VISION"
            fromVoice -> "VOICE"
            else -> "TEXT"
        }

        // Barge-in stop-word check (just like UltronPage.tsx)
        if (settings.bargeInEnabled && imageUri == null && UltronSafetyGuard.isStopWord(trimmed)) {
            voiceController.stopSpeaking()
            activeCommandJob?.cancel()
            _orbState.value = OrbState.IDLE
            _statusBanner.value = "Ultron silenced."
            return
        }

        // Check active Approval Gate confirmation first (just like ultron_brain.py)
        val pending = _pendingApproval.value
        if (pending != null && imageUri == null) {
            if (UltronSafetyGuard.isApprovalYes(trimmed)) {
                approvePendingAction()
                return
            } else if (UltronSafetyGuard.isApprovalNo(trimmed)) {
                discardPendingAction()
                return
            }
        }

        activeCommandJob?.cancel()
        activeCommandJob = viewModelScope.launch {
            val startMs = System.currentTimeMillis()
            val redaction = if (settings.privacyShieldEnabled) {
                UltronSafetyGuard.redact(trimmed)
            } else {
                UltronSafetyGuard.RedactionResult(trimmed, 0, emptyList())
            }

            if (redaction.redactedCount > 0) {
                _totalRedacted.value += redaction.redactedCount
                val cats = redaction.categories.joinToString(", ")
                _statusBanner.value = "Privacy Shield redacted ${redaction.redactedCount} item(s): $cats"
                repository.logAction(
                    channel = "SHIELD",
                    tool = "secret_redactor",
                    summary = "Stripped ${redaction.redactedCount} sensitive value(s) [$cats] before processing.",
                    outcome = "REDACTED"
                )
            }

            val displayPrompt = if (redaction.sanitizedText.isBlank() && imageUri != null) {
                "Analyze this image"
            } else {
                redaction.sanitizedText
            }

            repository.addMessage(
                ChatMessageEntity(
                    role = "user",
                    content = displayPrompt,
                    routeLabel = channel,
                    redactedCount = redaction.redactedCount,
                    hasAttachment = imageUri != null
                )
            )

            // Try sub-second local fast-path when no image is attached
            if (imageUri == null) {
                _orbState.value = OrbState.TOOL_CALL
                _activeToolLabel.value = "LOCAL FAST-PATH"
                val fastResult = fastPath.tryHandle(redaction.sanitizedText, settings)
                when (fastResult) {
                    is FastPathResult.InstantReply -> {
                        val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                        val clean = UltronSafetyGuard.cleanForSpeech(fastResult.reply, settings.creatorName)
                        _lastLatencyMs.value = elapsed
                        _lastRouteLabel.value = "LOCAL · ${fastResult.toolName.uppercase()}"
                        repository.addMessage(
                            ChatMessageEntity(
                                role = "assistant",
                                content = clean,
                                routeLabel = "LOCAL FAST-PATH",
                                latencyMs = elapsed
                            )
                        )
                        repository.logAction(
                            channel = channel,
                            tool = fastResult.toolName,
                            summary = displayPrompt,
                            outcome = "OK"
                        )
                        _activeToolLabel.value = ""
                        finishWithOptionalSpeech(clean, settings)
                        return@launch
                    }
                    is FastPathResult.ProposeApproval -> {
                        val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                        val clean = UltronSafetyGuard.cleanForSpeech(fastResult.reply, settings.creatorName)
                        _lastLatencyMs.value = elapsed
                        _lastRouteLabel.value = "APPROVAL GATE"
                        _pendingApproval.value = fastResult.action
                        _orbState.value = OrbState.APPROVAL_PENDING
                        _activeToolLabel.value = ""
                        repository.addMessage(
                            ChatMessageEntity(
                                role = "assistant",
                                content = clean,
                                routeLabel = "APPROVAL GATE",
                                latencyMs = elapsed
                            )
                        )
                        repository.logAction(
                            channel = "GATE",
                            tool = fastResult.toolName,
                            summary = "Held action: ${fastResult.action.title} (${fastResult.action.summary})",
                            outcome = "HELD"
                        )
                        if (settings.autoSpeak) {
                            voiceController.speak(clean, settings)
                        }
                        return@launch
                    }
                    FastPathResult.NotHandled -> Unit
                }
            }

            // Route to active brain: Custom OpenAI-compatible Brain OR Built-in Firebase AI Logic
            val activeBrain = brainVault.activeBrain.value
            val useCustomProvider = activeBrain.provider != BrainProvider.FIREBASE_GEMINI
            val firebaseReady = isFirebaseInitialized(appContext)
            _isBuiltInFirebaseAvailable.value = firebaseReady

            if (!useCustomProvider && !firebaseReady) {
                _attachedImageUri.value = null
                val lowerPrompt = displayPrompt.lowercase()
                val isGreetingOrHelp = imageUri == null && (
                    lowerPrompt.contains("what can you do") ||
                        lowerPrompt.contains("capabilities") ||
                        lowerPrompt == "help" ||
                        lowerPrompt.startsWith("hi") ||
                        lowerPrompt.startsWith("hello") ||
                        lowerPrompt.startsWith("hey")
                    )
                if (isGreetingOrHelp) {
                    val honorific = settings.callMe.trim().let { if (it.isNotEmpty()) ", $it" else "" }
                    val localOverview = "Local neural systems are active$honorific. Right now I can handle time, date, battery, media volume, arithmetic, local memories and reminders, privacy redaction, and approval-gated emails, SMS, calls, or web searches. To unlock cloud AI chat and vision in this APK, tap Setup Free Brain Key and connect a free Groq, OpenRouter, NVIDIA NIM, Cerebras, or Gemini API key."
                    val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                    _lastLatencyMs.value = elapsed
                    _lastRouteLabel.value = "LOCAL · CAPABILITIES"
                    _suggestBrainSetup.value = true
                    _statusBanner.value = "Cloud AI requires a free Custom Brain key in this APK build."
                    repository.addMessage(
                        ChatMessageEntity(
                            role = "assistant",
                            content = localOverview,
                            routeLabel = "LOCAL CAPABILITIES",
                            latencyMs = elapsed
                        )
                    )
                    repository.logAction(channel, "local_capabilities", displayPrompt, "OK")
                    finishWithOptionalSpeech(localOverview, settings)
                } else {
                    _orbState.value = OrbState.ERROR
                    _suggestBrainSetup.value = true
                    _errorMessage.value = "Built-in Gemini isn't configured in this APK build. Tap Setup Free Brain Key below to connect a free Groq, OpenRouter, NVIDIA NIM, Cerebras, or Gemini API key."
                    repository.logAction(channel, "firebase_ai", "Built-in FirebaseApp not initialized in APK", "ERROR")
                }
                return@launch
            }

            _orbState.value = OrbState.THINKING
            _activeToolLabel.value = when {
                imageUri != null -> "${activeBrain.provider.shortBadge} · VISION"
                else -> activeBrain.profileName.uppercase()
            }
            _streamingReply.value = ""

            try {
                val bitmap = if (imageUri != null) {
                    decodeScaledBitmap(imageUri)
                } else {
                    null
                }
                _attachedImageUri.value = null

                val historySnapshot = uiState.value.messages
                val memoriesSnapshot = repository.getRecentMemories()

                val streamResult = if (useCustomProvider) {
                    val customKey = brainVault.getDecryptedActiveApiKey()
                    try {
                        customBrainClient.streamReply(
                            config = activeBrain,
                            apiKey = customKey,
                            sanitizedPrompt = displayPrompt,
                            historyMessages = historySnapshot,
                            memories = memoriesSnapshot,
                            settings = settings,
                            attachedBitmap = bitmap,
                            onDelta = { partial ->
                                _streamingReply.value = UltronSafetyGuard.cleanForSpeech(partial, settings.creatorName)
                            }
                        )
                    } catch (customError: Exception) {
                        if (customError is CancellationException) throw customError
                        if (activeBrain.fallbackToBuiltInGemini && firebaseReady) {
                            Log.w(TAG, "Custom brain ${activeBrain.provider.name} failed; falling back to Built-in Gemini", customError)
                            _statusBanner.value = "${activeBrain.provider.shortBadge} unavailable (${customError.localizedMessage?.take(60)}); fell back to Built-in Gemini."
                            _streamingReply.value = ""
                            brain.streamReply(
                                sanitizedPrompt = displayPrompt,
                                historyMessages = historySnapshot,
                                memories = memoriesSnapshot,
                                settings = settings,
                                attachedBitmap = bitmap,
                                customPersonaOverride = activeBrain.customSystemPrompt,
                                temperature = activeBrain.temperature,
                                onDelta = { partial ->
                                    _streamingReply.value = UltronSafetyGuard.cleanForSpeech(partial, settings.creatorName)
                                }
                            )
                        } else {
                            throw customError
                        }
                    }
                } else {
                    brain.streamReply(
                        sanitizedPrompt = displayPrompt,
                        historyMessages = historySnapshot,
                        memories = memoriesSnapshot,
                        settings = settings,
                        attachedBitmap = bitmap,
                        customPersonaOverride = activeBrain.customSystemPrompt,
                        temperature = activeBrain.temperature,
                        onDelta = { partial ->
                            _streamingReply.value = UltronSafetyGuard.cleanForSpeech(partial, settings.creatorName)
                        }
                    )
                }

                val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                streamResult.resolvedModelId?.let { resolved ->
                    brainVault.updateModelIfActive(activeBrain.provider, resolved)
                }
                val finalClean = UltronSafetyGuard.cleanForSpeech(streamResult.text, settings.creatorName)
                _streamingReply.value = ""
                _activeToolLabel.value = ""

                if (finalClean.isBlank()) {
                    _orbState.value = OrbState.ERROR
                    _errorMessage.value = "Ultron received an empty response from the model."
                    repository.logAction(channel, "firebase_ai", "Empty response", "ERROR")
                } else {
                    _lastLatencyMs.value = elapsed
                    _lastRouteLabel.value = streamResult.modelUsed
                    repository.addMessage(
                        ChatMessageEntity(
                            role = "assistant",
                            content = finalClean,
                            routeLabel = streamResult.modelUsed,
                            latencyMs = elapsed
                        )
                    )
                    repository.logAction(
                        channel = channel,
                        tool = streamResult.modelUsed,
                        summary = "${displayPrompt.take(120)} (${elapsed}ms)",
                        outcome = "OK"
                    )
                    finishWithOptionalSpeech(finalClean, settings)
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Ultron AI inference timed out after fallback", e)
                _streamingReply.value = ""
                _activeToolLabel.value = ""
                _orbState.value = OrbState.ERROR
                _errorMessage.value = "Neural request timed out after fallback. Please try again."
                repository.logAction(channel, "firebase_ai", "Timeout after failover", "ERROR")
            } catch (e: CancellationException) {
                _streamingReply.value = ""
                _activeToolLabel.value = ""
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Ultron AI inference failed", e)
                _streamingReply.value = ""
                _activeToolLabel.value = ""
                _orbState.value = OrbState.ERROR
                _errorMessage.value = e.localizedMessage ?: "Neural inference failed."
                repository.logAction(channel, "firebase_ai", e.localizedMessage ?: "Error", "ERROR")
            }
        }
    }

    private fun finishWithOptionalSpeech(text: String, settings: UltronSettings) {
        if (settings.autoSpeak) {
            voiceController.speak(text, settings)
        } else {
            _orbState.value = if (_pendingApproval.value != null) OrbState.APPROVAL_PENDING else OrbState.IDLE
        }
    }

    fun approvePendingAction() {
        val action = _pendingApproval.value ?: return
        _pendingApproval.value = null
        viewModelScope.launch {
            _orbState.value = OrbState.TOOL_CALL
            if (action.type == ApprovalActionType.CLEAR_HISTORY) {
                repository.clearMessages()
            }
            val resultText = fastPath.executeApprovedAction(action)
            repository.logAction(
                channel = "GATE",
                tool = action.type.name,
                summary = "Approved: ${action.title} — ${action.summary}",
                outcome = "APPROVED"
            )
            repository.addMessage(
                ChatMessageEntity(
                    role = "assistant",
                    content = resultText,
                    routeLabel = "GATE APPROVED",
                    latencyMs = 15L
                )
            )
            _statusBanner.value = "Approved: ${action.title}"
            finishWithOptionalSpeech(resultText, uiState.value.settings)
        }
    }

    fun discardPendingAction() {
        val action = _pendingApproval.value ?: return
        _pendingApproval.value = null
        viewModelScope.launch {
            repository.logAction(
                channel = "GATE",
                tool = action.type.name,
                summary = "Discarded: ${action.title}",
                outcome = "DISCARDED"
            )
            val msg = "Action discarded. ${action.title} was not executed."
            repository.addMessage(
                ChatMessageEntity(
                    role = "assistant",
                    content = msg,
                    routeLabel = "GATE DISCARDED",
                    latencyMs = 5L
                )
            )
            _statusBanner.value = "Discarded: ${action.title}"
            _orbState.value = OrbState.IDLE
        }
    }

    // Memory & Reminder Vault CRUD
    fun addMemory(fact: String, category: String = "Personal") {
        if (fact.isBlank()) return
        viewModelScope.launch {
            repository.addMemory(fact, category)
            repository.logAction("VAULT", "memory_add", fact.take(100), "OK")
        }
    }

    fun deleteMemory(id: Long) {
        viewModelScope.launch {
            repository.deleteMemory(id)
            repository.logAction("VAULT", "memory_delete", "Removed memory #$id", "OK")
        }
    }

    fun addReminder(title: String, dueLabel: String = "Today") {
        if (title.isBlank()) return
        viewModelScope.launch {
            repository.addReminder(title, dueLabel)
            repository.logAction("VAULT", "reminder_add", title.take(100), "OK")
        }
    }

    fun toggleReminder(id: Long, done: Boolean) {
        viewModelScope.launch {
            repository.toggleReminder(id, done)
        }
    }

    fun deleteReminder(id: Long) {
        viewModelScope.launch {
            repository.deleteReminder(id)
        }
    }

    fun clearAuditLogs() {
        viewModelScope.launch {
            repository.clearAuditLogs()
        }
    }

    // Settings updates
    fun setAccent(accent: UltronAccent) = viewModelScope.launch {
        repository.updateSettings { it.copy(accent = accent) }
    }

    fun setOrbStyle(style: OrbStyle) = viewModelScope.launch {
        repository.updateSettings { it.copy(orbStyle = style) }
    }

    fun setReplyStyle(style: ReplyStyle) = viewModelScope.launch {
        repository.updateSettings { it.copy(replyStyle = style) }
    }

    fun setCallMe(value: String) = viewModelScope.launch {
        repository.updateSettings { it.copy(callMe = value.take(24)) }
    }

    fun setCreatorName(value: String) = viewModelScope.launch {
        repository.updateSettings { it.copy(creatorName = value.take(36)) }
    }

    fun setLanguageTag(tag: String) = viewModelScope.launch {
        repository.updateSettings { it.copy(languageTag = tag) }
    }

    fun setAutoSpeak(enabled: Boolean) = viewModelScope.launch {
        repository.updateSettings { it.copy(autoSpeak = enabled) }
        if (!enabled) voiceController.stopSpeaking()
    }

    fun setVoicePitch(pitch: Float) = viewModelScope.launch {
        repository.updateSettings { it.copy(voicePitch = pitch) }
    }

    fun setVoiceRate(rate: Float) = viewModelScope.launch {
        repository.updateSettings { it.copy(voiceRate = rate) }
    }

    fun setPrivacyShield(enabled: Boolean) = viewModelScope.launch {
        repository.updateSettings { it.copy(privacyShieldEnabled = enabled) }
    }

    fun setBargeIn(enabled: Boolean) = viewModelScope.launch {
        repository.updateSettings { it.copy(bargeInEnabled = enabled) }
    }

    // Custom Brain Studio actions
    fun selectBrainProviderPreset(provider: BrainProvider) {
        _brainTestResult.value = null
        _discoveredModels.value = emptyList()
        brainVault.selectProviderPreset(provider)
    }

    fun applyBrainConfig(
        provider: BrainProvider,
        profileName: String,
        baseUrl: String,
        modelId: String,
        customSystemPrompt: String,
        temperature: Float,
        fallbackToBuiltIn: Boolean,
        apiKeyInput: String
    ) {
        _brainTestResult.value = null
        brainVault.updateActiveBrain(
            provider = provider,
            profileName = profileName,
            baseUrl = baseUrl,
            modelId = modelId,
            customSystemPrompt = customSystemPrompt,
            temperature = temperature,
            fallbackToBuiltIn = fallbackToBuiltIn,
            newApiKey = SecureBrainVault.sanitizeApiKey(apiKeyInput).takeIf { it.isNotBlank() }
        )
        _suggestBrainSetup.value = false
        _errorMessage.value = null
        _orbState.value = if (_pendingApproval.value != null) OrbState.APPROVAL_PENDING else OrbState.IDLE
        _statusBanner.value = "Active brain switched to ${profileName.ifBlank { provider.displayName }}."
        viewModelScope.launch {
            repository.logAction(
                channel = "BRAIN",
                tool = provider.name,
                summary = "Activated brain \"${profileName.ifBlank { provider.displayName }}\" (${modelId.ifBlank { provider.defaultModel }})",
                outcome = "OK"
            )
        }
    }

    fun saveNamedBrainProfile(
        name: String,
        provider: BrainProvider,
        baseUrl: String,
        modelId: String,
        customSystemPrompt: String,
        temperature: Float,
        apiKeyInput: String
    ) {
        _brainTestResult.value = null
        val saved = brainVault.saveAsNamedProfile(
            name = name,
            provider = provider,
            baseUrl = baseUrl,
            modelId = modelId,
            customSystemPrompt = customSystemPrompt,
            temperature = temperature,
            apiKeyInput = SecureBrainVault.sanitizeApiKey(apiKeyInput)
        )
        _suggestBrainSetup.value = false
        _errorMessage.value = null
        _statusBanner.value = "Saved custom brain profile \"${saved.name}\"."
        viewModelScope.launch {
            repository.logAction(
                channel = "BRAIN",
                tool = "profile_save",
                summary = "Saved custom brain \"${saved.name}\" (${saved.provider.shortBadge})",
                outcome = "OK"
            )
        }
    }

    fun activateBrainProfile(profile: CustomBrainProfile) {
        _brainTestResult.value = null
        _discoveredModels.value = emptyList()
        brainVault.activateProfile(profile)
        _suggestBrainSetup.value = false
        _errorMessage.value = null
        _statusBanner.value = "Switched to custom brain \"${profile.name}\"."
    }

    fun deleteBrainProfile(profileId: String) {
        brainVault.deleteProfile(profileId)
    }

    fun clearActiveBrainApiKey() {
        brainVault.clearActiveApiKey()
        _brainTestResult.value = null
        _statusBanner.value = "Stored API key removed from device Keystore."
    }

    fun detectLiveModels(
        provider: BrainProvider,
        baseUrl: String,
        apiKeyInput: String
    ) {
        viewModelScope.launch {
            _isFetchingModels.value = true
            val keyToUse = SecureBrainVault.sanitizeApiKey(apiKeyInput)
                .ifEmpty { brainVault.getDecryptedActiveApiKey() }
            val result = customBrainClient.fetchAvailableModels(provider, baseUrl.trim(), keyToUse)
            _isFetchingModels.value = false
            result.fold(
                onSuccess = { models ->
                    _discoveredModels.value = models
                    _brainTestResult.value = if (models.isNotEmpty()) {
                        BrainTestResult(
                            success = true,
                            message = "Detected ${models.size} live model(s) for ${provider.shortBadge}. Tap any chip below to select.",
                            latencyMs = 0L
                        )
                    } else {
                        BrainTestResult(
                            success = false,
                            message = "Key accepted, but no chat models were returned by ${provider.shortBadge}.",
                            latencyMs = 0L
                        )
                    }
                },
                onFailure = { err ->
                    _brainTestResult.value = BrainTestResult(
                        success = false,
                        message = err.localizedMessage ?: "Failed to list live models.",
                        latencyMs = 0L
                    )
                }
            )
        }
    }

    fun testBrainConnection(
        provider: BrainProvider,
        profileName: String,
        baseUrl: String,
        modelId: String,
        customSystemPrompt: String,
        temperature: Float,
        fallbackToBuiltIn: Boolean,
        apiKeyInput: String
    ) {
        viewModelScope.launch {
            _isTestingBrain.value = true
            _brainTestResult.value = null
            val keyToUse = SecureBrainVault.sanitizeApiKey(apiKeyInput)
                .ifEmpty { brainVault.getDecryptedActiveApiKey() }
            val probeConfig = brainVault.activeBrain.value.copy(
                provider = provider,
                baseUrl = baseUrl.trim(),
                modelId = modelId.trim().ifEmpty { provider.defaultModel }
            )
            val result = customBrainClient.testConnection(probeConfig, keyToUse)
            if (result.success) {
                val workingModel = result.resolvedModel?.takeIf { it.isNotBlank() }
                    ?: modelId.trim().ifEmpty { provider.defaultModel }
                brainVault.updateActiveBrain(
                    provider = provider,
                    profileName = profileName,
                    baseUrl = baseUrl,
                    modelId = workingModel,
                    customSystemPrompt = customSystemPrompt,
                    temperature = temperature,
                    fallbackToBuiltIn = fallbackToBuiltIn,
                    newApiKey = keyToUse.takeIf { it.isNotBlank() }
                )
                _suggestBrainSetup.value = false
                _errorMessage.value = null
                _orbState.value = if (_pendingApproval.value != null) OrbState.APPROVAL_PENDING else OrbState.IDLE
                _statusBanner.value = "${provider.shortBadge} connected & active ($workingModel)."
            }
            _brainTestResult.value = result
            _isTestingBrain.value = false
            repository.logAction(
                channel = "BRAIN",
                tool = "connection_test",
                summary = "${provider.shortBadge}: ${result.message}",
                outcome = if (result.success) "OK" else "ERROR"
            )
        }
    }

    private suspend fun decodeScaledBitmap(uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            appContext.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            val maxDim = 1024
            var sampleSize = 1
            while (bounds.outWidth / sampleSize > maxDim || bounds.outHeight / sampleSize > maxDim) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            appContext.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to decode attached image", e)
            null
        }
    }

    override fun onCleared() {
        super.onCleared()
        voiceController.release()
    }
}
