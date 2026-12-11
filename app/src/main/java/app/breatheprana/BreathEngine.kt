package app.breatheprana

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class BreathPhase(val label: String, val cueFreq: Double) {
    READY("Ready", 0.0),
    INHALE("Inhale", 528.0),
    HOLD("Hold", 528.0),
    EXHALE("Exhale", 528.0)
}

enum class PatternPreset(val label: String, val inhale: Int, val hold: Int, val exhale: Int) {
    P404("4-0-4", 4, 0, 4),
    P448("4-4-8", 4, 4, 8),
    P408("4-0-8", 4, 0, 8),
    CUSTOM("Custom", 4, 4, 6)
}

class BreathViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = application.getSharedPreferences("breatheprana_prefs", Context.MODE_PRIVATE)
    private val ambientAudio = AmbientAudioEngine(application)
    private val cuePlayer = CueChimePlayer()

    var selectedPreset by mutableStateOf(
        PatternPreset.entries.getOrElse(prefs.getInt("preset_idx", 0)) { PatternPreset.P404 }
    )
    var inhaleSec by mutableIntStateOf(prefs.getInt("inhale", 4).coerceIn(1, 18))
    var holdSec by mutableIntStateOf(prefs.getInt("hold", 0).coerceIn(0, 18))
    var exhaleSec by mutableIntStateOf(prefs.getInt("exhale", 4).coerceIn(1, 18))

    var selectedNature by mutableStateOf(
        NaturePreset.entries.getOrElse(prefs.getInt("nature_idx", 1)) { NaturePreset.OCEAN }
    )
    var natureVolume by mutableFloatStateOf(prefs.getFloat("nature_vol_v31", 0.30f))
    var cuesEnabled by mutableStateOf(prefs.getBoolean("cues_enabled", true))
    var cueVolume by mutableFloatStateOf(prefs.getFloat("cue_vol_v31", 0.30f))
    var backgroundPlayEnabled by mutableStateOf(prefs.getBoolean("bg_play_enabled", false))
    var customAudioUri by mutableStateOf<Uri?>(
        prefs.getString("custom_uri", null)?.let { Uri.parse(it) }
    )
    var customAudioName by mutableStateOf(prefs.getString("custom_name", "No file selected") ?: "No file selected")

    var isRunning by mutableStateOf(false)
    var isPreviewingAudio by mutableStateOf(false)
    var currentPhase by mutableStateOf(BreathPhase.READY)
    var secondsLeftInPhase by mutableIntStateOf(0)
    var phaseProgress by mutableFloatStateOf(0f)
    var completedCycles by mutableIntStateOf(0)

    private var timerJob: Job? = null

    val patternCode: String
        get() = "$inhaleSec-$holdSec-$exhaleSec"

    fun saveSettings() {
        prefs.edit()
            .putInt("preset_idx", selectedPreset.ordinal)
            .putInt("inhale", inhaleSec)
            .putInt("hold", holdSec)
            .putInt("exhale", exhaleSec)
            .putInt("nature_idx", selectedNature.ordinal)
            .putFloat("nature_vol_v31", natureVolume)
            .putBoolean("cues_enabled", cuesEnabled)
            .putFloat("cue_vol_v31", cueVolume)
            .putBoolean("bg_play_enabled", backgroundPlayEnabled)
            .putString("custom_uri", customAudioUri?.toString())
            .putString("custom_name", customAudioName)
            .apply()
    }

    fun selectPreset(preset: PatternPreset) {
        selectedPreset = preset
        if (preset != PatternPreset.CUSTOM) {
            inhaleSec = preset.inhale
            holdSec = preset.hold
            exhaleSec = preset.exhale
        }
        saveSettings()
    }

    fun updateCustomTimings(inhale: Int, hold: Int, exhale: Int) {
        if (selectedPreset != PatternPreset.CUSTOM) return
        inhaleSec = inhale.coerceIn(1, 18)
        holdSec = hold.coerceIn(0, 18)
        exhaleSec = exhale.coerceIn(1, 18)
        saveSettings()
    }

    fun updateNaturePreset(preset: NaturePreset, previewInSettings: Boolean = false) {
        selectedNature = preset
        saveSettings()
        if (preset == NaturePreset.NONE) {
            isPreviewingAudio = false
            ambientAudio.stop()
        } else if (isRunning || previewInSettings) {
            if (!isRunning && previewInSettings) {
                isPreviewingAudio = true
                ambientAudio.setBreathEnvelope(1.0f, sessionActive = false)
            }
            ambientAudio.start(selectedNature, customAudioUri, natureVolume)
        }
    }

    fun updateNatureVolume(vol: Float) {
        natureVolume = vol
        ambientAudio.setVolume(vol)
        saveSettings()
    }

    fun updateCustomAudio(uri: Uri, displayName: String, previewInSettings: Boolean = false) {
        customAudioUri = uri
        customAudioName = displayName
        selectedNature = NaturePreset.CUSTOM
        saveSettings()
        if (isRunning || previewInSettings) {
            if (!isRunning && previewInSettings) {
                isPreviewingAudio = true
                ambientAudio.setBreathEnvelope(1.0f, sessionActive = false)
            }
            ambientAudio.start(selectedNature, customAudioUri, natureVolume)
        }
    }

    fun stopPreviewIfNotRunning() {
        if (!isRunning && isPreviewingAudio) {
            isPreviewingAudio = false
            ambientAudio.stop()
        }
    }

    fun toggleSession() {
        if (isRunning) stopSession() else startSession()
    }

    private fun startSession() {
        isPreviewingAudio = false
        isRunning = true
        completedCycles = 0
        ambientAudio.setBreathEnvelope(0f, sessionActive = true)
        ambientAudio.start(selectedNature, customAudioUri, natureVolume)

        timerJob = viewModelScope.launch {
            while (isRunning) {
                runPhase(BreathPhase.INHALE, inhaleSec)
                if (!isRunning) break
                if (holdSec > 0) {
                    runPhase(BreathPhase.HOLD, holdSec)
                    if (!isRunning) break
                }
                runPhase(BreathPhase.EXHALE, exhaleSec)
                if (isRunning) completedCycles++
            }
        }
    }

    private suspend fun runPhase(phase: BreathPhase, durationSec: Int) {
        currentPhase = phase
        if (cuesEnabled) {
            cuePlayer.playBell(cueVolume)
        }
        val totalSteps = durationSec * 20
        for (step in 0..totalSteps) {
            if (!isRunning) return
            val progress = step.toFloat() / totalSteps.toFloat()
            phaseProgress = progress

            // Inhale counts up (1, 2, 3, 4...); Hold and Exhale count down (4, 3, 2, 1)
            secondsLeftInPhase = when (phase) {
                BreathPhase.INHALE -> ((step / 20) + 1).coerceAtMost(durationSec)
                BreathPhase.HOLD, BreathPhase.EXHALE -> (durationSec - (step / 20)).coerceAtLeast(1)
                BreathPhase.READY -> 0
            }

            // Breath-synced volume envelope for the background sound
            val envelope = when (phase) {
                BreathPhase.INHALE -> progress
                BreathPhase.HOLD -> 1.0f
                BreathPhase.EXHALE -> 1.0f - progress
                BreathPhase.READY -> 0f
            }
            ambientAudio.setBreathEnvelope(envelope, sessionActive = true)

            delay(50L)
        }
    }

    fun stopSession() {
        isRunning = false
        isPreviewingAudio = false
        timerJob?.cancel()
        ambientAudio.stop()
        currentPhase = BreathPhase.READY
        phaseProgress = 0f
        secondsLeftInPhase = 0
    }

    override fun onCleared() {
        stopSession()
        super.onCleared()
    }
}
