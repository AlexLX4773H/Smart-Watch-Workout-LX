package com.reppulse.wear.feedback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.SoundPool
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * Plays crisp zero-latency synthesized PCM chimes via [SoundPool] and optional voice cues via
 * [TextToSpeech] using transient ducking so background workout music is never killed.
 * All WAV file generation, SoundPool loading, and TTS startup run off the main thread.
 */
class AudioFeedbackManager(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val sonificationAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private val speechAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private val focusRequest: AudioFocusRequest =
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(speechAttributes)
            .setAcceptsDelayedFocusGain(false)
            .setOnAudioFocusChangeListener { }
            .build()

    private val soundPool: SoundPool = SoundPool.Builder()
        .setMaxStreams(4)
        .setAudioAttributes(sonificationAttributes)
        .build()

    private val initialized = AtomicBoolean(false)

    @Volatile
    private var soundRepPip: Int = 0
    @Volatile
    private var soundHalfway: Int = 0
    @Volatile
    private var soundRisingPip: Int = 0
    @Volatile
    private var soundSetFanfare: Int = 0
    @Volatile
    private var soundRestWarn: Int = 0
    @Volatile
    private var soundCountdownBeep: Int = 0
    @Volatile
    private var soundGoWhistle: Int = 0
    @Volatile
    private var soundVictoryChord: Int = 0

    @Volatile
    private var ttsReady = false
    @Volatile
    private var tts: TextToSpeech? = null

    init {
        ioScope.launch {
            ensureInitialized()
        }
    }

    private fun ensureInitialized() {
        if (!initialized.compareAndSet(false, true)) return

        val chimeDir = File(appContext.cacheDir, "chimes").apply { mkdirs() }
        soundRepPip = loadTone(chimeDir, "rep_pip.wav", listOf(1046f to 55))
        soundHalfway = loadTone(chimeDir, "halfway.wav", listOf(523f to 75, 784f to 105))
        soundRisingPip = loadTone(chimeDir, "rising_pip.wav", listOf(1318f to 65))
        soundSetFanfare = loadTone(chimeDir, "set_fanfare.wav", listOf(523f to 70, 659f to 70, 784f to 140))
        soundRestWarn = loadTone(chimeDir, "rest_warn.wav", listOf(659f to 110))
        soundCountdownBeep = loadTone(chimeDir, "countdown.wav", listOf(880f to 75))
        soundGoWhistle = loadTone(chimeDir, "go.wav", listOf(784f to 70, 1046f to 150))
        soundVictoryChord = loadTone(chimeDir, "victory.wav", listOf(523f to 80, 659f to 80, 784f to 80, 1046f to 220))

        runCatching {
            tts = TextToSpeech(appContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val langResult = tts?.setLanguage(Locale.US)
                    ttsReady = langResult != TextToSpeech.LANG_MISSING_DATA &&
                        langResult != TextToSpeech.LANG_NOT_SUPPORTED
                    tts?.setAudioAttributes(speechAttributes)
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) = Unit
                        override fun onDone(utteranceId: String?) {
                            abandonTransientDuckFocus()
                        }

                        @Deprecated("Deprecated in API 21")
                        override fun onError(utteranceId: String?) {
                            abandonTransientDuckFocus()
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            abandonTransientDuckFocus()
                        }
                    })
                }
            }
        }
    }

    fun playEvent(
        event: FeedbackEvent,
        playChimes: Boolean,
        speakTts: Boolean,
        countEveryRepTts: Boolean,
        volume: Float,
    ) {
        val safeVolume = volume.coerceIn(0.1f, 1.0f)

        if (playChimes) {
            val soundId = when (event) {
                is FeedbackEvent.RepCounted -> soundRepPip
                is FeedbackEvent.HalfwayCompleted -> soundHalfway
                is FeedbackEvent.FinalRepWarning -> soundRisingPip
                is FeedbackEvent.SetCompleted -> soundSetFanfare
                FeedbackEvent.Rest10sWarning -> soundRestWarn
                is FeedbackEvent.RestCountdown -> soundCountdownBeep
                is FeedbackEvent.RestCompleteGo -> soundGoWhistle
                is FeedbackEvent.WorkoutComplete -> soundVictoryChord
            }
            if (soundId != 0) {
                soundPool.play(soundId, safeVolume, safeVolume, 1, 0, 1.0f)
            }
        }

        if (speakTts && ttsReady) {
            val phrase = speechTextFor(event, countEveryRepTts)
            if (phrase != null) {
                speakWithDucking(phrase)
            }
        }
    }

    fun testSpeaker(volume: Float) {
        val safeVolume = volume.coerceIn(0.1f, 1.0f)
        if (soundSetFanfare != 0) {
            soundPool.play(soundSetFanfare, safeVolume, safeVolume, 1, 0, 1.0f)
        }
        if (ttsReady) {
            speakWithDucking("Speaker test ready")
        }
    }

    private fun speechTextFor(event: FeedbackEvent, countEveryRepTts: Boolean): String? = when (event) {
        is FeedbackEvent.RepCounted -> if (countEveryRepTts) "${event.currentRep}" else null
        is FeedbackEvent.HalfwayCompleted -> "Halfway"
        is FeedbackEvent.FinalRepWarning -> when (event.remainingReps) {
            1 -> "Last one"
            2 -> "2 left"
            3 -> "3 left"
            else -> "${event.remainingReps} left"
        }
        is FeedbackEvent.SetCompleted -> if (event.restSeconds > 0) {
            "Set complete. Rest ${event.restSeconds} seconds"
        } else {
            "Set complete"
        }
        FeedbackEvent.Rest10sWarning -> "10 seconds"
        is FeedbackEvent.RestCountdown -> null
        is FeedbackEvent.RestCompleteGo -> "Next set, ${event.nextTargetReps} reps. Go!"
        is FeedbackEvent.WorkoutComplete -> "Workout complete"
    }

    private fun speakWithDucking(text: String) {
        runCatching {
            audioManager.requestAudioFocus(focusRequest)
            val utteranceId = "reppulse_${System.nanoTime()}"
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        }
    }

    private fun abandonTransientDuckFocus() {
        runCatching {
            audioManager.abandonAudioFocusRequest(focusRequest)
        }
    }

    fun shutdown() {
        abandonTransientDuckFocus()
        runCatching { soundPool.release() }
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        ttsReady = false
    }

    private fun loadTone(
        dir: File,
        fileName: String,
        segments: List<Pair<Float, Int>>,
    ): Int {
        val file = File(dir, fileName)
        if (!file.exists()) {
            writeWavSegments(file, segments)
        }
        return soundPool.load(file.absolutePath, 1)
    }

    private fun writeWavSegments(file: File, segments: List<Pair<Float, Int>>) {
        val sampleRate = 22050
        val totalSamples = segments.sumOf { (_, ms) -> (sampleRate * ms) / 1000 }
        val pcm = ShortArray(totalSamples)

        var cursor = 0
        for ((freqHz, durationMs) in segments) {
            val count = (sampleRate * durationMs) / 1000
            val fadeSamples = min(count / 4, (sampleRate * 8) / 1000).coerceAtLeast(1)
            for (i in 0 until count) {
                val env = when {
                    i < fadeSamples -> i.toFloat() / fadeSamples.toFloat()
                    i > count - fadeSamples -> (count - i).toFloat() / fadeSamples.toFloat()
                    else -> 1f
                }.coerceIn(0f, 1f)
                val angle = 2.0 * PI * freqHz.toDouble() * i.toDouble() / sampleRate.toDouble()
                val sample = (sin(angle) * env * 22000.0).toInt().coerceIn(-32767, 32767).toShort()
                pcm[cursor++] = sample
            }
        }

        val dataSize = pcm.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(36 + dataSize)
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16)
            putShort(1)
            putShort(1)
            putInt(sampleRate)
            putInt(sampleRate * 2)
            putShort(2)
            putShort(16)
            put("data".toByteArray())
            putInt(dataSize)
        }

        val dataBuf = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
        for (sample in pcm) {
            dataBuf.putShort(sample)
        }

        FileOutputStream(file).use { out ->
            out.write(header.array())
            out.write(dataBuf.array())
        }
    }
}
