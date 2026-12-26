package com.example.data.ai

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.core.locale.LanguageRegistry
import com.example.core.locale.VoiceGender
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.sqrt

private const val TAG = "VoiceSpeechManager"
private const val SAMPLE_RATE_HZ = 16_000
private const val FRAME_SAMPLES = 640 // 40ms @ 16kHz
private const val WARMUP_DELAY_MS = 320L
private const val SPEECH_FRAMES_TO_BARGE_IN = 4
private const val RMS_THRESHOLD_WITH_AEC = 1250.0
private const val RMS_THRESHOLD_NO_AEC = 2800.0

data class SpeechStatus(
    val isListening: Boolean = false,
    val isSpeaking: Boolean = false,
    val partialText: String = "",
    val ttsNotice: String? = null,
    val sttError: String? = null
)

/**
 * On-device Android SpeechRecognizer + TextToSpeech manager supporting 14 Indian languages.
 * Honors regional locale matching, male/female voice preferences, and automatic barge-in
 * (interrupting TTS immediately when the user speaks in between).
 */
class VoiceSpeechManager(private val context: Context) {

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var isTtsReady = false

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var bargeInJob: Job? = null

    @Volatile
    private var activeUtteranceId: String? = null

    @Volatile
    private var bargeInCallback: (() -> Unit)? = null

    private val _status = MutableStateFlow(SpeechStatus())
    val status: StateFlow<SpeechStatus> = _status.asStateFlow()

    init {
        try {
            tts = TextToSpeech(context.applicationContext) { result ->
                isTtsReady = result == TextToSpeech.SUCCESS
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        val id = utteranceId ?: return
                        if (id == activeUtteranceId) {
                            _status.value = _status.value.copy(isSpeaking = true)
                            if (bargeInCallback != null) {
                                startBargeInMonitor(id)
                            }
                        }
                    }

                    override fun onDone(utteranceId: String?) {
                        finishUtterance(utteranceId)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        finishUtterance(utteranceId)
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        finishUtterance(utteranceId)
                    }

                    override fun onStop(utteranceId: String?, interrupted: Boolean) {
                        finishUtterance(utteranceId)
                    }
                })
            }
        } catch (e: Exception) {
            Log.e(TAG, "TTS initialization failed", e)
        }
    }

    private fun finishUtterance(utteranceId: String?) {
        if (utteranceId != null && utteranceId != activeUtteranceId) return
        activeUtteranceId = null
        bargeInCallback = null
        stopBargeInMonitor()
        _status.value = _status.value.copy(isSpeaking = false)
    }

    fun startListening(languageCode: String, onFinalText: (String) -> Unit) {
        // Always silence ongoing assistant speech immediately before capturing user speech.
        stopSpeaking()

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

        try {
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

    fun speak(
        text: String,
        languageCode: String,
        gender: VoiceGender,
        onBargeIn: (() -> Unit)? = null
    ) {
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

        stopListening()
        stopSpeaking()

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
        val utteranceId = "apnidukan_${System.currentTimeMillis()}"
        activeUtteranceId = utteranceId
        bargeInCallback = onBargeIn
        _status.value = _status.value.copy(ttsNotice = fallbackBanner, isSpeaking = true)

        val result = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (result != TextToSpeech.SUCCESS) {
            finishUtterance(utteranceId)
        }
    }

    private fun startBargeInMonitor(utteranceId: String) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return
        }
        stopBargeInMonitor()
        bargeInJob = scope.launch(Dispatchers.IO) {
            var recorder: AudioRecord? = null
            var aec: AcousticEchoCanceler? = null
            var ns: NoiseSuppressor? = null
            var triggeredCallback: (() -> Unit)? = null

            try {
                val minBuf = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE_HZ,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                if (minBuf <= 0) return@launch
                val bufferSize = maxOf(minBuf, FRAME_SAMPLES * 4)

                recorder = createEchoCancelledAudioRecord(bufferSize) ?: return@launch
                val hasAec = if (AcousticEchoCanceler.isAvailable()) {
                    runCatching {
                        AcousticEchoCanceler.create(recorder.audioSessionId)?.apply { enabled = true }
                    }.getOrNull().also { aec = it } != null
                } else {
                    false
                }
                if (NoiseSuppressor.isAvailable()) {
                    runCatching {
                        NoiseSuppressor.create(recorder.audioSessionId)?.apply { enabled = true }
                    }.getOrNull().also { ns = it }
                }

                recorder.startRecording()
                delay(WARMUP_DELAY_MS)

                val frame = ShortArray(FRAME_SAMPLES)
                val threshold = if (hasAec) RMS_THRESHOLD_WITH_AEC else RMS_THRESHOLD_NO_AEC
                var consecutiveSpeech = 0

                while (isActive && activeUtteranceId == utteranceId) {
                    val read = recorder.read(frame, 0, frame.size)
                    if (read <= 0) break

                    var sumSq = 0.0
                    for (i in 0 until read) {
                        val s = frame[i].toDouble()
                        sumSq += s * s
                    }
                    val rms = sqrt(sumSq / read)
                    if (rms >= threshold) {
                        consecutiveSpeech++
                        if (consecutiveSpeech >= SPEECH_FRAMES_TO_BARGE_IN) {
                            triggeredCallback = bargeInCallback
                            break
                        }
                    } else {
                        consecutiveSpeech = (consecutiveSpeech - 1).coerceAtLeast(0)
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(TAG, "Barge-in audio monitor stopped: ${e.localizedMessage}")
            } finally {
                runCatching { aec?.release() }
                runCatching { ns?.release() }
                runCatching {
                    if (recorder?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        recorder.stop()
                    }
                }
                runCatching { recorder?.release() }
            }

            if (triggeredCallback != null) {
                withContext(Dispatchers.Main) {
                    if (activeUtteranceId == utteranceId) {
                        stopSpeaking()
                        triggeredCallback.invoke()
                    }
                }
            }
        }
    }

    private fun createEchoCancelledAudioRecord(bufferSize: Int): AudioRecord? {
        for (source in listOf(MediaRecorder.AudioSource.VOICE_COMMUNICATION, MediaRecorder.AudioSource.MIC)) {
            try {
                val candidate = AudioRecord(
                    source,
                    SAMPLE_RATE_HZ,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
                )
                if (candidate.state == AudioRecord.STATE_INITIALIZED) {
                    return candidate
                }
                candidate.release()
            } catch (_: SecurityException) {
                return null
            } catch (_: Exception) {
            }
        }
        return null
    }

    private fun stopBargeInMonitor() {
        bargeInJob?.cancel()
        bargeInJob = null
    }

    fun clearNotices() {
        _status.value = _status.value.copy(sttError = null, ttsNotice = null)
    }

    fun stopSpeaking() {
        activeUtteranceId = null
        bargeInCallback = null
        stopBargeInMonitor()
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        _status.value = _status.value.copy(isSpeaking = false)
    }

    fun release() {
        stopListening()
        stopSpeaking()
        scope.cancel()
        try {
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
    }
}
