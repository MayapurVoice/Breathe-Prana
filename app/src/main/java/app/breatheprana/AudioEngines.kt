package app.breatheprana

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.net.Uri
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

enum class NaturePreset(val label: String) {
    NONE("Silent"),
    OCEAN("Ocean"),
    RIVER("River"),
    WARM("Warm"),
    CUSTOM("Custom Audio")
}

class AmbientAudioEngine(private val context: Context) {
    private val lock = Any()
    private var synthThread: Thread? = null
    private var activeTrack: AudioTrack? = null
    @Volatile private var playbackToken: Long = 0L
    @Volatile private var currentVolume = 0.30f
    @Volatile private var breathEnvelope = 1.0f
    @Volatile private var isSessionActive = false
    private var mediaPlayer: MediaPlayer? = null

    private fun effectiveVolume(): Float {
        return if (isSessionActive) {
            (currentVolume * breathEnvelope).coerceIn(0f, 1f)
        } else {
            currentVolume.coerceIn(0f, 1f)
        }
    }

    fun setVolume(volume: Float) {
        currentVolume = volume.coerceIn(0f, 1f)
        val eff = effectiveVolume()
        synchronized(lock) {
            try {
                mediaPlayer?.setVolume(eff, eff)
            } catch (_: Exception) {}
        }
    }

    fun setBreathEnvelope(envelope: Float, sessionActive: Boolean) {
        breathEnvelope = envelope.coerceIn(0f, 1f)
        isSessionActive = sessionActive
        val eff = effectiveVolume()
        synchronized(lock) {
            try {
                mediaPlayer?.setVolume(eff, eff)
            } catch (_: Exception) {}
        }
    }

    fun start(preset: NaturePreset, customUri: Uri?, volume: Float) {
        val myToken: Long
        synchronized(lock) {
            val keepSessionActive = isSessionActive
            val keepEnvelope = breathEnvelope
            stopInternal()
            isSessionActive = keepSessionActive
            breathEnvelope = keepEnvelope
            myToken = ++playbackToken
            currentVolume = volume.coerceIn(0f, 1f)
            if (preset == NaturePreset.NONE) return

            if (preset == NaturePreset.CUSTOM && customUri != null) {
                try {
                    val eff = effectiveVolume()
                    mediaPlayer = MediaPlayer().apply {
                        setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                .build()
                        )
                        setDataSource(context, customUri)
                        isLooping = true
                        setVolume(eff, eff)
                        prepare()
                        start()
                    }
                } catch (_: Exception) {}
                return
            }

            synthThread = thread(start = true, isDaemon = true) {
                runSynthLoop(myToken, preset)
            }
        }
    }

    private fun runSynthLoop(token: Long, preset: NaturePreset) {
        val sampleRate = 22050
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val track = try {
            AudioTrack.Builder()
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
                .setBufferSizeInBytes(minBuf * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (_: Exception) {
            return
        }

        synchronized(lock) {
            if (token != playbackToken) {
                try {
                    track.release()
                } catch (_: Exception) {}
                return
            }
            activeTrack = track
        }

        try {
            track.play()
        } catch (_: Exception) {
            return
        }

        val buffer = ShortArray(512)
        var lp1 = 0.0
        var lp2 = 0.0
        var lp3 = 0.0
        var phase = 0.0
        var waveTimer = 0.0
        var streamTimer = 0.0
        var smoothedVolume = effectiveVolume().toDouble()

        while (token == playbackToken) {
            val targetVol = effectiveVolume().toDouble()
            for (i in buffer.indices) {
                smoothedVolume += (targetVol - smoothedVolume) * 0.004

                val sample = when (preset) {
                    NaturePreset.RIVER -> {
                        streamTimer += 1.0 / sampleRate
                        val eddy1 = 0.72 + 0.28 * sin(2.0 * PI * 0.37 * streamTimer)
                        val eddy2 = 0.85 + 0.15 * sin(2.0 * PI * 1.15 * streamTimer + 1.2)
                        val white = Random.nextDouble(-1.0, 1.0)
                        lp1 += 0.085 * (white - lp1)
                        lp2 += 0.045 * (lp1 - lp2)
                        lp3 += 0.18 * ((lp1 - lp2) - lp3)
                        (lp2 * 0.65 + lp3 * 0.45) * eddy1 * eddy2 * 0.55
                    }
                    NaturePreset.OCEAN -> {
                        waveTimer += 1.0 / sampleRate
                        val swell = 0.28 + 0.72 * (0.5 * (1.0 + sin(2.0 * PI * 0.11 * waveTimer)))
                        val white = Random.nextDouble(-1.0, 1.0)
                        lp1 += 0.06 * (white - lp1)
                        lp2 += 0.04 * (lp1 - lp2)
                        lp2 * swell * 0.65
                    }
                    NaturePreset.WARM -> {
                        phase += 1.0 / sampleRate
                        val f1 = sin(2.0 * PI * 136.1 * phase)
                        val f2 = sin(2.0 * PI * 204.15 * phase) * 0.35
                        val f3 = sin(2.0 * PI * 272.2 * phase) * 0.18
                        (f1 + f2 + f3) * 0.14
                    }
                    else -> 0.0
                }
                val scaled = (sample * smoothedVolume * Short.MAX_VALUE)
                    .toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                buffer[i] = scaled.toShort()
            }
            if (token != playbackToken) break
            try {
                track.write(buffer, 0, buffer.size)
            } catch (_: Exception) {
                break
            }
        }

        try {
            track.pause()
            track.flush()
            track.stop()
            track.release()
        } catch (_: Exception) {}

        synchronized(lock) {
            if (activeTrack === track) {
                activeTrack = null
            }
        }
    }

    fun stop() {
        synchronized(lock) {
            stopInternal()
        }
    }

    private fun stopInternal() {
        playbackToken++
        isSessionActive = false
        breathEnvelope = 1.0f
        try {
            activeTrack?.pause()
            activeTrack?.flush()
            activeTrack?.stop()
        } catch (_: Exception) {}
        synthThread = null
        try {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        } catch (_: Exception) {}
        mediaPlayer = null
    }
}

class CueChimePlayer {
    // Single distinct, resonant temple-bell strike for every phase transition
    fun playBell(volume: Float) {
        if (volume <= 0.01f) return
        thread(start = true, isDaemon = true) {
            val sampleRate = 22050
            val durationSec = 1.25
            val numSamples = (sampleRate * durationSec).toInt()
            val samples = ShortArray(numSamples)

            val fundamental = 528.0
            for (i in 0 until numSamples) {
                val t = i.toDouble() / sampleRate
                val attack = (t / 0.008).coerceAtMost(1.0)
                // Bell overtones with natural metallic shimmer and gentle decay
                val body = sin(2.0 * PI * fundamental * t) * exp(-2.8 * t) * 0.65
                val overtone1 = sin(2.0 * PI * (fundamental * 2.0) * t) * exp(-4.2 * t) * 0.22
                val overtone2 = sin(2.0 * PI * (fundamental * 2.756) * t) * exp(-6.5 * t) * 0.13
                val value = (body + overtone1 + overtone2) * attack * volume * 0.55 * Short.MAX_VALUE
                samples[i] = value.toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
            }

            try {
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(samples.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track.write(samples, 0, samples.size)
                track.play()
                Thread.sleep(1300)
                track.release()
            } catch (_: Exception) {}
        }
    }
}
