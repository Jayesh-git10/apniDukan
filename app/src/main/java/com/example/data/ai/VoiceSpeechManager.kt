package com.example.data.ai

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.core.locale.LanguageRegistry
import com.example.core.locale.VoiceGender
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

private const val TAG = "VoiceSpeechManager"

data class SpeechStatus(
    val isListening: Boolean = false,
    val isSpeaking: Boolean = false,
    val partialText: String = "",
    val ttsNotice: String? = null,
    val sttError: String? = null
)

/**
 * On-device Android SpeechRecognizer + TextToSpeech manager supporting 14 Indian languages.
 * Honors regional locale matching and male/female voice preferences without silently switching to English.
 */
class VoiceSpeechManager(private val context: Context) {

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var isTtsReady = false

    private val _status = MutableStateFlow(SpeechStatus())
    val status: StateFlow<SpeechStatus> = _status.asStateFlow()

    init {
        try {
            tts = TextToSpeech(context.applicationContext) { result ->
                isTtsReady = result == TextToSpeech.SUCCESS
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _status.value = _status.value.copy(isSpeaking = true)
                    }

                    override fun onDone(utteranceId: String?) {
                        _status.value = _status.value.copy(isSpeaking = false)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        _status.value = _status.value.copy(isSpeaking = false)
                    }
                })
            }
        } catch (e: Exception) {
            Log.e(TAG, "TTS initialization failed", e)
        }
    }

    fun startListening(languageCode: String, onFinalText: (String) -> Unit) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            _status.value = _status.value.copy(
                sttError = "On-device speech recognition is unavailable on this device. You can type below instead."
            )
            return
        }
        stopListening()
        val localeTag = if (languageCode == LanguageRegistry.AUTO_DETECT_CODE) {
            "hi-IN"
        } else {
            LanguageRegistry.resolveSpeechLocaleTag(languageCode)
        }

        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _status.value = _status.value.copy(isListening = true, sttError = null, partialText = "")
                }

                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {
                    _status.value = _status.value.copy(isListening = false)
                }

                override fun onError(error: Int) {
                    val msg = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH -> "No speech heard. Please try speaking again."
                        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required."
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech network unavailable. You can type your message below."
                        else -> "Could not recognize speech (code $error)."
                    }
                    _status.value = _status.value.copy(isListening = false, sttError = msg)
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val text = matches?.firstOrNull().orEmpty()
                    _status.value = _status.value.copy(isListening = false, partialText = "")
                    if (text.isNotBlank()) onFinalText(text)
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull().orEmpty()
                    _status.value = _status.value.copy(partialText = text)
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        try {
            speechRecognizer?.startListening(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start SpeechRecognizer", e)
            _status.value = _status.value.copy(isListening = false, sttError = e.localizedMessage)
        }
    }

    fun stopListening() {
        try {
            speechRecognizer?.stopListening()
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        }
        speechRecognizer = null
        _status.value = _status.value.copy(isListening = false)
    }

    fun speak(text: String, languageCode: String, gender: VoiceGender) {
        val engine = tts ?: return
        if (!isTtsReady) {
            _status.value = _status.value.copy(ttsNotice = "Device TTS is not ready yet. Displaying text response.")
            return
        }
        val spec = LanguageRegistry.findByCode(languageCode)
        val localeTag = LanguageRegistry.resolveSpeechLocaleTag(spec.code)
        val targetLocale = Locale.forLanguageTag(localeTag)

        val supportCode = engine.isLanguageAvailable(targetLocale)
        if (supportCode == TextToSpeech.LANG_MISSING_DATA || supportCode == TextToSpeech.LANG_NOT_SUPPORTED) {
            // Never silently switch to English when a regional voice isn't installed!
            val notice = spec.ttsFallbackNote
                ?: "${spec.englishName} voice pack is not installed on this device. Showing readable ${spec.englishName} text instead."
            _status.value = _status.value.copy(ttsNotice = notice, isSpeaking = false)
            return
        }

        engine.language = targetLocale
        val matchingVoices = engine.voices?.filter {
            it.locale.language.equals(targetLocale.language, ignoreCase = true)
        }.orEmpty()
        val chosenVoice = when (gender) {
            VoiceGender.FEMALE -> matchingVoices.firstOrNull {
                it.name.contains("female", true) || it.name.contains("sfg", true) || it.name.contains("f0", true)
            }
            VoiceGender.MALE -> matchingVoices.firstOrNull {
                it.name.contains("male", true) || it.name.contains("iom", true) || it.name.contains("m0", true)
            }
            VoiceGender.DEFAULT -> matchingVoices.firstOrNull()
        } ?: matchingVoices.firstOrNull()
        if (chosenVoice != null) engine.voice = chosenVoice

        val fallbackBanner = if (!spec.sarvamTtsSupported) spec.ttsFallbackNote else null
        _status.value = _status.value.copy(ttsNotice = fallbackBanner)
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "apnidukan_${System.currentTimeMillis()}")
    }

    fun clearNotices() {
        _status.value = _status.value.copy(sttError = null, ttsNotice = null)
    }

    fun stopSpeaking() {
        tts?.stop()
        _status.value = _status.value.copy(isSpeaking = false)
    }

    fun release() {
        stopListening()
        stopSpeaking()
        tts?.shutdown()
        tts = null
    }
}
