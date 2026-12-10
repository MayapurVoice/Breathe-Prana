package app.breatheprana

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.net.Uri
import kotlin.concurrent.thread
import kotlin.math.PI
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
    private var mediaPlayer: MediaPlayer? = null

    fun setVolume(volume: Float) {
        currentVolume = volume.coerceIn(0f, 1f)
        synchronized(lock) {
            try {
                mediaPlayer?.setVolume(currentVolume, currentVolume)
            } catch (_: Exception) {}
        }
    }

    fun start(preset: NaturePreset, customUri: Uri?, volume: Float) {
        val myToken: Long
        synchronized(lock) {
            stopInternal()
            myToken = ++playbackToken
            currentVolume = volume.coerceIn(0f, 1f)
            if (preset == NaturePreset.NONE) return

            if (preset == NaturePreset.CUSTOM && customUri != null) {
                try {
                    mediaPlayer = MediaPlayer().apply {
                        setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                .build()
                        )
                        setDataSource(context, customUri)
                        isLooping = true
                        setVolume(currentVolume, currentVolume)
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

        while (token == playbackToken) {
            for (i in buffer.indices) {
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
                val scaled = (sample * currentVolume * Short.MAX_VALUE)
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
    private val lock = Any()
    private var cueThread: Thread? = null
    private var activeTrack: AudioTrack? = null
    @Volatile private var playbackToken: Long = 0L
    @Volatile private var baseVolume: Float = 0.30f
    @Volatile private var envelope: Float = 0f

    fun start(volume: Float) {
        val myToken: Long
        synchronized(lock) {
            stopInternal()
            myToken = ++playbackToken
            baseVolume = volume.coerceIn(0f, 1f)
            envelope = 0f
            if (baseVolume <= 0.01f) return

            cueThread = thread(start = true, isDaemon = true) {
                runContinuousBell(myToken)
            }
        }
    }

    fun setEnvelope(env: Float) {
        envelope = env.coerceIn(0f, 1f)
    }

    fun setVolume(volume: Float) {
        baseVolume = volume.coerceIn(0f, 1f)
    }

    private fun runContinuousBell(token: Long) {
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
        var phase = 0.0
        var smoothedVol = 0.0

        while (token == playbackToken) {
            val targetVol = (baseVolume * envelope).toDouble()
            for (i in buffer.indices) {
                smoothedVol += (targetVol - smoothedVol) * 0.004
                phase += 1.0 / sampleRate
                // Warm harmonic singing-bowl / bell tone (432 Hz fundamental + gentle overtones)
                val tone = sin(2.0 * PI * 432.0 * phase) * 0.72 +
                    sin(2.0 * PI * 864.0 * phase) * 0.20 +
                    sin(2.0 * PI * 1296.0 * phase) * 0.08
                val scaled = (tone * smoothedVol * 0.38 * Short.MAX_VALUE)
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
        envelope = 0f
        try {
            activeTrack?.pause()
            activeTrack?.flush()
            activeTrack?.stop()
        } catch (_: Exception) {}
        cueThread = null
    }
}
