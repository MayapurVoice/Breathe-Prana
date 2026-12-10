package app.breatheprana

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.ToneGenerator
import android.net.Uri
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

enum class SoundPreset(val label: String) {
    SILENT("Silent"),
    OCEAN("Ocean"),
    RIVER("River"),
    WARM("Warm"),
    CUSTOM("Custom Audio")
}

class AudioEngines(private val context: Context) {

    private var synthThread: Thread? = null
    @Volatile private var isSynthRunning = false
    @Volatile private var userVolume: Float = 0.30f
    @Volatile private var currentEnvelope: Float = 0f
    @Volatile private var isSessionActive: Boolean = false

    private var mediaPlayer: MediaPlayer? = null
    private var toneGenerator: ToneGenerator? = null
    private val audioLock = Any()

    fun setUserVolume(volume: Float) {
        userVolume = volume.coerceIn(0f, 1f)
        applyEffectiveVolume()
    }

    fun setBreathEnvelope(envelope: Float, sessionActive: Boolean) {
        currentEnvelope = envelope.coerceIn(0f, 1f)
        isSessionActive = sessionActive
        applyEffectiveVolume()
    }

    private fun effectiveGain(): Float {
        // When previewing in Settings (session inactive), play at full userVolume.
        // During active breathing, scale smoothly by the Inhale/Hold/Exhale envelope.
        return if (isSessionActive) {
            (userVolume * currentEnvelope).coerceIn(0f, 1f)
        } else {
            userVolume.coerceIn(0f, 1f)
        }
    }

    private fun applyEffectiveVolume() {
        val gain = effectiveGain()
        try {
            mediaPlayer?.setVolume(gain, gain)
        } catch (_: Exception) {
        }
    }

    fun startSound(preset: SoundPreset, customUri: Uri?, sessionActive: Boolean) {
        synchronized(audioLock) {
            stopAllInternal()
            isSessionActive = sessionActive
            if (preset == SoundPreset.SILENT) return

            if (preset == SoundPreset.CUSTOM && customUri != null) {
                startCustomAudio(customUri)
            } else if (preset != SoundPreset.CUSTOM) {
                startSynthesizer(preset)
            }
        }
    }

    private fun startCustomAudio(uri: Uri) {
        try {
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(context, uri)
                isLooping = true
                prepare()
                val gain = effectiveGain()
                setVolume(gain, gain)
                start()
            }
            mediaPlayer = player
        } catch (_: Exception) {
            mediaPlayer = null
        }
    }

    private fun startSynthesizer(preset: SoundPreset) {
        isSynthRunning = true
        val sampleRate = 22050
        val minBufSize = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(2048)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBufSize)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        synthThread = Thread {
            val buffer = ShortArray(minBufSize / 2)
            var brownState = 0.0
            var lowPassState = 0.0
            var phase = 0.0
            var lfoPhase = 0.0
            var smoothedGain = effectiveGain().toDouble()

            try {
                track.play()
                while (isSynthRunning && !Thread.currentThread().isInterrupted) {
                    val targetGain = effectiveGain().toDouble()
                    for (i in buffer.indices) {
                        // Ultra-smooth per-sample gain interpolation (prevents clicks)
                        smoothedGain += (targetGain - smoothedGain) * 0.002

                        val white = Random.nextDouble(-1.0, 1.0)
                        val sample = when (preset) {
                            SoundPreset.OCEAN -> {
                                brownState = (brownState + 0.02 * white) / 1.02
                                lfoPhase += (2.0 * PI * 0.11) / sampleRate
                                val waveMod = 0.65 + 0.35 * sin(lfoPhase)
                                brownState * 2.8 * waveMod
                            }
                            SoundPreset.RIVER -> {
                                lowPassState += 0.14 * (white - lowPassState)
                                lowPassState * 1.1
                            }
                            SoundPreset.WARM -> {
                                phase += (2.0 * PI * 136.1) / sampleRate
                                val harmonic = sin(phase) * 0.65 + sin(phase * 1.5) * 0.25
                                brownState = (brownState + 0.015 * white) / 1.015
                                (harmonic * 0.55) + (brownState * 1.2)
                            }
                            else -> 0.0
                        }

                        val scaled = (sample * smoothedGain * 28000.0)
                            .coerceIn(-32767.0, 32767.0)
                        buffer[i] = scaled.toInt().toShort()
                    }
                    track.write(buffer, 0, buffer.size)
                }
            } catch (_: Exception) {
            } finally {
                try {
                    track.stop()
                    track.release()
                } catch (_: Exception) {
                }
            }
        }.apply {
            name = "BreathePranaAudioSynth"
            start()
        }
    }

    fun playPhaseChime(phase: BreathPhase, enabled: Boolean) {
        if (!enabled || phase == BreathPhase.READY) return
        try {
            toneGenerator?.release()
            val vol = (userVolume * 70).toInt().coerceIn(15, 75)
            toneGenerator = ToneGenerator(AudioManager.STREAM_MUSIC, vol)
            val tone = when (phase) {
                BreathPhase.INHALE -> ToneGenerator.TONE_PROP_BEEP
                BreathPhase.HOLD_IN -> ToneGenerator.TONE_PROP_ACK
                BreathPhase.EXHALE -> ToneGenerator.TONE_PROP_BEEP2
                BreathPhase.HOLD_OUT -> ToneGenerator.TONE_PROP_NACK
                else -> ToneGenerator.TONE_PROP_BEEP
            }
            toneGenerator?.startTone(tone, 110)
        } catch (_: Exception) {
        }
    }

    fun stopAll() {
        synchronized(audioLock) {
            stopAllInternal()
        }
    }

    private fun stopAllInternal() {
        isSynthRunning = false
        isSessionActive = false
        currentEnvelope = 0f
        synthThread?.interrupt()
        synthThread = null

        try {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null

        try {
            toneGenerator?.release()
        } catch (_: Exception) {
        }
        toneGenerator = null
    }
}
