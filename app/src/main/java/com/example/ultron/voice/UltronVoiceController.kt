package com.example.ultron.voice

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.data.UltronSettings
import java.util.Locale
import java.util.UUID

private const val TAG = "UltronVoiceController"
private const val MIC_RELEASE_DELAY_MS = 220L

class UltronVoiceController(
    private val context: Context,
    private val onListeningChanged: (Boolean) -> Unit,
    onRmsChanged: (Float) -> Unit,
    private val onPartialResult: (String) -> Unit,
    private val onFinalResult: (String) -> Unit,
    private val onSpeechError: (message: String, suggestPopupFallback: Boolean) -> Unit,
    private val onSpeakingChanged: (Boolean) -> Unit
) {
    private val notifyRmsLevel = onRmsChanged
    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var isListeningNow = false
    private var isSpeakingNow = false
    private var pendingStartRunnable: Runnable? = null

    init {
        initTts()
    }

    private fun initTts() {
        try {
            tts = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    ttsReady = true
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            isSpeakingNow = true
                            mainHandler.post { onSpeakingChanged(true) }
                        }

                        override fun onDone(utteranceId: String?) {
                            isSpeakingNow = false
                            mainHandler.post { onSpeakingChanged(false) }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            isSpeakingNow = false
                            mainHandler.post { onSpeakingChanged(false) }
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            isSpeakingNow = false
                            mainHandler.post { onSpeakingChanged(false) }
                        }
                    })
                } else {
                    Log.w(TAG, "TextToSpeech initialization failed with status=$status")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Unable to initialize TextToSpeech", e)
        }
    }

    fun startListening(languageTag: String) {
        mainHandler.post {
            pendingStartRunnable?.let { mainHandler.removeCallbacks(it) }
            pendingStartRunnable = null

            val wasSpeakingOrListening = isListeningNow || isSpeakingNow || speechRecognizer != null
            stopSpeakingInternal()
            releaseRecognizerInternal()

            val delayMs = if (wasSpeakingOrListening) MIC_RELEASE_DELAY_MS else 0L
            val task = Runnable {
                pendingStartRunnable = null
                startListeningInternal(languageTag = languageTag, allowOnDevice = true)
            }
            pendingStartRunnable = task
            if (delayMs > 0L) {
                mainHandler.postDelayed(task, delayMs)
            } else {
                task.run()
            }
        }
    }

    private fun startListeningInternal(languageTag: String, allowOnDevice: Boolean) {
        val canUseOnDevice = allowOnDevice &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

        val canUseStandard = SpeechRecognizer.isRecognitionAvailable(context)

        if (!canUseOnDevice && !canUseStandard) {
            onSpeechError(
                "Inline speech service is unavailable. Tap Voice Popup or type below.",
                true
            )
            return
        }

        // If another app (such as Google Voice Match) is actively holding an AudioRecord stream,
        // wait briefly once or inform cleanly with Voice Popup fallback.
        if (isMicOccupiedByOtherRecorder()) {
            Log.w(TAG, "Another recorder is currently active on the microphone.")
        }

        try {
            val usingOnDevice = canUseOnDevice
            val recognizer = if (usingOnDevice && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            } else {
                SpeechRecognizer.createSpeechRecognizer(context)
            }
            speechRecognizer = recognizer

            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    isListeningNow = true
                    onListeningChanged(true)
                }

                override fun onBeginningOfSpeech() = Unit

                override fun onRmsChanged(rmsdB: Float) {
                    val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                    notifyRmsLevel(normalized)
                }

                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    notifyRmsLevel(0f)
                }

                override fun onError(error: Int) {
                    isListeningNow = false
                    onListeningChanged(false)
                    notifyRmsLevel(0f)
                    releaseRecognizerInternal()

                    // If on-device SODA failed, automatically fall back once to standard recognizer
                    if (usingOnDevice && canUseStandard && (
                            error == SpeechRecognizer.ERROR_AUDIO ||
                                error == SpeechRecognizer.ERROR_CLIENT ||
                                error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                                error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                                error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
                            )
                    ) {
                        Log.w(TAG, "On-device recognizer error=$error; retrying with standard SpeechRecognizer")
                        val fallbackTask = Runnable {
                            pendingStartRunnable = null
                            startListeningInternal(languageTag = languageTag, allowOnDevice = false)
                        }
                        pendingStartRunnable = fallbackTask
                        mainHandler.postDelayed(fallbackTask, MIC_RELEASE_DELAY_MS)
                        return
                    }

                    val suggestPopup = error == SpeechRecognizer.ERROR_AUDIO ||
                        error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                        error == SpeechRecognizer.ERROR_CLIENT

                    val msg = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH ->
                            "No speech detected. Tap the orb to speak again."
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                            "Listening timed out. Tap the orb when ready."
                        SpeechRecognizer.ERROR_AUDIO ->
                            "Google Speech cannot record right now (mic busy — e.g. 'Hey Google' Voice Match is active). Use Voice Popup or disable Hey Google."
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                            "Speech recognizer is busy. Wait a moment or use Voice Popup."
                        SpeechRecognizer.ERROR_CLIENT ->
                            "Speech service interrupted. Tap Voice Popup or try again."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                            "Microphone permission required."
                        SpeechRecognizer.ERROR_NETWORK,
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                            "Speech recognizer network unavailable. Try Voice Popup or type below."
                        else ->
                            "Speech recognition interrupted (code $error)."
                    }
                    onSpeechError(msg, suggestPopup)
                }

                override fun onResults(results: Bundle?) {
                    isListeningNow = false
                    onListeningChanged(false)
                    notifyRmsLevel(0f)
                    releaseRecognizerInternal()
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = matches?.firstOrNull()?.trim().orEmpty()
                    if (best.isNotEmpty()) {
                        onFinalResult(best)
                    } else {
                        onSpeechError("Could not transcribe speech. Try again.", false)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val partial = matches?.firstOrNull()?.trim().orEmpty()
                    if (partial.isNotEmpty()) {
                        onPartialResult(partial)
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            recognizer.startListening(intent)
        } catch (e: Exception) {
            isListeningNow = false
            onListeningChanged(false)
            releaseRecognizerInternal()
            Log.e(TAG, "Failed to start SpeechRecognizer", e)
            onSpeechError(
                e.localizedMessage ?: "Failed to start microphone listening.",
                true
            )
        }
    }

    fun buildSystemVoiceDialogIntent(languageTag: String): Intent {
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to OpenUltron")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
    }

    private fun isMicOccupiedByOtherRecorder(): Boolean {
        return try {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val configs = audioManager?.activeRecordingConfigurations.orEmpty()
            configs.isNotEmpty()
        } catch (_: Exception) {
            false
        }
    }

    fun stopListening() {
        mainHandler.post {
            pendingStartRunnable?.let { mainHandler.removeCallbacks(it) }
            pendingStartRunnable = null
            if (isListeningNow || speechRecognizer != null) {
                isListeningNow = false
                releaseRecognizerInternal()
                onListeningChanged(false)
                notifyRmsLevel(0f)
            }
        }
    }

    private fun releaseRecognizerInternal() {
        val existing = speechRecognizer ?: return
        speechRecognizer = null
        try {
            existing.cancel()
        } catch (_: Exception) {
        }
        try {
            existing.destroy()
        } catch (_: Exception) {
        }
    }

    fun speak(text: String, settings: UltronSettings) {
        if (!ttsReady || text.isBlank()) return
        mainHandler.post {
            try {
                // Never leave SpeechRecognizer holding audio while TTS speaks
                if (isListeningNow || speechRecognizer != null) {
                    isListeningNow = false
                    releaseRecognizerInternal()
                    onListeningChanged(false)
                    notifyRmsLevel(0f)
                }
                val engine = tts ?: return@post
                val locale = Locale.forLanguageTag(settings.languageTag)
                val langResult = engine.setLanguage(locale)
                if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                    engine.setLanguage(Locale.US)
                }
                engine.setPitch(settings.voicePitch.coerceIn(0.6f, 1.4f))
                engine.setSpeechRate(settings.voiceRate.coerceIn(0.7f, 1.5f))
                val utteranceId = "ultron_${UUID.randomUUID()}"
                engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
            } catch (e: Exception) {
                isSpeakingNow = false
                Log.e(TAG, "TTS speak failed", e)
                onSpeakingChanged(false)
            }
        }
    }

    fun stopSpeaking() {
        mainHandler.post {
            stopSpeakingInternal()
        }
    }

    private fun stopSpeakingInternal() {
        isSpeakingNow = false
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        onSpeakingChanged(false)
    }

    fun release() {
        mainHandler.post {
            pendingStartRunnable?.let { mainHandler.removeCallbacks(it) }
            pendingStartRunnable = null
            isListeningNow = false
            isSpeakingNow = false
            releaseRecognizerInternal()
            try {
                tts?.stop()
                tts?.shutdown()
                tts = null
            } catch (_: Exception) {
            }
        }
    }
}
