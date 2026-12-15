package com.example.ultron.voice

import android.content.Context
import android.content.Intent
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

class UltronVoiceController(
    private val context: Context,
    private val onListeningChanged: (Boolean) -> Unit,
    private val onRmsChanged: (Float) -> Unit,
    private val onPartialResult: (String) -> Unit,
    private val onFinalResult: (String) -> Unit,
    private val onSpeechError: (String) -> Unit,
    private val onSpeakingChanged: (Boolean) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var isListeningNow = false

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
                            mainHandler.post { onSpeakingChanged(true) }
                        }

                        override fun onDone(utteranceId: String?) {
                            mainHandler.post { onSpeakingChanged(false) }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            mainHandler.post { onSpeakingChanged(false) }
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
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
            stopSpeaking()
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                onSpeechError("On-device speech recognition is unavailable on this device. You can type commands below.")
                return@post
            }

            try {
                speechRecognizer?.destroy()
                val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
                speechRecognizer = recognizer

                recognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        isListeningNow = true
                        onListeningChanged(true)
                    }

                    override fun onBeginningOfSpeech() = Unit

                    override fun onRmsChanged(rmsdB: Float) {
                        val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                        onRmsChanged(normalized)
                    }

                    override fun onBufferReceived(buffer: ByteArray?) = Unit

                    override fun onEndOfSpeech() {
                        onRmsChanged(0f)
                    }

                    override fun onError(error: Int) {
                        isListeningNow = false
                        onListeningChanged(false)
                        onRmsChanged(0f)
                        val msg = when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH -> "No speech detected. Tap the orb to speak again."
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Listening timed out. Tap the orb when ready."
                            SpeechRecognizer.ERROR_AUDIO -> "Microphone audio capture error."
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required."
                            SpeechRecognizer.ERROR_NETWORK,
                            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech recognizer network unavailable."
                            else -> "Speech recognition interrupted (code $error)."
                        }
                        onSpeechError(msg)
                    }

                    override fun onResults(results: Bundle?) {
                        isListeningNow = false
                        onListeningChanged(false)
                        onRmsChanged(0f)
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val best = matches?.firstOrNull()?.trim().orEmpty()
                        if (best.isNotEmpty()) {
                            onFinalResult(best)
                        } else {
                            onSpeechError("Could not transcribe speech. Try again.")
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
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }
                recognizer.startListening(intent)
            } catch (e: Exception) {
                isListeningNow = false
                onListeningChanged(false)
                Log.e(TAG, "Failed to start SpeechRecognizer", e)
                onSpeechError(e.localizedMessage ?: "Failed to start microphone listening.")
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            if (isListeningNow) {
                isListeningNow = false
                try {
                    speechRecognizer?.stopListening()
                } catch (_: Exception) {
                }
                onListeningChanged(false)
                onRmsChanged(0f)
            }
        }
    }

    fun speak(text: String, settings: UltronSettings) {
        if (!ttsReady || text.isBlank()) return
        mainHandler.post {
            try {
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
                Log.e(TAG, "TTS speak failed", e)
                onSpeakingChanged(false)
            }
        }
    }

    fun stopSpeaking() {
        mainHandler.post {
            try {
                tts?.stop()
            } catch (_: Exception) {
            }
            onSpeakingChanged(false)
        }
    }

    fun release() {
        mainHandler.post {
            try {
                speechRecognizer?.destroy()
                speechRecognizer = null
                tts?.stop()
                tts?.shutdown()
                tts = null
            } catch (_: Exception) {
            }
        }
    }
}
